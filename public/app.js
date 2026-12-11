const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];

const store = {
  get(k, d) { try { return JSON.parse(localStorage.getItem('nuaa:' + k)) ?? d; } catch { return d; } },
  set(k, v) { try { localStorage.setItem('nuaa:' + k, JSON.stringify(v)); } catch {} }
};

const state = {
  column: 'all',
  category: 'all',
  q: '',
  sort: store.get('sort', 'date'),
  items: [],
  columns: [],
  digest: null,
  fav: new Set(store.get('fav', [])),
  read: new Set(store.get('read', [])),
  loading: false
};

const CAT_ORDER = ['全部'];
let catList = [
  { key: '考试考务', color: '#e5484d' }, { key: '选课学籍', color: '#3e63dd' },
  { key: '教学运行', color: '#12a594' }, { key: '教材课程', color: '#8e4ec6' },
  { key: '实践毕设', color: '#f76b15' }, { key: '教改质量', color: '#0d9488' },
  { key: '国际交流', color: '#5b5bd6' }, { key: '公示公告', color: '#64748b' },
  { key: '其他通知', color: '#8b8b8b' }
];

/* ---------------- 通用 ---------------- */
function toast(msg, ms = 1800) {
  const t = $('#toast');
  t.textContent = msg; t.hidden = false;
  clearTimeout(t._t); t._t = setTimeout(() => { t.hidden = true; }, ms);
}
const esc = (s = '') => String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const relDate = (iso) => {
  if (!iso) return '日期未知';
  const d = new Date(iso + 'T00:00:00+08:00');
  const diff = Math.round((Date.now() - d.getTime()) / 86400000);
  if (diff <= 0) return '今天';
  if (diff === 1) return '昨天';
  if (diff < 7) return `${diff} 天前`;
  return iso.slice(5).replace('-', '/');
};
const mmdd = (iso) => (iso ? iso.slice(5).replace('-', '/') : '--/--');

async function api(path) {
  const r = await fetch(path, { headers: { accept: 'application/json' } });
  if (!r.ok) throw new Error('HTTP ' + r.status);
  return r.json();
}

/* ---------------- 渲染：栏目 & 分类 ---------------- */
function renderColumns() {
  const wrap = $('#col-tabs');
  const counts = {};
  for (const n of state.items) for (const id of (n.columnIds || [n.column])) counts[id] = (counts[id] || 0) + 1;
  const list = [{ id: 'all', name: '全部' }, ...state.columns];
  wrap.innerHTML = list.map((c) => `
    <button data-col="${c.id}" class="${state.column === c.id ? 'on' : ''}">
      ${esc(c.name)}${c.id !== 'all' && counts[c.id] ? `<span class="n">${counts[c.id]}</span>` : ''}
    </button>`).join('');
}

function renderChips() {
  const wrap = $('#cat-chips');
  const counts = {};
  for (const n of state.items) counts[n.category] = (counts[n.category] || 0) + 1;
  const cats = Array.isArray(catList) ? catList.filter((c) => c && c.key) : [];
  wrap.innerHTML = [`<button class="chip ${state.category === 'all' ? 'on' : ''}" data-cat="all">全部</button>`,
    ...cats.map((c) => `<button class="chip ${state.category === c.key ? 'on' : ''}" data-cat="${esc(c.key)}">
      <i class="dot" style="background:${c.color}"></i>${esc(c.key)}${counts[c.key] ? `<span style="opacity:.55">${counts[c.key]}</span>` : ''}
    </button>`)].join('');
}

/* ---------------- 列表 ---------------- */
function skeleton(n = 5) {
  $('#list').innerHTML = Array.from({ length: n }, () => '<div class="skel"></div>').join('');
}

