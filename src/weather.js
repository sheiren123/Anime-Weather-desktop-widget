'use strict';

/**
 * 天气数据层（PC 端，与 Android 端保持同一套规则）。
 *
 * 数据来源优先级：
 *   1. 调试假数据（设置里手动指定天气代码，用于验证“天气 → 表情”映射）
 *   2. 小米天气 wtr-v3（非官方公开接口，集中封装在此；参数为实测可用的公开固定值，不含账号凭证）
 *   3. 小米失败时自动降级 Open-Meteo（无需 API Key，需署名 “Weather data by Open-Meteo.com”）
 *
 * 任何失败都只抛异常，由主进程保留上一次成功画面并记录日志，不影响已显示的表情。
 */

const fs = require('fs');
const path = require('path');

const XIAOMI_URL = 'https://weatherapi.market.xiaomi.com/wtr-v3/weather/all';
const OPEN_METEO_URL = 'https://api.open-meteo.com/v1/forecast';
const GEOCODING_URL = 'https://geocoding-api.open-meteo.com/v1/search';
const TIMEOUT_MS = 8000;

// 归一化天气代码 → 中文天气名、默认表情（与 Android 端 WeatherCode / ExpressionMapper 一致）
const WEATHER_CODES = {
  SUNNY: { label: '晴', expr: 'happy', sampleTempC: 26 },
  CLOUDY: { label: '多云', expr: 'calm', sampleTempC: 22 },
  RAINY: { label: '雨', expr: 'sad', sampleTempC: 18 },
  THUNDER: { label: '雷阵雨', expr: 'scared', sampleTempC: 20 },
  SNOW: { label: '雪', expr: 'surprised', sampleTempC: -2 },
  NIGHT: { label: '晴夜', expr: 'sleepy', sampleTempC: 15 },
  UNKNOWN: { label: '未知', expr: 'placeholder', sampleTempC: 20 }
};

let logFile = null;

function initLog(userDataDir) {
  const dir = path.join(userDataDir, 'logs');
  try {
    fs.mkdirSync(dir, { recursive: true });
    logFile = path.join(dir, 'weather.log');
  } catch (_) {
    logFile = null;
  }
}

function log(tag, msg) {
  const line = `${new Date().toISOString()} [${tag}] ${msg}`;
  console.log(line);
  if (logFile) {
    try {
      // 简单轮转：超过 1MB 重写
      if (fs.existsSync(logFile) && fs.statSync(logFile).size > 1024 * 1024) {
        fs.writeFileSync(logFile, '');
      }
      fs.appendFileSync(logFile, line + '\n');
    } catch (_) {
      /* 日志写失败不影响主流程 */
    }
  }
}

async function fetchJson(url, headers = {}) {
  const res = await fetch(url, {
    headers: { Accept: 'application/json', ...headers },
    signal: AbortSignal.timeout(TIMEOUT_MS)
  });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  return res.json();
}

// ---------- 小米天气（wtr-v3） ----------

function mapXiaomiCode(rawCode, hourOfDay) {
  const n = Number(rawCode);
  if (!Number.isFinite(n)) throw new Error(`小米天气代码非数字：${rawCode}`);
  // 与 Android 端一致：19 点后、6 点前把“晴”显示为晴夜
  const isNight = hourOfDay >= 19 || hourOfDay < 6;
  if (n === 0) return isNight ? 'NIGHT' : 'SUNNY';
  if ([1, 2, 18, 32, 49, 53, 54, 55, 56, 57].includes(n)) return 'CLOUDY';
  if (n === 3) return 'RAINY';
  if (n === 4 || n === 5) return 'THUNDER';
  if ((n >= 6 && n <= 12) || n === 19 || (n >= 21 && n <= 25)) return 'RAINY';
  if ((n >= 13 && n <= 17) || (n >= 26 && n <= 28)) return 'SNOW';
  if ([20, 29, 30, 31].includes(n)) return 'CLOUDY';
  throw new Error(`小米天气代码未识别：${n}`);
}

function parseTemp(value) {
  if (value == null) return null;
  if (typeof value === 'object') {
    const v = Number(value.value);
    return Number.isFinite(v) ? Math.round(v) : null;
  }
  const v = Number(value);
  return Number.isFinite(v) ? Math.round(v) : null;
}

async function fetchXiaomi(latitude, longitude) {
  const qs = new URLSearchParams({
    latitude: latitude.toFixed(4),
    longitude: longitude.toFixed(4),
    isLocated: 'true',
    days: '1',
    appVersion: '1200',
    alpha: 'false',
    locale: 'zh_CN',
    isGlobal: 'false',
    appKey: 'weather20151024',
    sign: 'zUFJoAR2ZVrVfjd3U1fdLHIh2ko',
    romVersion: 'OS2.0.1.0'
  });
  const root = await fetchJson(`${XIAOMI_URL}?${qs.toString()}`, {
    'User-Agent': 'AnimeWeatherWidgetDesktop/0.2 (personal non-commercial)'
  });
  const current = root.current || (root.data && root.data.current);
  if (!current) throw new Error('小米天气响应缺少 current 字段（接口可能已变更）');
  const wf = current.weather;
  let codeRaw = '';
  if (wf && typeof wf === 'object') codeRaw = String(wf.code ?? wf.weatherCode ?? '');
  else if (typeof wf === 'string' || typeof wf === 'number') codeRaw = String(wf);
  codeRaw = codeRaw.trim();
  if (!codeRaw) throw new Error('小米天气响应缺少 current.weather（接口可能已变更）');
  const temp = parseTemp(current.temperature ?? (wf && typeof wf === 'object' ? wf.temperature : null));
  const hour = new Date().getHours();
  const code = mapXiaomiCode(codeRaw, hour);
  log('XiaomiWeather', `小米天气接口返回：rawCode=${codeRaw} temp=${temp} hour=${hour} → code=${code}`);
  return { code, tempC: temp, source: '小米天气接口', updatedAt: Date.now() };
}

