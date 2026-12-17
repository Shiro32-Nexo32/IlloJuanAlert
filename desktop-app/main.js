const { app, BrowserWindow, Tray, Menu, ipcMain, Notification, shell, nativeImage } = require("electron");
const path = require("path");
const fs = require("fs");

const WORKER_STATUS_URL = "https://illojuan-alert-worker.raulbermudeztena.workers.dev/status";
const RES_DIR = path.join(__dirname, "..", "app", "src", "main", "res");
const RAW_DIR = path.join(RES_DIR, "raw");
const DRAWABLE_DIR = path.join(RES_DIR, "drawable");
const CONFIG_PATH = path.join(app.getPath("userData"), "config.json");

let mainWindow = null;
let alarmWindow = null;
let tray = null;
let isQuitting = false;
let wasLive = false;
let lastDailyTriggerKey = "";
let snoozeTimeout = null;

const defaultConfig = {
  enableSound: true,
  targetVolume: 75,
  enableFlash: true,
  startHour: -1,
  endHour: -1,
  alarmEnabled: false,
  alarmHour: 9,
  alarmMinute: 0,
  openAtLogin: true
};

function loadConfig() {
  try {
    if (fs.existsSync(CONFIG_PATH)) {
      return { ...defaultConfig, ...JSON.parse(fs.readFileSync(CONFIG_PATH, "utf8")) };
    }
  } catch (e) {}
  return { ...defaultConfig };
}

function saveConfig(cfg) {
  try {
    fs.mkdirSync(path.dirname(CONFIG_PATH), { recursive: true });
    fs.writeFileSync(CONFIG_PATH, JSON.stringify(cfg, null, 2), "utf8");
    app.setLoginItemSettings({ openAtLogin: Boolean(cfg.openAtLogin) });
  } catch (e) {}
}

function isDentroDeHorarioGuardia(cfg) {
  const s = Number(cfg.startHour);
  const e = Number(cfg.endHour);
  if (s === -1 || e === -1 || Number.isNaN(s) || Number.isNaN(e)) return true;
  const h = new Date().getHours();
  return s <= e ? (h >= s && h <= e) : (h >= s || h <= e);
}

function getAvailableClips() {
  const clips = [];
  if (!fs.existsSync(RAW_DIR)) return clips;
  const files = fs.readdirSync(RAW_DIR);
  for (const f of files) {
    if (f.endsWith(".mp4")) {
      clips.push({
        name: f,
        url: "file:///" + path.join(RAW_DIR, f).replace(/\\/g, "/")
      });
    }
  }
  return clips;
}

function createMainWindow() {
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.show();
    mainWindow.focus();
    return;
  }

  mainWindow = new BrowserWindow({
    width: 420,
    height: 760,
    resizable: false,
    title: "IlloJuan Alert",
    icon: path.join(DRAWABLE_DIR, "ic_app_logo.jpg"),
    backgroundColor: "#0B0B12",
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false
    }
  });

  mainWindow.loadFile(path.join(__dirname, "index.html"));
  mainWindow.on("close", (e) => {
    if (!isQuitting) {
      e.preventDefault();
      mainWindow.hide();
    }
  });
}

function launchNuclearAlarm(streamTitle = "") {
  if (alarmWindow && !alarmWindow.isDestroyed()) {
    alarmWindow.focus();
    return;
  }

  const cfg = loadConfig();
  alarmWindow = new BrowserWindow({
    width: 900,
    height: 800,
    fullscreen: true,
    alwaysOnTop: true,
    frame: false,
    title: "¡ILLOJUAN EN DIRECTO!",
    icon: path.join(DRAWABLE_DIR, "ic_app_logo.jpg"),
    backgroundColor: "#000000",
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false
    }
  });

  alarmWindow.setAlwaysOnTop(true, "screen-saver");
  alarmWindow.loadFile(path.join(__dirname, "alarm.html"), {
    query: {
      title: streamTitle,
      sound: String(cfg.enableSound),
      volume: String(cfg.targetVolume),
      flash: String(cfg.enableFlash)
    }
  });

  alarmWindow.on("closed", () => {
    alarmWindow = null;
  });
}

function showWindowsNotification(streamTitle) {
  if (Notification.isSupported()) {
    const notif = new Notification({
      title: "🔴 ¡IlloJuan en Directo!",
      body: streamTitle || "Abrió directo en Twitch",
      icon: path.join(DRAWABLE_DIR, "ic_app_logo.jpg")
    });
    notif.on("click", () => {
      shell.openExternal("https://www.twitch.tv/illojuan");
    });
    notif.show();
  }
}

