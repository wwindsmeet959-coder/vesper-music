const path = require("node:path");
const { pathToFileURL } = require("node:url");
const { app, BrowserWindow, ipcMain, screen, shell } = require("electron");

let mainWindow;
let islandWindow;
let islandExpanded = false;
let islandActive = false;
let islandReady = false;
let islandLatestState = null;
let stopLocalServer;
let quitting = false;

const hasSingleInstance = app.requestSingleInstanceLock();
if (!hasSingleInstance) {
  app.quit();
} else {
  app.on("second-instance", () => {
    if (!mainWindow) return;
    if (mainWindow.isMinimized()) mainWindow.restore();
    mainWindow.show();
    mainWindow.focus();
  });

  app.whenReady().then(async () => {
    process.env.VESPER_APP_VERSION_CODE = app.getVersion().split(".").at(-1) || "1";
    const serverPath = path.join(app.getAppPath(), "server.mjs");
    const { startServer, stopServer } = await import(pathToFileURL(serverPath).href);
    stopLocalServer = stopServer;
    const port = await startServer(0);

    mainWindow = new BrowserWindow({
      title: "Vesper",
      width: 1360,
      height: 860,
      minWidth: 860,
      minHeight: 540,
      backgroundColor: "#050609",
      autoHideMenuBar: true,
      show: false,
      webPreferences: {
        preload: path.join(app.getAppPath(), "desktop", "preload.cjs"),
        contextIsolation: true,
        nodeIntegration: false,
        sandbox: true,
      },
    });

    const islandBounds = () => {
      const display = screen.getDisplayMatching(mainWindow?.getBounds() || screen.getPrimaryDisplay().bounds);
      const width = Math.min(islandExpanded ? 600 : 460, Math.max(320, display.workArea.width - 24));
      const height = islandExpanded ? 190 : 82;
      return {
        x: Math.round(display.workArea.x + (display.workArea.width - width) / 2),
        y: display.workArea.y + 12,
        width,
        height,
      };
    };
    const positionIsland = () => {
      if (!islandWindow || islandWindow.isDestroyed()) return;
      islandWindow.setBounds(islandBounds());
    };
    islandWindow = new BrowserWindow({
      ...islandBounds(),
      title: "Vesper Player",
      frame: false,
      transparent: true,
      backgroundColor: "#00000000",
      resizable: false,
      minimizable: false,
      maximizable: false,
      fullscreenable: false,
      skipTaskbar: true,
      show: false,
      hasShadow: false,
      focusable: true,
      alwaysOnTop: true,
      webPreferences: {
        preload: path.join(app.getAppPath(), "desktop", "island-preload.cjs"),
        contextIsolation: true,
        nodeIntegration: false,
        sandbox: true,
      },
    });
    islandWindow.setAlwaysOnTop(true, "floating");
    islandWindow.loadFile(path.join(app.getAppPath(), "desktop", "island.html"));
    islandWindow.webContents.once("did-finish-load", () => {
      islandReady = true;
      if (islandActive && islandLatestState && islandWindow && !islandWindow.isDestroyed()) {
        islandWindow.webContents.send("island:state", islandLatestState);
      }
    });
    islandWindow.on("closed", () => { islandWindow = null; });

    ipcMain.on("island:state", (_event, state) => {
      if (!state || typeof state !== "object" || !islandWindow || islandWindow.isDestroyed()) return;
      islandLatestState = state;
      islandActive = !!state.active;
      if (!islandActive) {
        islandWindow.hide();
        return;
      }
      positionIsland();
      if (islandReady) islandWindow.webContents.send("island:state", state);
      if (!islandWindow.isVisible()) islandWindow.showInactive();
    });
    ipcMain.on("island:expand", (_event, expanded) => {
      islandExpanded = !!expanded;
      positionIsland();
    });
    ipcMain.on("island:command", (_event, command) => {
      if (!mainWindow || mainWindow.isDestroyed()) return;
      if (command === "open" || command === "lyrics") {
        if (mainWindow.isMinimized()) mainWindow.restore();
        mainWindow.show();
        mainWindow.focus();
      }
      mainWindow.webContents.send("island:command", command);
    });
    screen.on("display-metrics-changed", positionIsland);

    mainWindow.webContents.setWindowOpenHandler(({ url }) => {
      if (url.startsWith("https://") || url.startsWith("http://")) shell.openExternal(url);
      return { action: "deny" };
    });
    mainWindow.once("ready-to-show", () => mainWindow.show());
    mainWindow.on("move", positionIsland);
    mainWindow.on("resize", positionIsland);
    mainWindow.on("closed", () => {
      mainWindow = null;
      islandActive = false;
      if (islandWindow && !islandWindow.isDestroyed()) islandWindow.close();
    });
    await mainWindow.loadURL(`http://127.0.0.1:${port}/?desktop=1`);
  }).catch((error) => {
    console.error("Vesper desktop failed to start:", error);
    app.quit();
  });

  app.on("before-quit", () => {
    if (quitting) return;
    quitting = true;
    stopLocalServer?.();
  });
  app.on("window-all-closed", () => app.quit());
}