function noticeCard(n) {
  const isRead = state.read.has(n.id);
  const fav = state.fav.has(n.id);
  const dl = (n.deadlines || [])[0];
  return `
  <div class="card" data-id="${esc(n.id)}">
    <button class="notice ${isRead ? 'read' : ''}">
      <div class="head">
        <span class="cat" style="--c:${n.categoryColor}">${esc(n.category)}</span>
        <h3 class="title">${esc(n.title)}</h3>
      </div>
      ${n.abstract ? `<p class="sum">${esc(n.abstract)}</p>` : ''}
      <div class="foot">
        <span>${mmdd(n.date)}</span>
        <span>·</span><span>${esc(n.columnName || '')}</span>
        ${(n.tags || []).slice(0, 2).map((t) => `<span class="tag">${esc(t)}</span>`).join('')}
        ${dl ? `<span class="tag dl">⏰ ${esc(dl.label)}${dl.time ? ' ' + dl.time : ''}</span>` : ''}
        <span class="sp"></span>
        <span class="imp"><i><b style="width:${n.importance}%"></b></i>${n.importance}</span>
        <span class="star ${fav ? 'on' : ''}" data-star role="button" aria-label="收藏">${fav ? '★' : '☆'}</span>
      </div>
    </button>
  </div>`;
}

function renderList() {
  const list = $('#list');
  if (!state.items.length) {
    list.innerHTML = '';
    $('#empty').hidden = false;
    $('#list-meta').innerHTML = '';
    return;
  }
  $('#empty').hidden = true;
  list.innerHTML = state.items.map(noticeCard).join('');
  const unread = state.items.filter((n) => !state.read.has(n.id)).length;
  $('#list-meta').innerHTML = `<span>共 ${state.items.length} 条 · 未读 ${unread}</span>
    <span>${state.sort === 'date' ? '按发布时间' : '按重要度'} ↓</span>`;
}

async function loadList() {
  if (state.loading) return;
  state.loading = true;
  skeleton();
  try {
    const p = new URLSearchParams({ sort: state.sort, limit: '300' });
    if (state.column !== 'all') p.set('column', state.column);
    if (state.category !== 'all') p.set('category', state.category);
    if (state.q) p.set('q', state.q);
    const data = await api('/api/notices?' + p);
    state.items = data.items || [];
    renderList();
    $('#subline').textContent = data.updatedAt
      ? `更新 ${new Date(data.updatedAt).toLocaleString('zh-CN', { hour12: false }).slice(5, 16)}`
      : '南京航空航天大学 · 教务处';
  } catch (e) {
    $('#list').innerHTML = `<div class="card panel"><p class="muted">加载失败：${esc(e.message)}。检查服务是否运行，或点击右上角刷新。</p></div>`;
  } finally {
    state.loading = false;
  }
}

