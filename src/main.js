'use strict';

const { app, BrowserWindow, Tray, Menu, ipcMain, nativeImage, screen, shell } = require('electron');
const path = require('path');
const store = require('./store');
const weather = require('./weather');

// 主进程任何未捕获异常都写日志并保持运行，避免弹出阻塞的错误对话框或直接退出
process.on('uncaughtException', (err) => {
  weather.log('Uncaught', `未捕获异常：${err && err.stack ? err.stack : err}`);
});
process.on('unhandledRejection', (err) => {
  weather.log('Unhandled', `未处理的 Promise 拒绝：${err && err.stack ? err.stack : err}`);
});

// 单实例：重复启动时打开设置窗口
const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit();
  process.exit(0);
}

const ROOT = path.join(__dirname, '..');
const RENDERER = path.join(ROOT, 'renderer');
const ICON_ICO = path.join(ROOT, 'build', 'icon.ico');
const TRAY_PNG = path.join(ROOT, 'build', 'tray.png');

// 三种形态的窗口尺寸（卡片 2×2 / 卡片 4×2 / 桌宠）
const MODE_SIZE = {
  'card-small': { width: 232, height: 232, label: '卡片 2×2' },
  'card-wide': { width: 464, height: 232, label: '卡片 4×2' },
  pet: { width: 200, height: 200, label: '桌宠' }
};
const REFRESH_INTERVAL_MS = 30 * 60 * 1000;
const IP_LOCATION_TTL_MS = 6 * 60 * 60 * 1000;

const DEBUG_ITEMS = [
  { code: 'SUNNY', label: '晴 → 开心' },
  { code: 'CLOUDY', label: '多云 → 平静' },
  { code: 'RAINY', label: '雨 → 委屈' },
  { code: 'THUNDER', label: '雷阵雨 → 害怕' },
  { code: 'SNOW', label: '雪 → 惊讶' },
  { code: 'NIGHT', label: '晴夜 → 困倦' }
];

let state = null;
let win = null;
let settingsWin = null;
let tray = null;
let isQuitting = false;
let refreshing = false;
let lastError = null;
let dragState = null;
let suppressSizeGuard = false;
let saveBoundsTimer = null;
let refreshTimer = null;

// ---------- 状态广播 ----------

function payload() {
  return {
    settings: state.settings,
    weather: state.cache.weather,
    error: lastError,
    refreshing,
    modeSize: MODE_SIZE[state.settings.mode] || MODE_SIZE['card-small']
  };
}

function pushState() {
  const data = payload();
  for (const w of [win, settingsWin]) {
    if (w && !w.isDestroyed()) w.webContents.send('state', data);
  }
  updateTray();
}

// ---------- 窗口 ----------

function clampToWorkArea(bounds) {
  const display = screen.getDisplayMatching({
    x: bounds.x,
    y: bounds.y,
    width: bounds.width,
    height: bounds.height
  });
  const wa = (display || screen.getPrimaryDisplay()).workArea;
  const x = Math.min(Math.max(bounds.x, wa.x), wa.x + Math.max(0, wa.width - bounds.width));
  const y = Math.min(Math.max(bounds.y, wa.y), wa.y + Math.max(0, wa.height - bounds.height));
  return { x, y, width: bounds.width, height: bounds.height };
}

function saveBounds() {
  if (!win || win.isDestroyed()) return;
  const mode = state.settings.mode;
  const b = win.getBounds();
  state.settings.bounds[mode] = { x: b.x, y: b.y };
  store.save();
}

