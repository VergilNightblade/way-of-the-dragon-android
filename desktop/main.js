// Way of the Dragon - ban PC portable (Electron). Chay truc tiep file .exe, khong can cai dat.
// Du lieu (localStorage, token dong bo, cua so) luu canh file .exe trong thu muc "WayOfTheDragon-Data".
// Giao dien tu cap nhat tu GitHub Pages (giong ban APK): khi co ban moi se tai ve va tu tai lai luc ban khong dang go.
const { app, BrowserWindow, Menu, shell } = require("electron");
const path = require("path");
const fs = require("fs");
const https = require("https");

const PAGES_URL = "https://vergilnightblade.github.io/way-of-the-dragon-android/index.html";
const portableDir = process.env.PORTABLE_EXECUTABLE_DIR;          // do electron-builder (portable) dat
let dataDir;
if (portableDir) dataDir = path.join(portableDir, "WayOfTheDragon-Data");
else dataDir = path.join(app.getPath("appData"), "WayOfTheDragon");
try { fs.mkdirSync(dataDir, { recursive: true }); } catch (e) { dataDir = path.join(app.getPath("appData"), "WayOfTheDragon"); fs.mkdirSync(dataDir, { recursive: true }); }
app.setPath("userData", dataDir);

const webDir = path.join(dataDir, "web");                        // ban lam viec cua giao dien (co the duoc cap nhat)
const bundled = path.join(__dirname, "web");
const metaFile = path.join(dataDir, "meta.json");
const stateFile = path.join(dataDir, "window.json");

function readJson(f, d) { try { return JSON.parse(fs.readFileSync(f, "utf8")); } catch (e) { return d; } }
function writeJson(f, o) { try { fs.writeFileSync(f, JSON.stringify(o)); } catch (e) { /* bo qua */ } }

/** Lan dau (hoac khi doi phien ban .exe): chep giao dien di kem vao thu muc du lieu. */
function prepareWeb() {
  const meta = readJson(metaFile, {});
  if (meta.appVersion !== app.getVersion() || !fs.existsSync(path.join(webDir, "index.html"))) {
    fs.rmSync(webDir, { recursive: true, force: true });
    fs.cpSync(bundled, webDir, { recursive: true });
    delete meta.etag;
    meta.appVersion = app.getVersion();
    writeJson(metaFile, meta);
  }
}

let win = null, pendingReload = false;

function createWindow() {
  const st = readJson(stateFile, { width: 1366, height: 820 });
  win = new BrowserWindow({
    width: st.width || 1366, height: st.height || 820, x: st.x, y: st.y,
    minWidth: 900, minHeight: 600,
    backgroundColor: "#0d1513", title: "Way of the Dragon", autoHideMenuBar: true,
    icon: path.join(__dirname, "assets", "icon.png"),
    webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true, spellcheck: false }
  });
  if (st.max) win.maximize();
  win.loadFile(path.join(webDir, "index.html"));
  const save = () => {
    if (!win || win.isDestroyed()) return;
    const max = win.isMaximized(); const b = max ? (readJson(stateFile, {})) : win.getBounds();
    writeJson(stateFile, { ...b, max });
  };
  win.on("resize", save); win.on("move", save); win.on("close", save);
  win.webContents.setWindowOpenHandler(({ url }) => { if (/^https?:/i.test(url)) shell.openExternal(url); return { action: "deny" }; });
  win.webContents.on("will-navigate", (e, url) => { if (!url.startsWith("file:")) { e.preventDefault(); if (/^https?:/i.test(url)) shell.openExternal(url); } });
  win.on("closed", () => { win = null; });
}

function buildMenu() {
  Menu.setApplicationMenu(Menu.buildFromTemplate([
    { label: "Xem", submenu: [
      { label: "Tải lại", accelerator: "F5", click: () => win && win.webContents.reload() },
      { label: "Toàn màn hình", accelerator: "F11", click: () => win && win.setFullScreen(!win.isFullScreen()) },
      { type: "separator" },
      { label: "Phóng to", accelerator: "CommandOrControl+=", click: () => win && win.webContents.setZoomLevel(win.webContents.getZoomLevel() + 0.5) },
      { label: "Thu nhỏ", accelerator: "CommandOrControl+-", click: () => win && win.webContents.setZoomLevel(win.webContents.getZoomLevel() - 0.5) },
      { label: "Cỡ chuẩn", accelerator: "CommandOrControl+0", click: () => win && win.webContents.setZoomLevel(0) },
      { type: "separator" },
      { label: "Mở thư mục dữ liệu", click: () => shell.openPath(dataDir) },
      { label: "Thoát", accelerator: "CommandOrControl+Q", role: "quit" }
    ] }
  ]));
}

/** Hoi GitHub Pages: neu giao dien da doi thi tai ve (If-None-Match) va ghi de index.html. */
function fetchLatest() {
  return new Promise(resolve => {
    const meta = readJson(metaFile, {});
    const headers = { "Cache-Control": "no-cache", "Accept-Encoding": "identity", "User-Agent": "WayOfTheDragon-Desktop" };
    if (meta.etag) headers["If-None-Match"] = meta.etag;
    const req = https.get(PAGES_URL + "?t=" + Date.now(), { headers, timeout: 15000 }, res => {
      if (res.statusCode !== 200) { res.resume(); return resolve(false); }      // 304 = chua co ban moi
      const chunks = []; res.on("data", c => chunks.push(c));
      res.on("end", () => {
        try {
          const body = Buffer.concat(chunks);
          if (body.length < 20000 || !body.toString("utf8").includes("</html>")) return resolve(false);
          const cur = path.join(webDir, "index.html");
          const same = fs.existsSync(cur) && Buffer.compare(fs.readFileSync(cur), body) === 0;
          if (!same) { fs.writeFileSync(cur + ".tmp", body); fs.renameSync(cur + ".tmp", cur); }
          const m = readJson(metaFile, {}); m.etag = res.headers.etag || ""; writeJson(metaFile, m);
          resolve(!same);
        } catch (e) { resolve(false); }
      });
    });
    req.on("error", () => resolve(false));
    req.on("timeout", () => { req.destroy(); resolve(false); });
  });
}

/** Chi tai lai trang khi nguoi dung khong dang go / khong mo hop thoai. */
async function reloadIfIdle() {
  if (!win || win.isDestroyed()) return;
  try {
    const idle = await win.webContents.executeJavaScript(
      "(()=>{const a=document.activeElement;if(a&&/^(INPUT|TEXTAREA|SELECT)$/.test(a.tagName))return false;" +
      "return !document.querySelector('dialog[open],[role=dialog]:not([hidden]),.modal:not([hidden]),#gModal:not([hidden])');})()");
    if (idle) { pendingReload = false; win.webContents.reloadIgnoringCache(); } else pendingReload = true;
  } catch (e) { pendingReload = true; }
}

async function tick() {
  const changed = await fetchLatest();
  if (changed || pendingReload) await reloadIfIdle();
}

if (!app.requestSingleInstanceLock()) { app.quit(); }
else {
  app.on("second-instance", () => { if (win) { if (win.isMinimized()) win.restore(); win.focus(); } });
  app.whenReady().then(async () => {
    prepareWeb(); buildMenu(); createWindow();
    setTimeout(tick, 3000); setInterval(tick, 60000);
    app.on("activate", () => { if (!win) createWindow(); });
  });
  app.on("window-all-closed", () => app.quit());
}