/* ---------------- 汇总 ---------------- */
function renderDigest() {
  const d = state.digest;
  const box = $('#digest');
  if (!d) { box.innerHTML = '<div class="skel"></div>'; return; }
  const total = Math.max(1, ...d.byCategory.map((c) => c.count));
  const fmt = (iso, time) => (iso ? `${iso.slice(5)} ${time || ''}`.trim() : '');

  box.innerHTML = `
  <div class="stat-grid">
    <div class="stat"><b>${d.stats.total}</b><span>通知总数</span></div>
    <div class="stat"><b>${d.stats.week}</b><span>近 7 天</span></div>
    <div class="stat"><b>${d.upcoming.length}</b><span>待办节点</span></div>
    <div class="stat"><b>${d.byCategory.length}</b><span>分类</span></div>
  </div>

  <div class="card panel">
    <div class="panel-title">分类分布</div>
    <div class="bars">
      ${d.byCategory.map((c) => `
        <div class="bar-row">
          <span>${c.icon} ${esc(c.key)}</span>
          <span class="bar"><i style="width:${Math.round(c.count / total * 100)}%;background:${c.color}"></i></span>
          <b style="text-align:right;color:var(--text)">${c.count}</b>
        </div>`).join('')}
    </div>
  </div>

  <div class="card panel">
    <div class="panel-title">⏰ 临近截止 / 关键时间</div>
    <div class="timeline">
      ${d.upcoming.length ? d.upcoming.map((u) => `
        <div class="tl" data-id="${esc(u.id)}">
          <div class="when">${fmt(u.iso, u.time)}</div>
          <div class="what">${esc(u.title)}<small>${esc(u.category)} · ${esc(u.label)}</small></div>
        </div>`).join('') : '<div class="empty-mini">近三周没有可识别的截止时间</div>'}
    </div>
  </div>

  <div class="card panel">
    <div class="panel-title">本周要点</div>
    ${d.weekTop.length ? d.weekTop.map((n) => `
      <div class="mini" data-id="${esc(n.id)}">
        <b>${esc(n.title)}</b>
        <small>${esc(n.category)} · ${mmdd(n.date)} · 重要度 ${n.importance}</small>
      </div>`).join('') : '<div class="empty-mini">本周暂无新通知</div>'}
  </div>

  <div class="card panel">
    <div class="panel-title">🔥 最该先看</div>
    ${d.urgent.map((n) => `
      <div class="mini" data-id="${esc(n.id)}">
        <b>${esc(n.title)}</b>
        <small>${esc(n.abstract || '')}</small>
      </div>`).join('') || '<div class="empty-mini">暂无数据</div>'}
  </div>
  <p class="muted" style="text-align:center;padding:4px 0 8px">汇总生成于 ${new Date(d.generatedAt).toLocaleString('zh-CN', { hour12: false }).slice(5, 17)}</p>`;
}

async function loadDigest() {
  try {
    state.digest = await api('/api/digest');
    renderDigest();
  } catch (e) { $('#digest').innerHTML = `<div class="card panel"><p class="muted">汇总加载失败：${esc(e.message)}</p></div>`; }
}

/* ---------------- 详情弹层 ---------------- */
async function openNotice(id) {
  let n = state.items.find((x) => x.id === id)
    || state.digest?.weekTop?.find((x) => x.id === id)
    || state.digest?.upcoming?.find((x) => x.id === id);
  if (!n) {
    try { n = await api('/api/notice/' + encodeURIComponent(id)); } catch { toast('该通知已不在本地缓存'); return; }
  }
  if (!n || !n.title) return;
  markRead(id);
  const mask = $('#sheet-mask'), sheet = $('#sheet');
  const fav = state.fav.has(id);
  $('#sheet-body').innerHTML = `
    <h2>${esc(n.title)}</h2>
    <div class="meta">
      <span class="cat" style="--c:${n.categoryColor}">${esc(n.category)}</span>
      <span>${esc(n.date || '')}</span><span>·</span><span>${esc(n.columnName || '')}</span>
      <span>·</span><span>阅读 ${n.clicks || 0}</span>
    </div>
    <div class="sec">
      <h3>要点</h3>
      <div class="brief">
        <p>${esc(n.abstract || '暂无摘要')}</p>
        ${(n.points || []).length ? `<ul class="points">${n.points.map((p, i) => `<li><b>${i + 1}</b><span>${esc(p)}</span></li>`).join('')}</ul>` : ''}
      </div>
    </div>
    ${(n.deadlines || []).length ? `<div class="sec"><h3>关键时间</h3>
      ${n.deadlines.map((d) => `<div class="dl-item"><span class="d">${esc(d.iso.slice(5))} ${esc(d.time || '')}</span>
        <span>${esc(d.context || d.label)}</span></div>`).join('')}</div>` : ''}
    <div class="sec"><h3>正文（节选）</h3><div class="body-text" id="body-text">加载中…</div></div>
    <div class="sec" id="att-sec" hidden><h3>附件</h3><div id="atts"></div></div>
    <div class="sheet-actions">
      <a class="btn" href="${esc(n.url)}" target="_blank" rel="noopener">查看原文</a>
      <button class="btn ghost" id="btn-fav">${fav ? '★ 已收藏' : '☆ 收藏'}</button>
    </div>`;
  mask.hidden = false; sheet.hidden = false;
  document.body.style.overflow = 'hidden';

  $('#btn-fav').onclick = (e) => {
    e.stopPropagation();
    toggleFav(id);
    $('#btn-fav').textContent = state.fav.has(id) ? '★ 已收藏' : '☆ 收藏';
    renderList(); renderFavs();
  };

  try {
    const full = await api('/api/notice/' + encodeURIComponent(id));
    const bodyEl = $('#body-text');
    if (bodyEl) bodyEl.textContent = (full.text || '').slice(0, 6000) || '（未能获取正文，请查看原文）';
    if (full.attachments?.length) {
      $('#att-sec').hidden = false;
      $('#atts').innerHTML = full.attachments.map((a) =>
        `<a class="att" href="${esc(a.url)}" target="_blank" rel="noopener">📎<span>${esc(a.name)}</span></a>`).join('');
    }
  } catch {
    const bodyEl = $('#body-text'); if (bodyEl) bodyEl.textContent = '（正文获取失败，请查看原文）';
  }
}