function applyMode() {
  const mode = state.settings.mode;
  const size = MODE_SIZE[mode] || MODE_SIZE['card-small'];
  const old = win.getBounds();
  let target = state.settings.bounds[mode];
  if (target && Number.isFinite(target.x) && Number.isFinite(target.y)) {
    target = { x: target.x, y: target.y, width: size.width, height: size.height };
  } else {
    // 首次切换：以右下角为锚点伸缩，避免窗口跑出屏幕
    target = {
      x: old.x + old.width - size.width,
      y: old.y + old.height - size.height,
      width: size.width,
      height: size.height
    };
  }
  suppressSizeGuard = true;
  win.setBounds(clampToWorkArea(target));
  weather.log('Window', `形态切换为 ${mode}：${size.width}×${size.height} @ (${target.x},${target.y})`);
  setTimeout(() => {
    suppressSizeGuard = false;
  }, 80);
}

function applyClickThrough() {
  if (!win || win.isDestroyed()) return;
  win.setIgnoreMouseEvents(!!state.settings.clickThrough, { forward: true });
}

function applyAlwaysOnTop() {
  if (!win || win.isDestroyed()) return;
  win.setAlwaysOnTop(!!state.settings.alwaysOnTop, 'floating');
}

function applyAutoLaunch() {
  if (!app.isPackaged) return; // 开发模式不写注册表
  const exe = process.env.PORTABLE_EXECUTABLE_FILE || process.execPath;
  try {
    app.setLoginItemSettings({
      openAtLogin: !!state.settings.autoLaunch,
      path: exe,
      args: []
    });
  } catch (e) {
    weather.log('AutoLaunch', `设置开机自启失败：${e.message}`);
  }
}

function createWindow() {
  const mode = state.settings.mode in MODE_SIZE ? state.settings.mode : 'card-small';
  state.settings.mode = mode;
  const size = MODE_SIZE[mode];
  const wa = screen.getPrimaryDisplay().workArea;
  let bounds = state.settings.bounds[mode];
  if (bounds && Number.isFinite(bounds.x) && Number.isFinite(bounds.y)) {
    bounds = clampToWorkArea({ x: bounds.x, y: bounds.y, width: size.width, height: size.height });
  } else {
    bounds = clampToWorkArea({
      x: wa.x + wa.width - size.width - 48,
      y: wa.y + wa.height - size.height - 96,
      width: size.width,
      height: size.height
    });
  }

  win = new BrowserWindow({
    ...bounds,
    frame: false,
    transparent: true,
    backgroundColor: '#00000000',
    resizable: false,
    maximizable: false,
    minimizable: false,
    fullscreenable: false,
    skipTaskbar: true,
    hasShadow: false,
    alwaysOnTop: !!state.settings.alwaysOnTop,
    show: false,
    icon: ICON_ICO,
    title: '天气表情挂件',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      backgroundThrottling: false
    }
  });

  win.loadFile(path.join(RENDERER, 'index.html'));
  // 尺寸守卫：Windows 偶尔会强制改变无边框透明窗口的尺寸（拖动、贴边、DPI 变化时），
  // 一旦偏离设计尺寸就立即拉回，避免窗口被拉长/放大。
  win.on('resize', () => {
    if (suppressSizeGuard || !win || win.isDestroyed()) return;
    const size = MODE_SIZE[state.settings.mode] || MODE_SIZE['card-small'];
    const b = win.getBounds();
    if (b.width !== size.width || b.height !== size.height) {
      win.setBounds({ x: b.x, y: b.y, width: size.width, height: size.height });
    }
  });
  win.once('ready-to-show', () => {
    win.show();
    applyClickThrough();
    win.webContents.send('state', payload());
  });

  win.on('move', () => {
    clearTimeout(saveBoundsTimer);
    saveBoundsTimer = setTimeout(saveBounds, 400);
  });

  win.on('close', (e) => {
    if (!isQuitting) {
      e.preventDefault();
      win.hide();
    }
  });
}

