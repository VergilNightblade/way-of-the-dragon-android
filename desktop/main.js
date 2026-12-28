// Way of the Dragon - ban PC portable (Electron). Chay truc tiep file .exe, khong can cai dat.
// Du lieu (localStorage, token dong bo, cua so) luu canh file .exe trong thu muc "WayOfTheDragon-Data".
// Giao dien tu cap nhat tu GitHub Pages (giong ban APK): khi co ban moi se tai ve va tu tai lai luc ban khong dang go.
const { app, BrowserWindow, Menu, Tray, shell, dialog, session } = require("electron");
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

function log(m) { try { fs.appendFileSync(path.join(dataDir, "log.txt"), new Date().toISOString() + " " + m + "\n"); } catch (e) { /* bo qua */ } }
process.on("uncaughtException", e => log("uncaught: " + (e && e.stack || e)));
process.on("unhandledRejection", e => log("unhandled: " + (e && e.stack || e)));

/** Chep thu muc de quy bang readFileSync/writeFileSync (fs.cpSync khong doc duoc thu muc nam trong file .asar). */
function copyDir(src, dst) {
  fs.mkdirSync(dst, { recursive: true });
  for (const name of fs.readdirSync(src)) {
    const a = path.join(src, name), b = path.join(dst, name);
    if (fs.statSync(a).isDirectory()) copyDir(a, b); else fs.writeFileSync(b, fs.readFileSync(a));
  }
}

function readJson(f, d) { try { return JSON.parse(fs.readFileSync(f, "utf8")); } catch (e) { return d; } }
function writeJson(f, o) { try { fs.writeFileSync(f, JSON.stringify(o)); } catch (e) { /* bo qua */ } }

/** Lan dau (hoac khi doi phien ban .exe): chep giao dien di kem vao thu muc du lieu. */
function prepareWeb() {
  const meta = readJson(metaFile, {});
  if (meta.appVersion !== app.getVersion() || !fs.existsSync(path.join(webDir, "index.html"))) {
    fs.rmSync(webDir, { recursive: true, force: true });
    copyDir(bundled, webDir);
    delete meta.etag;
    meta.appVersion = app.getVersion();
    writeJson(metaFile, meta);
  }
}

let win = null, pendingReload = false, entry = path.join(webDir, "index.html");
let tray = null, quitting = false;                                // tray: chi co o ban Portable

function showWindow() {
  if (!win || win.isDestroyed()) return createWindow();
  if (win.isMinimized()) win.restore();
  win.show(); win.focus();
}

/** Ban Portable: bam Close / Minimize thi an xuong khay he thong (canh dong ho), thoat han bang menu cua bieu tuong. */
function createTray() {
  if (!portableDir) return;
  try {
    tray = new Tray(path.join(__dirname, "assets", process.platform === "win32" ? "icon.ico" : "icon.png"));
    tray.setToolTip("Way of the Dragon");
    tray.setContextMenu(Menu.buildFromTemplate([
      { label: "Mở Way of the Dragon", click: showWindow },
      { type: "separator" },
      { label: "Thoát", click: () => app.quit() }
    ]));
    tray.on("click", showWindow); tray.on("double-click", showWindow);
  } catch (e) { tray = null; log("tray: " + (e && e.stack || e)); }   // khong tao duoc khay: dong/thu nho nhu binh thuong
}

/** An cua so; lan dau thi bao cho biet app van dang chay o dau. */
function hideToTray() {
  win.hide();
  const meta = readJson(metaFile, {});
  if (!meta.trayHint && tray.displayBalloon) {
    tray.displayBalloon({ title: "Way of the Dragon vẫn đang chạy", content: "Bấm biểu tượng cạnh đồng hồ để mở lại. Chuột phải → Thoát để tắt hẳn." });
    meta.trayHint = true; writeJson(metaFile, meta);
  }
}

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
  win.loadFile(entry);
  win.webContents.on("did-fail-load", (e, code, desc, url) => { log("did-fail-load " + code + " " + desc + " " + url); if (entry !== path.join(bundled, "index.html")) { entry = path.join(bundled, "index.html"); win.loadFile(entry); } });
  const save = () => {
    if (!win || win.isDestroyed() || win.isMinimized()) return;   // thu nho: toa do Windows tra ve khong dung
    const max = win.isMaximized(); const b = max ? (readJson(stateFile, {})) : win.getBounds();
    writeJson(stateFile, { ...b, max });
  };
  win.on("resize", save); win.on("move", save);
  win.on("close", e => { save(); if (tray && !quitting) { e.preventDefault(); hideToTray(); } });
  win.on("minimize", () => { if (tray) hideToTray(); });
  win.on("session-end", () => { quitting = true; });              // tat may / dang xuat: khong giu lai
  win.webContents.setWindowOpenHandler(({ url }) => { if (/^https?:/i.test(url)) shell.openExternal(url); return { action: "deny" }; });
  win.webContents.on("will-navigate", (e, url) => { if (!url.startsWith("file:")) { e.preventDefault(); if (/^https?:/i.test(url)) shell.openExternal(url); } });
  win.on("closed", () => { win = null; });
}

/** GitHub khong cho trang web doc ngay het han token (thieu trong Access-Control-Expose-Headers):
 *  app PC doc ho va gan vao x-wotd-token-expiry ("never" = token khong co han). */
function exposeTokenExpiry() {
  session.defaultSession.webRequest.onHeadersReceived({ urls: ["https://api.github.com/*"] }, (d, cb) => {
    const h = Object.assign({}, d.responseHeaders);
    const key = n => Object.keys(h).find(k => k.toLowerCase() === n);
    const val = n => { const k = key(n); return k ? String(h[k][0]) : ""; };
    // chi tin cau tra loi thanh cong cua yeu cau co dang nhap (han muc > 60 lan/gio)
    if ((d.statusCode === 200 || d.statusCode === 304) && Number(val("x-ratelimit-limit")) > 60) {
      h["x-wotd-token-expiry"] = [val("github-authentication-token-expiration") || "never"];
      const ex = key("access-control-expose-headers") || "Access-Control-Expose-Headers";
      h[ex] = [(h[ex] ? h[ex].join(", ") + ", " : "") + "x-wotd-token-expiry"];
    }
    cb({ responseHeaders: h });
  });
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
          if (!fs.existsSync(webDir)) return resolve(false);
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
  app.on("second-instance", () => { if (app.isReady()) showWindow(); });   // mo file .exe lan nua: hien lai cua so
  app.on("before-quit", () => { quitting = true; });
  app.whenReady().then(async () => {
    try { prepareWeb(); } catch (e) { log("prepareWeb: " + (e && e.stack || e)); entry = path.join(bundled, "index.html"); }   // loi chep: chay thang ban di kem
    try { exposeTokenExpiry(); buildMenu(); createTray(); createWindow(); }
    catch (e) { log("startup: " + (e && e.stack || e)); dialog.showErrorBox("Way of the Dragon", "Không khởi động được: " + (e && e.message || e) + "\nChi tiết: " + path.join(dataDir, "log.txt")); app.quit(); return; }
    setTimeout(tick, 3000); setInterval(tick, 60000);
    app.on("activate", () => { if (!win) createWindow(); });
  });
  app.on("window-all-closed", () => app.quit());
}
