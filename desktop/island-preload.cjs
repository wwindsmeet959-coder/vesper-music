const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("vesperIsland", Object.freeze({
  onState: (handler) => {
    const listener = (_event, state) => handler(state);
    ipcRenderer.on("island:state", listener);
    return () => ipcRenderer.removeListener("island:state", listener);
  },
  command: (name) => ipcRenderer.send("island:command", name),
  setExpanded: (expanded) => ipcRenderer.send("island:expand", !!expanded),
}));