async function pollTwitchStatus() {
  try {
    const res = await fetch(WORKER_STATUS_URL);
    if (!res.ok) return;
    const data = await res.json();
    const isNowLive = Boolean(data.is_live);

    if (mainWindow && !mainWindow.isDestroyed()) {
      mainWindow.webContents.send("cloud-status", { connected: true, isLive: isNowLive });
    }

    if (isNowLive && !wasLive) {
      wasLive = true;
      const cfg = loadConfig();
      if (isDentroDeHorarioGuardia(cfg)) {
        showWindowsNotification(data.title);
        launchNuclearAlarm(data.title || "¡IlloJuan abrió directo!");
      }
    } else if (!isNowLive && wasLive) {
      wasLive = false;
    }
  } catch (e) {
    if (mainWindow && !mainWindow.isDestroyed()) {
      mainWindow.webContents.send("cloud-status", { connected: false, isLive: false });
    }
  }
}

function checkDailyAlarm() {
  const cfg = loadConfig();
  if (!cfg.alarmEnabled) return;
  const now = new Date();
  const key = `${now.getFullYear()}-${now.getMonth()}-${now.getDate()}-${now.getHours()}:${now.getMinutes()}`;
  if (now.getHours() === Number(cfg.alarmHour) && now.getMinutes() === Number(cfg.alarmMinute)) {
    if (lastDailyTriggerKey !== key) {
      lastDailyTriggerKey = key;
      launchNuclearAlarm("⏰ ALARMA PROGRAMADA");
    }
  }
}

function createTray() {
  const iconImg = nativeImage.createFromPath(path.join(DRAWABLE_DIR, "ic_app_logo.jpg")).resize({ width: 32, height: 32 });
  tray = new Tray(iconImg);
  tray.setToolTip("IlloJuan Alert 24/7");

  const updateMenu = () => {
    const cfg = loadConfig();
    const menu = Menu.buildFromTemplate([
      { label: "Abrir IlloJuan Alert", click: () => createMainWindow() },
      { label: "☢️ Probar Alarma Nuclear", click: () => launchNuclearAlarm("Prueba Manual") },
      { type: "separator" },
      {
        label: "Iniciar automáticamente con Windows",
        type: "checkbox",
        checked: Boolean(cfg.openAtLogin),
        click: (item) => {
          cfg.openAtLogin = item.checked;
          saveConfig(cfg);
        }
      },
      { type: "separator" },
      {
        label: "Salir del todo",
        click: () => {
          isQuitting = true;
          app.quit();
        }
      }
    ]);
    tray.setContextMenu(menu);
  };

  updateMenu();
  tray.on("double-click", () => createMainWindow());
}

const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit();
} else {
  app.on("second-instance", () => createMainWindow());

  app.whenReady().then(() => {
    const cfg = loadConfig();
    app.setLoginItemSettings({ openAtLogin: Boolean(cfg.openAtLogin) });

    createTray();
    createMainWindow();

    pollTwitchStatus();
    setInterval(pollTwitchStatus, 25000);
    setInterval(checkDailyAlarm, 15000);
  });
}

app.on("window-all-closed", (e) => {
  e.preventDefault();
});

ipcMain.handle("get-config", () => loadConfig());
ipcMain.handle("save-config", (_e, cfg) => {
  saveConfig(cfg);
  return true;
});
ipcMain.handle("get-assets", () => ({
  logoUrl: "file:///" + path.join(DRAWABLE_DIR, "logo.jpg").replace(/\\/g, "/"),
  collageUrl: "file:///" + path.join(DRAWABLE_DIR, "bg_collage.jpg").replace(/\\/g, "/"),
  audioUrl: "file:///" + path.join(RAW_DIR, "audio.mp3").replace(/\\/g, "/"),
  clips: getAvailableClips()
}));
ipcMain.on("launch-manual-alarm", () => launchNuclearAlarm("Prueba Manual"));
ipcMain.on("open-twitch", () => shell.openExternal("https://www.twitch.tv/illojuan"));
ipcMain.on("stop-alarm", (_e, openStream) => {
  if (alarmWindow && !alarmWindow.isDestroyed()) {
    alarmWindow.close();
  }
  if (openStream) {
    shell.openExternal("https://www.twitch.tv/illojuan");
  }
});
ipcMain.on("snooze-alarm", () => {
  if (alarmWindow && !alarmWindow.isDestroyed()) {
    alarmWindow.close();
  }
  if (snoozeTimeout) clearTimeout(snoozeTimeout);
  snoozeTimeout = setTimeout(() => {
    launchNuclearAlarm("⏰ ALARMA POSPUESTA");
  }, 10 * 60 * 1000);
});