function openSettings() {
  if (settingsWin && !settingsWin.isDestroyed()) {
    settingsWin.show();
    settingsWin.focus();
    return;
  }
  settingsWin = new BrowserWindow({
    width: 640,
    height: 720,
    minWidth: 600,
    minHeight: 640,
    icon: ICON_ICO,
    title: '天气表情挂件 · 设置',
    autoHideMenuBar: true,
    backgroundColor: '#f5f7fb',
    show: false,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false
    }
  });
  settingsWin.setMenuBarVisibility(false);
  settingsWin.loadFile(path.join(RENDERER, 'settings.html'));
  settingsWin.once('ready-to-show', () => {
    settingsWin.show();
    settingsWin.webContents.send('state', payload());
  });
  settingsWin.on('closed', () => {
    settingsWin = null;
  });
}

// ---------- 托盘与右键菜单 ----------

function updateTray() {
  if (!tray) return;
  const w = state.cache.weather;
  let tip = '天气表情挂件';
  if (w) {
    const info = weather.WEATHER_CODES[w.code] || weather.WEATHER_CODES.UNKNOWN;
    tip = `天气表情挂件 · ${info.label}${w.tempC != null ? ' ' + w.tempC + '°' : ''} · ${w.source}`;
  }
  tray.setToolTip(tip);
  tray.setContextMenu(buildMenu());
}

function buildMenu() {
  const s = state.settings;
  const modeItems = Object.keys(MODE_SIZE).map((m) => ({
    label: MODE_SIZE[m].label,
    type: 'radio',
    checked: s.mode === m,
    click: () => setMode(m)
  }));
  const debugItems = [
    {
      label: '自动（真实接口：小米 → Open-Meteo 降级）',
      type: 'radio',
      checked: !s.debugCode,
      click: () => setDebugCode(null)
    },
    { type: 'separator' },
    ...DEBUG_ITEMS.map((it) => ({
      label: it.label,
      type: 'radio',
      checked: s.debugCode === it.code,
      click: () => setDebugCode(it.code)
    }))
  ];
  const w = state.cache.weather;
  const statusLabel = w
    ? `当前：${(weather.WEATHER_CODES[w.code] || weather.WEATHER_CODES.UNKNOWN).label}${w.tempC != null ? ' ' + w.tempC + '°' : ''}｜${w.source}`
    : '当前：尚未获取天气';

  return Menu.buildFromTemplate([
    { label: statusLabel, enabled: false },
    { label: refreshing ? '正在刷新…' : '立即刷新', enabled: !refreshing, click: () => refresh(true) },
    { type: 'separator' },
    { label: '形态', submenu: modeItems },
    { label: '调试天气（假数据）', submenu: debugItems },
    { type: 'separator' },
    {
      label: '始终置顶',
      type: 'checkbox',
      checked: !!s.alwaysOnTop,
      click: (item) => updateSetting({ alwaysOnTop: item.checked })
    },
    {
      label: '鼠标穿透（开启后请在托盘图标右键关闭）',
      type: 'checkbox',
      checked: !!s.clickThrough,
      click: (item) => updateSetting({ clickThrough: item.checked })
    },
    {
      label: '开机自启',
      type: 'checkbox',
      checked: !!s.autoLaunch,
      click: (item) => updateSetting({ autoLaunch: item.checked })
    },
    { type: 'separator' },
    { label: '设置…', click: openSettings },
    {
      label: '打开日志目录',
      click: () => shell.openPath(path.join(app.getPath('userData'), 'logs'))
    },
    { label: '显示 / 隐藏挂件', click: toggleVisible },
    { type: 'separator' },
    { label: '退出', click: quitApp }
  ]);
}

function createTray() {
  let img = nativeImage.createFromPath(TRAY_PNG);
  if (img.isEmpty()) {
    img = nativeImage.createFromPath(path.join(RENDERER, 'assets', 'ic_expr_happy.png')).resize({ width: 32, height: 32 });
  } else {
    img = img.resize({ width: 20, height: 20 });
  }
  tray = new Tray(img);
  tray.setToolTip('天气表情挂件');
  tray.on('click', () => toggleVisible());
  tray.on('double-click', () => openSettings());
  updateTray();
}

