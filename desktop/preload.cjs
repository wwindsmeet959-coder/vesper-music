const { contextBridge } = require("electron");

contextBridge.exposeInMainWorld("vesperDesktop", Object.freeze({
  isDesktop: true,
  platform: process.platform,
}));
