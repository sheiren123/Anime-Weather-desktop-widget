'use strict';

// 与 Android 端 ExpressionMapper / WeatherCode 一致
const WEATHER_CODES = {
  SUNNY: { label: '晴', expr: 'happy' },
  CLOUDY: { label: '多云', expr: 'calm' },
  RAINY: { label: '雨', expr: 'sad' },
  THUNDER: { label: '雷阵雨', expr: 'scared' },
  SNOW: { label: '雪', expr: 'surprised' },
  NIGHT: { label: '晴夜', expr: 'sleepy' },
  UNKNOWN: { label: '未知', expr: 'placeholder' }
};

const EXPRESSIONS = ['happy', 'calm', 'sad', 'scared', 'surprised', 'sleepy'];

const app = document.getElementById('app');
const stage = document.getElementById('stage');
const char = document.getElementById('char');
const wLabel = document.getElementById('wLabel');
const wTemp = document.getElementById('wTemp');
const wideLabel = document.getElementById('wideLabel');
const wideTemp = document.getElementById('wideTemp');
const refreshBtn = document.getElementById('refreshBtn');
const wideRefresh = document.getElementById('wideRefresh');

let baseExpr = 'placeholder';
let reactToken = 0;
let drag = null;

function exprSrc(expr) {
  return expr === 'placeholder' ? 'assets/placeholder.svg' : `assets/ic_expr_${expr}.png`;
}

function setExpr(expr) {
  const src = exprSrc(expr);
  if (char.getAttribute('src') !== src) char.setAttribute('src', src);
}

// 点击人物：惊讶 0.38s → 开心 0.62s → 恢复当前天气对应表情
function react() {
  const token = ++reactToken;
  setExpr('surprised');
  stage.classList.remove('pop');
  void stage.offsetWidth; // 重启动画
  stage.classList.add('pop');
  setTimeout(() => {
    if (token !== reactToken) return;
    setExpr('happy');
  }, 380);
  setTimeout(() => {
    if (token !== reactToken) return;
    stage.classList.remove('pop');
    setExpr(baseExpr);
  }, 1000);
}

function render(state) {
  const mode = state.settings.mode || 'card-small';
  if (app.dataset.mode !== mode) app.dataset.mode = mode;

  const w = state.weather;
  const refreshing = !!state.refreshing;
  refreshBtn.classList.toggle('spin', refreshing);
  wideRefresh.classList.toggle('spin', refreshing);

  if (w && w.code) {
    const info = WEATHER_CODES[w.code] || WEATHER_CODES.UNKNOWN;
    baseExpr = info.expr;
    setExpr(baseExpr);
    const temp = w.tempC != null ? `${w.tempC}°` : '';
    wLabel.textContent = info.label;
    wTemp.textContent = temp;
    wideLabel.textContent = info.label;
    wideTemp.textContent = temp;
  } else {
    // 还没有任何成功缓存：首次定位中 / 定位失败或接口全挂
    baseExpr = 'placeholder';
    setExpr(baseExpr);
    const text = state.error ? '请设置城市' : '定位中…';
    wLabel.textContent = text;
    wTemp.textContent = '';
    wideLabel.textContent = text;
    wideTemp.textContent = '';
  }
}

// ---------- 拖动与点击 ----------

app.addEventListener('pointerdown', (e) => {
  if (e.button !== 0) return;
  if (e.target.closest('button')) return;
  drag = { sx: e.screenX, sy: e.screenY, moved: false };
  try {
    app.setPointerCapture(e.pointerId);
  } catch (_) {
    /* ignore */
  }
  window.api.dragStart(e.screenX, e.screenY);
});

app.addEventListener('pointermove', (e) => {
  if (!drag) return;
  if (!drag.moved && Math.hypot(e.screenX - drag.sx, e.screenY - drag.sy) > 3) {
    drag.moved = true;
  }
  if (drag.moved) window.api.dragMove(e.screenX, e.screenY);
});

function endDrag(e) {
  if (!drag) return;
  const wasClick = !drag.moved;
  drag = null;
  window.api.dragEnd();
  try {
    app.releasePointerCapture(e.pointerId);
  } catch (_) {
    /* ignore */
  }
  if (wasClick && e.button === 0) react();
}

app.addEventListener('pointerup', endDrag);
app.addEventListener('pointercancel', (e) => {
  if (!drag) return;
  drag = null;
  window.api.dragEnd();
  try {
    app.releasePointerCapture(e.pointerId);
  } catch (_) {
    /* ignore */
  }
});

// 右键：弹出原生菜单（刷新 / 形态 / 调试天气 / 设置）
window.addEventListener('contextmenu', (e) => {
  e.preventDefault();
  window.api.showMenu();
});

// 刷新按钮
refreshBtn.addEventListener('click', (e) => {
  e.stopPropagation();
  window.api.refresh();
});
wideRefresh.addEventListener('click', (e) => {
  e.stopPropagation();
  window.api.refresh();
});

// 预热六张表情图，避免首次切换时闪白
for (const name of EXPRESSIONS) {
  const img = new Image();
  img.src = exprSrc(name);
}

window.api.onState(render);
window.api.getState().then(render);