function toggleVisible() {
  if (!win || win.isDestroyed()) return;
  if (win.isVisible()) win.hide();
  else {
    win.show();
    applyClickThrough();
  }
}

function quitApp() {
  isQuitting = true;
  app.quit();
}

// ---------- 设置与数据操作 ----------

function setMode(mode) {
  if (!(mode in MODE_SIZE) || state.settings.mode === mode) return;
  saveBounds();
  state.settings.mode = mode;
  store.save();
  applyMode();
  pushState();
}

function setDebugCode(code) {
  state.settings.debugCode = code || null;
  store.save();
  refresh(true);
}

function updateSetting(patch) {
  const s = state.settings;
  const prev = { ...s };
  // mode 交给 setMode 处理（它需要先按旧形态保存位置，再改值并调整窗口尺寸），
  // 不能先 Object.assign 再调 setMode，否则幂等判断会直接返回、窗口尺寸不更新。
  const nextMode = patch && 'mode' in patch ? patch.mode : undefined;
  const rest = { ...patch };
  delete rest.mode;
  Object.assign(s, rest);
  store.save();
  if (prev.alwaysOnTop !== s.alwaysOnTop) applyAlwaysOnTop();
  if (prev.clickThrough !== s.clickThrough) {
    applyClickThrough();
    if (s.clickThrough && tray) {
      try {
        tray.displayBalloon({
          title: '鼠标穿透已开启',
          content: '挂件当前不接收鼠标事件。右键托盘图标 → 取消“鼠标穿透”即可恢复。'
        });
      } catch (_) {
        /* 某些系统不支持气泡，忽略 */
      }
    }
  }
  if (prev.autoLaunch !== s.autoLaunch) applyAutoLaunch();
  if (nextMode && nextMode !== prev.mode) {
    setMode(nextMode);
  } else {
    pushState();
  }
}

async function refresh(manual) {
  if (refreshing) return;
  refreshing = true;
  lastError = null;
  pushState();
  const s = state.settings;
  try {
    if (!s.debugCode) {
      // IP 定位每 6 小时重新解析一次；手动定位优先
      if (s.location && s.location.source === 'ip' && Date.now() - s.ipLocationAt > IP_LOCATION_TTL_MS) {
        s.location = null;
      }
    }
    const r = await weather.resolveWeather({
      debugCode: s.debugCode,
      location: s.location,
      onLocation: (loc) => {
        s.location = loc;
        s.ipLocationAt = Date.now();
        store.save();
      }
    });
    const w = {
      code: r.code,
      tempC: r.tempC,
      source: r.source,
      updatedAt: r.updatedAt
    };
    state.cache.weather = w;
    store.save();
    weather.log('WeatherRepository', `刷新成功${manual ? '（手动）' : '（定时）'}：code=${w.code} temp=${w.tempC} 来源=${w.source}`);
  } catch (e) {
    lastError = e.message || String(e);
    const old = state.cache.weather;
    // 失败不覆盖缓存：保留上一次成功画面与表情
    weather.log(
      'WeatherRepository',
      `刷新失败${manual ? '（手动）' : '（定时）'}：${lastError}；保留上一次成功画面${old ? `（${old.code}，${old.source}）` : '（无缓存，显示占位）'}`
    );
  } finally {
    refreshing = false;
    pushState();
  }
}

// ---------- IPC ----------

