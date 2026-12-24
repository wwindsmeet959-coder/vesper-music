const path = require("node:path");
const { pathToFileURL } = require("node:url");
const { app, BrowserWindow, shell } = require("electron");

let mainWindow;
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
      width: 1440,
      height: 900,
      minWidth: 980,
      minHeight: 620,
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

    mainWindow.webContents.setWindowOpenHandler(({ url }) => {
      if (url.startsWith("https://") || url.startsWith("http://")) shell.openExternal(url);
      return { action: "deny" };
    });
    mainWindow.once("ready-to-show", () => mainWindow.show());
    mainWindow.on("closed", () => { mainWindow = null; });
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