function closeSheet() {
  $('#sheet-mask').hidden = true;
  $('#sheet').hidden = true;
  document.body.style.overflow = '';
}

/* ---------------- 收藏 / 已读 ---------------- */
function toggleFav(id) {
  if (state.fav.has(id)) state.fav.delete(id); else state.fav.add(id);
  store.set('fav', [...state.fav]);
  toast(state.fav.has(id) ? '已收藏' : '已取消收藏', 1200);
}
function markRead(id) {
  if (state.read.has(id)) return;
  state.read.add(id); store.set('read', [...state.read]);
}
function renderFavs() {
  const box = $('#fav-list');
  const ids = [...state.fav];
  $('#fav-count').textContent = ids.length;
  if (!ids.length) { box.innerHTML = '<div class="empty-mini">还没有收藏，点通知卡片右下角的 ☆</div>'; return; }
  box.innerHTML = ids.map((id) => {
    const n = state.items.find((x) => x.id === id) ||
      state.digest?.weekTop?.find((x) => x.id === id) ||
      state.digest?.upcoming?.find((x) => x.id === id);
    return `<div class="mini" data-id="${esc(id)}"><b>${esc(n?.title || id)}</b><small>${esc(n?.category || '收藏')} · ${mmdd(n?.date)}</small></div>`;
  }).join('');
  $('#read-count').textContent = state.read.size;
  $('#total').textContent = state.digest?.stats?.total ?? state.items.length;
  $('#updated').textContent = state.digest?.updatedAt
    ? new Date(state.digest.updatedAt).toLocaleString('zh-CN', { hour12: false }).slice(5, 16) : '—';
  $('#sort-label').textContent = state.sort === 'date' ? '按时间' : '按重要度';
}

/* ---------------- 刷新 ---------------- */
async function doRefresh(deep = false) {
  const btn = $('#btn-refresh');
  btn.classList.add('spin');
  try {
    await fetch('/api/refresh' + (deep ? '?deep=1' : ''), { method: 'POST' });
    toast('已开始抓取最新通知…', 1600);
    for (let i = 0; i < 60; i++) {
      await new Promise((r) => setTimeout(r, 1500));
      const h = await api('/api/health');
      if (!h.running) break;
    }
    await Promise.all([loadList(), loadDigest()]);
    renderColumns(); renderChips(); renderFavs();
    toast('已更新');
  } catch (e) {
    toast('刷新失败：' + e.message);
  } finally {
    btn.classList.remove('spin');
  }
}

