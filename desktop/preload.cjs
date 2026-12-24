const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("vesperDesktop", Object.freeze({
  isDesktop: true,
  platform: process.platform,
  publishIslandState: (state) => ipcRenderer.send("island:state", state),
  onIslandCommand: (handler) => {
    const listener = (_event, command) => handler(command);
    ipcRenderer.on("island:command", listener);
    return () => ipcRenderer.removeListener("island:command", listener);
  },
}));