function registerIpc() {
  ipcMain.handle('app:get-state', () => payload());
  ipcMain.handle('app:refresh', () => {
    refresh(true);
    return true;
  });
  ipcMain.handle('app:show-menu', () => {
    const menu = buildMenu();
    menu.popup({ window: win });
  });
  ipcMain.handle('app:open-settings', () => openSettings());
  ipcMain.handle('app:open-logs', () => shell.openPath(path.join(app.getPath('userData'), 'logs')));

  // 拖动窗口：按屏幕坐标差值移动，避免高 DPI 下换算错位
  ipcMain.on('app:drag-start', (_e, pos) => {
    if (!win || win.isDestroyed()) return;
    const b = win.getBounds();
    suppressSizeGuard = true; // 拖动期间由 drag-move 自己锁定尺寸
    dragState = { winX: b.x, winY: b.y, w: b.width, h: b.height, sx: Number(pos.x), sy: Number(pos.y) };
  });
  ipcMain.on('app:drag-move', (_e, pos) => {
    if (!dragState || !win || win.isDestroyed()) return;
    const nx = Math.round(dragState.winX + (Number(pos.x) - dragState.sx));
    const ny = Math.round(dragState.winY + (Number(pos.y) - dragState.sy));
    // 固定宽高：Windows 上 transparent 无边框窗口在连续移动时偶发被系统改尺寸，
    // 这里每次都用 setBounds 锁定设计尺寸，避免拖动后窗口被拉长/拉宽。
    win.setBounds({ x: nx, y: ny, width: dragState.w, height: dragState.h });
  });
  ipcMain.on('app:drag-end', () => {
    dragState = null;
    suppressSizeGuard = false;
    saveBounds();
  });

  ipcMain.handle('settings:update', (_e, patch) => {
    const allowed = {};
    for (const k of ['mode', 'alwaysOnTop', 'clickThrough', 'autoLaunch', 'debugCode']) {
      if (patch && k in patch) allowed[k] = patch[k];
    }
    if ('mode' in allowed && !(allowed.mode in MODE_SIZE)) delete allowed.mode;
    if ('debugCode' in allowed && allowed.debugCode && !weather.WEATHER_CODES[allowed.debugCode]) {
      delete allowed.debugCode;
    }
    const debugChanged = 'debugCode' in allowed && allowed.debugCode !== state.settings.debugCode;
    updateSetting(allowed);
    if (debugChanged) refresh(true);
    return payload();
  });

  ipcMain.handle('settings:search-city', async (_e, keyword) => {
    const q = String(keyword || '').trim();
    if (!q) return [];
    try {
      return await weather.searchCity(q);
    } catch (e) {
      weather.log('Geocoding', `城市搜索失败：${e.message}`);
      throw e;
    }
  });

  ipcMain.handle('settings:set-location', (_e, loc) => {
    if (!loc || !Number.isFinite(Number(loc.latitude)) || !Number.isFinite(Number(loc.longitude))) {
      throw new Error('坐标无效');
    }
    state.settings.location = {
      latitude: Number(loc.latitude),
      longitude: Number(loc.longitude),
      name: String(loc.name || '手动选择'),
      source: 'manual'
    };
    state.settings.ipLocationAt = 0;
    store.save();
    refresh(true);
    return true;
  });

  ipcMain.handle('settings:use-ip', () => {
    state.settings.location = null;
    state.settings.ipLocationAt = 0;
    store.save();
    refresh(true);
    return true;
  });
}

// ---------- 启动 ----------

app.on('second-instance', () => {
  openSettings();
});

app.whenReady().then(() => {
  state = store.load(app.getPath('userData'));
  weather.initLog(app.getPath('userData'));
  weather.log('App', `启动：模式=${state.settings.mode} 调试假数据=${state.settings.debugCode || '关'} 日志目录=${path.join(app.getPath('userData'), 'logs')}`);
  weather.log('App', '提示：桌面挂件每 30 分钟刷新一次；右键挂件或托盘图标可切形态、调试天气与设置城市。');

  registerIpc();
  createWindow();
  createTray();
  applyAutoLaunch();

  // 先用缓存立刻显示，再后台刷新
  setTimeout(() => refresh(false), 600);
  refreshTimer = setInterval(() => refresh(false), REFRESH_INTERVAL_MS);
});

app.on('before-quit', () => {
  isQuitting = true;
  if (refreshTimer) clearInterval(refreshTimer);
});

app.on('window-all-closed', () => {
  // 托盘常驻：挂件窗口隐藏、设置窗口关闭时不退出（退出走托盘/菜单）
});
