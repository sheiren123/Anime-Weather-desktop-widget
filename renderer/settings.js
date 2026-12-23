'use strict';

const CODES = {
  SUNNY: { label: '晴', expr: '开心' },
  CLOUDY: { label: '多云', expr: '平静' },
  RAINY: { label: '雨', expr: '委屈' },
  THUNDER: { label: '雷阵雨', expr: '害怕' },
  SNOW: { label: '雪', expr: '惊讶' },
  NIGHT: { label: '晴夜', expr: '困倦' },
  UNKNOWN: { label: '未知', expr: '占位' }
};

const $ = (id) => document.getElementById(id);
let current = null;
let toastTimer = null;

function fmtTime(ms) {
  if (!ms) return '—';
  const d = new Date(ms);
  const p = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
}

function render(state) {
  current = state;
  const s = state.settings;
  const w = state.weather;

  // 当前状态
  const stWeather = $('stWeather');
  const stSource = $('stSource');
  if (w) {
    const info = CODES[w.code] || CODES.UNKNOWN;
    stWeather.textContent = `${info.label} ${w.tempC != null ? w.tempC + '°' : ''}（表情：${info.expr}）`;
    stSource.style.display = '';
    stSource.textContent = w.source;
    stSource.className = 'pill' + (w.source.startsWith('小米') ? '' : w.source.startsWith('假数据') ? ' warn' : '');
  } else {
    stWeather.textContent = state.refreshing ? '正在获取…' : '暂无数据';
    stSource.style.display = 'none';
  }
  $('stTime').textContent = w ? fmtTime(w.updatedAt) + (state.refreshing ? '（正在刷新…）' : '') : '—';

  const stErr = $('stError');
  if (state.error) {
    stErr.style.display = '';
    stErr.textContent = `最近一次刷新失败：${state.error}（已保留上一次画面）`;
  } else {
    stErr.style.display = 'none';
  }

  const loc = s.location;
  $('stLocation').textContent = loc
    ? `${loc.name}（${loc.source === 'manual' ? '手动选择' : 'IP 定位'}）`
    : '未定位（刷新时按 IP 自动定位）';
  $('locName').textContent = loc
    ? `${loc.name}（${loc.source === 'manual' ? '手动' : 'IP 定位'}）`
    : '未设置（使用 IP 自动定位）';

  // 形态
  document.querySelectorAll('.mode-btn').forEach((el) => {
    el.classList.toggle('active', el.dataset.mode === s.mode);
  });
  $('cbTop').checked = !!s.alwaysOnTop;
  $('cbThrough').checked = !!s.clickThrough;
  $('cbAuto').checked = !!s.autoLaunch;
  $('selDebug').value = s.debugCode || '';
}

document.querySelectorAll('.mode-btn').forEach((el) => {
  el.addEventListener('click', () => window.api.updateSettings({ mode: el.dataset.mode }));
});

$('cbTop').addEventListener('change', (e) => window.api.updateSettings({ alwaysOnTop: e.target.checked }));
$('cbThrough').addEventListener('change', (e) => window.api.updateSettings({ clickThrough: e.target.checked }));
$('cbAuto').addEventListener('change', (e) => window.api.updateSettings({ autoLaunch: e.target.checked }));
$('selDebug').addEventListener('change', (e) => window.api.updateSettings({ debugCode: e.target.value || null }));

// 城市搜索
const results = $('results');

function toast(text) {
  let el = document.getElementById('toast');
  if (!el) {
    el = document.createElement('span');
    el.id = 'toast';
    el.className = 'toast';
    $('btnSearch').after(el);
  }
  el.textContent = text;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    el.textContent = '';
  }, 3500);
}

async function doSearch() {
  const q = $('cityInput').value.trim();
  if (!q) return;
  results.innerHTML = '<li><span class="sub">搜索中…</span></li>';
  try {
    const list = await window.api.searchCity(q);
    results.innerHTML = '';
    if (!list.length) {
      results.innerHTML = '<li><span class="sub">没有找到匹配的城市，换个写法试试</span></li>';
      return;
    }
    for (const r of list) {
      const li = document.createElement('li');
      const left = document.createElement('span');
      left.textContent = r.name;
      const right = document.createElement('span');
      right.className = 'sub';
      right.textContent = [r.admin1, r.country].filter(Boolean).join(' · ');
      li.append(left, right);
      li.addEventListener('click', async () => {
        try {
          await window.api.setLocation({
            latitude: r.latitude,
            longitude: r.longitude,
            name: [r.name, r.admin1].filter(Boolean).join(' ')
          });
          results.innerHTML = '';
          $('cityInput').value = '';
          toast('已设为 ' + [r.name, r.admin1].filter(Boolean).join(' '));
        } catch (e) {
          toast('设置失败：' + (e.message || e));
        }
      });
      results.appendChild(li);
    }
  } catch (e) {
    results.innerHTML = '';
    const li = document.createElement('li');
    li.innerHTML = '<span class="sub">搜索失败，请检查网络后重试</span>';
    results.appendChild(li);
  }
}

$('btnSearch').addEventListener('click', doSearch);
$('cityInput').addEventListener('keydown', (e) => {
  if (e.key === 'Enter') doSearch();
});
$('btnUseIp').addEventListener('click', async () => {
  await window.api.useIpLocation();
  toast('已切回 IP 自动定位');
});
$('btnLogs').addEventListener('click', () => window.api.openLogs());

window.api.onState(render);
window.api.getState().then(render);
