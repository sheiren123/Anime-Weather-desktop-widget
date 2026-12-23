'use strict';

const fs = require('fs');
const path = require('path');

const DEFAULT_STATE = {
  settings: {
    mode: 'card-small', // card-small(2×2) | card-wide(4×2) | pet
    alwaysOnTop: true,
    clickThrough: false,
    autoLaunch: false,
    debugCode: null, // null=真实接口；否则为 WeatherCode 名称
    location: null, // {latitude, longitude, name, source:'ip'|'manual'}
    ipLocationAt: 0,
    bounds: {} // 各形态的窗口位置
  },
  cache: {
    weather: null // 上一次成功天气 {code, tempC, source, updatedAt}
  }
};

let file = null;
let state = null;

function clone(v) {
  return JSON.parse(JSON.stringify(v));
}

function load(userDataDir) {
  file = path.join(userDataDir, 'state.json');
  state = clone(DEFAULT_STATE);
  try {
    if (fs.existsSync(file)) {
      // 兼容带 BOM 的 UTF-8（手工编辑或某些编辑器保存时可能带 BOM）
      const text = fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, '');
      const raw = JSON.parse(text);
      state.settings = { ...state.settings, ...(raw.settings || {}) };
      state.cache = { ...state.cache, ...(raw.cache || {}) };
    }
  } catch (e) {
    console.warn(`[Store] 读取 state.json 失败，使用默认配置：${e.message}`);
  }
  return state;
}

function save() {
  if (!file) return;
  try {
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, JSON.stringify(state, null, 2), 'utf8');
  } catch (e) {
    console.warn(`[Store] 写入 state.json 失败：${e.message}`);
  }
}

module.exports = {
  load,
  save,
  get state() {
    return state;
  }
};