// ---------- Open-Meteo（降级） ----------

function mapWmoCode(wmo, isDay) {
  if (wmo === 0) return isDay ? 'SUNNY' : 'NIGHT';
  if ([1, 2, 3, 45, 48].includes(wmo)) return 'CLOUDY';
  if ((wmo >= 51 && wmo <= 67) || (wmo >= 80 && wmo <= 82)) return 'RAINY';
  if ((wmo >= 71 && wmo <= 77) || wmo === 85 || wmo === 86) return 'SNOW';
  if (wmo === 95 || wmo === 96 || wmo === 99) return 'THUNDER';
  throw new Error(`Open-Meteo 未识别的 weather_code=${wmo}`);
}

async function fetchOpenMeteo(latitude, longitude) {
  const qs = new URLSearchParams({
    latitude: latitude.toFixed(4),
    longitude: longitude.toFixed(4),
    current: 'temperature_2m,weather_code,is_day',
    timezone: 'auto'
  });
  const root = await fetchJson(`${OPEN_METEO_URL}?${qs.toString()}`);
  const current = root.current;
  if (!current) throw new Error('Open-Meteo 响应缺少 current 字段');
  if (current.weather_code == null) throw new Error('Open-Meteo 响应缺少 weather_code 字段');
  const wmo = Number(current.weather_code);
  const tempRaw = Number(current.temperature_2m);
  const temp = Number.isFinite(tempRaw) ? Math.round(tempRaw) : null;
  const isDay = Number(current.is_day ?? 1) !== 0;
  const code = mapWmoCode(wmo, isDay);
  log('OpenMeteo', `Open-Meteo 返回：wmo=${wmo} isDay=${isDay} temp=${temp} → code=${code}（降级数据源）`);
  return { code, tempC: temp, source: 'Open-Meteo 降级', updatedAt: Date.now() };
}

// ---------- 定位（PC 端无系统定位权限，采用 IP 粗定位到城市级） ----------

async function locateByIp() {
  // 优先 ipwho.is（支持 lang=zh-CN 返回中文地名，实测本网络可达）；失败再用 ip-api.com 兜底
  try {
    const d = await fetchJson('https://ipwho.is/?lang=zh-CN');
    if (d && d.success !== false && Number.isFinite(Number(d.latitude))) {
      return {
        latitude: Number(d.latitude),
        longitude: Number(d.longitude),
        name: [d.city, d.region].filter(Boolean).join(' ') || d.country || 'IP 定位',
        source: 'ip'
      };
    }
    throw new Error(d && d.message ? d.message : 'ipwho.is 未返回坐标');
  } catch (e1) {
    log('Location', `ipwho.is 定位失败：${e1.message}，尝试 ip-api.com`);
    const d = await fetchJson('http://ip-api.com/json/?lang=zh-CN');
    if (d && d.status === 'success' && Number.isFinite(Number(d.lat))) {
      return {
        latitude: Number(d.lat),
        longitude: Number(d.lon),
        name: [d.city, d.regionName].filter(Boolean).join(' ') || d.country || 'IP 定位',
        source: 'ip'
      };
    }
    throw new Error('IP 定位失败（两个接口均不可用）');
  }
}

async function searchCity(keyword) {
  const qs = new URLSearchParams({ name: keyword, count: '8', language: 'zh', format: 'json' });
  const root = await fetchJson(`${GEOCODING_URL}?${qs.toString()}`);
  const list = Array.isArray(root.results) ? root.results : [];
  return list.map((r) => ({
    name: r.name,
    admin1: r.admin1 || '',
    country: r.country || '',
    latitude: r.latitude,
    longitude: r.longitude
  }));
}

// ---------- 统一入口 ----------

/**
 * 根据设置取当前天气。
 * @param {{debugCode: string|null, location: {latitude:number, longitude:number, name:string, source:string}|null, onLocation?: Function}} opts
 * @returns {Promise<{code:string, tempC:number|null, source:string, updatedAt:number, location:object|null}>}
 */
async function resolveWeather(opts) {
  if (opts.debugCode) {
    const info = WEATHER_CODES[opts.debugCode] || WEATHER_CODES.UNKNOWN;
    return {
      code: opts.debugCode,
      tempC: info.sampleTempC,
      source: '假数据（调试）',
      updatedAt: Date.now(),
      location: opts.location || null
    };
  }

  let loc = opts.location;
  if (!loc) {
    loc = await locateByIp();
    log('Location', `IP 定位成功：${loc.name}（${loc.latitude.toFixed(3)}, ${loc.longitude.toFixed(3)}）`);
    if (typeof opts.onLocation === 'function') opts.onLocation(loc);
  }

  try {
    const r = await fetchXiaomi(loc.latitude, loc.longitude);
    return { ...r, location: loc };
  } catch (e1) {
    log('WeatherRepository', `小米天气接口失败：${e1.message} → 自动降级 Open-Meteo`);
    const r = await fetchOpenMeteo(loc.latitude, loc.longitude);
    return { ...r, location: loc };
  }
}

module.exports = {
  WEATHER_CODES,
  initLog,
  log,
  mapXiaomiCode,
  mapWmoCode,
  fetchXiaomi,
  fetchOpenMeteo,
  locateByIp,
  searchCity,
  resolveWeather
};
