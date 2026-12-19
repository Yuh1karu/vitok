'use strict';
// Десктопная оболочка «Витка». Само приложение лежит в desktop/app/index.html
// и открывается по адресу vitok://app/. Свой «протокол» нужен, чтобы работали
// localStorage, IndexedDB и fetch, как в обычном браузере (с file:// они ограничены).

const { app, BrowserWindow, protocol, shell, session, screen, Menu } = require('electron');
const path = require('path');
const fs = require('fs');
const { resolveAppFile, mimeFor, SCHEME, HOST } = require('./paths');

const ROOT = path.join(__dirname, 'app');
const APP_ORIGIN = SCHEME + '://' + HOST + '/';
const APP_ID = 'com.vitok.desktop';

protocol.registerSchemesAsPrivileged([
  { scheme: SCHEME, privileges: { standard: true, secure: true, supportFetchAPI: true, corsEnabled: true, stream: true } }
]);

let win = null;

const stateFile = () => path.join(app.getPath('userData'), 'window-state.json');

function loadBounds() {
  const def = { width: 520, height: 900 };
  try {
    const s = JSON.parse(fs.readFileSync(stateFile(), 'utf8'));
    if (!s || !(s.width >= 360) || !(s.height >= 560)) return def;
    if (typeof s.x === 'number' && typeof s.y === 'number') {
      const visible = screen.getAllDisplays().some(d => {
        const a = d.workArea;
        return s.x + 80 < a.x + a.width && s.x + s.width - 80 > a.x && s.y + 40 < a.y + a.height && s.y > a.y - 20;
      });
      if (!visible) return { width: s.width, height: s.height };
    }
    return s;
  } catch (e) { return def; }
}

function saveBounds() {
  try {
    if (!win || win.isDestroyed() || win.isMaximized() || win.isMinimized() || win.isFullScreen()) return;
    fs.writeFileSync(stateFile(), JSON.stringify(win.getBounds()));
  } catch (e) { /* не критично */ }
}

function openExternal(url) {
  if (typeof url === 'string' && /^https:\/\//i.test(url)) shell.openExternal(url);
}

function createWindow() {
  const iconPath = path.join(__dirname, 'build', 'icon.png');
  win = new BrowserWindow(Object.assign({
    title: 'Виток',
    minWidth: 360,
    minHeight: 560,
    backgroundColor: '#0d1412',
    autoHideMenuBar: true,
    show: false,
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      spellcheck: false
    }
  }, loadBounds(), fs.existsSync(iconPath) ? { icon: iconPath } : {}));

  win.once('ready-to-show', () => win.show());
  win.on('page-title-updated', e => e.preventDefault());
  win.on('resize', saveBounds);
  win.on('move', saveBounds);
  win.on('closed', () => { win = null; });

  // Внешние ссылки открываются в браузере, внутри окна остаётся только приложение.
  win.webContents.setWindowOpenHandler(({ url }) => { openExternal(url); return { action: 'deny' }; });
  win.webContents.on('will-navigate', (e, url) => {
    if (!url.startsWith(APP_ORIGIN)) { e.preventDefault(); openExternal(url); }
  });

  win.loadURL(APP_ORIGIN + 'index.html');
}

function buildMenu() {
  const isMac = process.platform === 'darwin';
  const template = [];
  if (isMac) template.push({ role: 'appMenu' });
  template.push({ role: 'editMenu' }, { role: 'viewMenu' }, { role: 'windowMenu' });
  Menu.setApplicationMenu(Menu.buildFromTemplate(template));
}

if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (win) { if (win.isMinimized()) win.restore(); win.focus(); }
  });

  app.whenReady().then(() => {
    app.setAppUserModelId(APP_ID);

    protocol.handle(SCHEME, request => {
      const file = resolveAppFile(ROOT, request.url);
      if (!file) return new Response('Not found', { status: 404 });
      try {
        return new Response(fs.readFileSync(file), { headers: { 'content-type': mimeFor(file) } });
      } catch (e) {
        return new Response('Not found', { status: 404 });
      }
    });

    // Из разрешений нужны только уведомления (напоминания о привычках) и копирование в буфер.
    const allowed = new Set(['notifications', 'clipboard-sanitized-write']);
    session.defaultSession.setPermissionRequestHandler((wc, permission, cb) => cb(allowed.has(permission)));
    session.defaultSession.setPermissionCheckHandler((wc, permission) => allowed.has(permission));

    buildMenu();
    createWindow();

    app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
  });

  app.on('window-all-closed', () => { if (process.platform !== 'darwin') app.quit(); });
}
