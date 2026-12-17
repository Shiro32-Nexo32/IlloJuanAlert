const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("illoApi", {
  getConfig: () => ipcRenderer.invoke("get-config"),
  saveConfig: (cfg) => ipcRenderer.invoke("save-config", cfg),
  getAssets: () => ipcRenderer.invoke("get-assets"),
  launchManualAlarm: () => ipcRenderer.send("launch-manual-alarm"),
  openTwitch: () => ipcRenderer.send("open-twitch"),
  stopAlarm: (openStream) => ipcRenderer.send("stop-alarm", openStream),
  snoozeAlarm: () => ipcRenderer.send("snooze-alarm"),
  onCloudStatus: (cb) => ipcRenderer.on("cloud-status", (_e, data) => cb(data))
});