/* ---------------- 事件绑定 ---------------- */
function switchView(v) {
  $$('.view').forEach((s) => s.classList.toggle('active', s.id === 'view-' + v));
  $$('.tabbar .tab').forEach((b) => b.classList.toggle('active', b.dataset.view === v));
  if (v === 'digest') loadDigest();
  if (v === 'me') renderFavs();
  window.scrollTo({ top: 0 });
}

function bind() {
  $('#col-tabs').addEventListener('click', (e) => {
    const b = e.target.closest('button[data-col]'); if (!b) return;
    state.column = b.dataset.col;
    renderColumns(); loadList();
  });
  $('#cat-chips').addEventListener('click', (e) => {
    const b = e.target.closest('button[data-cat]'); if (!b) return;
    state.category = b.dataset.cat;
    renderChips(); loadList();
  });
  let t;
  $('#q').addEventListener('input', (e) => {
    state.q = e.target.value.trim();
    $('#q-clear').hidden = !state.q;
    clearTimeout(t); t = setTimeout(loadList, 280);
  });
  $('#q-clear').onclick = () => { $('#q').value = ''; state.q = ''; $('#q-clear').hidden = true; loadList(); };
  $('#btn-sort').onclick = () => {
    state.sort = state.sort === 'date' ? 'importance' : 'date';
    store.set('sort', state.sort);
    toast(state.sort === 'date' ? '按发布时间排序' : '按重要度排序');
    loadList(); renderFavs();
  };
  $('#btn-reset').onclick = () => {
    state.column = 'all'; state.category = 'all'; state.q = '';
    $('#q').value = ''; $('#q-clear').hidden = true;
    renderColumns(); renderChips(); loadList();
  };
  $('#btn-refresh').onclick = () => doRefresh(false);
  $('#btn-deep').onclick = () => doRefresh(true);
  $('#btn-clear-read').onclick = () => {
    state.read.clear(); store.set('read', []); renderList(); renderFavs(); toast('已清空已读');
  };

  document.addEventListener('click', (e) => {
    const star = e.target.closest('[data-star]');
    if (star) {
      e.stopPropagation();
      const card = star.closest('[data-id]');
      toggleFav(card.dataset.id);
      star.textContent = state.fav.has(card.dataset.id) ? '★' : '☆';
      star.classList.toggle('on', state.fav.has(card.dataset.id));
      return;
    }
    const target = e.target.closest('[data-id]');
    if (target) { openNotice(target.dataset.id); return; }
  });

  $('#sheet-mask').onclick = closeSheet;
  $$('.tabbar .tab').forEach((b) => (b.onclick = () => switchView(b.dataset.view)));

  // 简易下拉刷新
  let startY = 0, pulling = false;
  window.addEventListener('touchstart', (e) => {
    if (window.scrollY <= 0) { startY = e.touches[0].clientY; pulling = true; }
  }, { passive: true });
  window.addEventListener('touchend', (e) => {
    if (!pulling) return;
    pulling = false;
    const dy = e.changedTouches[0].clientY - startY;
    if (dy > 110) doRefresh(false);
  }, { passive: true });
}

/* ---------------- 启动 ---------------- */
async function boot() {
  bind();
  skeleton();
  try {
    const c = await api('/api/columns');
    state.columns = c.columns || [];
  } catch {
    state.columns = [{ id: '8230', name: '教学服务' }, { id: '8231', name: '学生培养' }, { id: '8232', name: '教学建设' }, { id: '8233', name: '教学资源' }];
  }
  renderColumns();
  try {
    const cc = await api('/api/categories');
    if (cc.categories?.length) catList = cc.categories;
  } catch { /* 保留兜底分类 */ }
  renderChips();
  await loadList();
  renderChips();
  renderFavs();
  loadDigest();

  if ('serviceWorker' in navigator && location.protocol !== 'file:') {
    navigator.serviceWorker.register('/sw.js').catch(() => {});
  }
}

boot();

/* Android 外壳回到前台时调用：静默拉一次最新 */
window.__nuaaRefresh = () => doRefresh(false);
