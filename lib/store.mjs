// 数据仓库：抓取编排 + 本地缓存 + 汇总
import { promises as fs } from 'node:fs';
import path from 'node:path';
import { COLUMNS, crawlColumn, parseDetail } from './source.mjs';
import { analyze, CATEGORIES } from './analyze.mjs';

const DATA_DIR = path.resolve(process.cwd(), 'data');
const DATA_FILE = path.join(DATA_DIR, 'notices.json');
const DAY = 86400000;

export const state = {
  notices: [],
  updatedAt: null,
  running: false,
  lastError: null,
  lastLog: []
};

function log(msg) {
  const line = `${new Date().toISOString().slice(11, 19)} ${msg}`;
  state.lastLog.push(line);
  if (state.lastLog.length > 200) state.lastLog.shift();
  console.log('[crawl]', msg);
}

export async function load() {
  try {
    const raw = JSON.parse(await fs.readFile(DATA_FILE, 'utf8'));
    state.notices = (raw.notices || []).map((n) => analyze(n));
    state.updatedAt = raw.updatedAt || null;
    console.log(`[store] 载入 ${state.notices.length} 条缓存，更新时间 ${state.updatedAt}`);
  } catch {
    state.notices = [];
    state.updatedAt = null;
  }
  return state;
}

export async function save() {
  await fs.mkdir(DATA_DIR, { recursive: true });
  await fs.writeFile(DATA_FILE, JSON.stringify({ updatedAt: state.updatedAt, notices: state.notices }, null, 1), 'utf8');
}

async function mapLimit(items, limit, fn) {
  const out = new Array(items.length);
  let i = 0;
  const workers = Array.from({ length: Math.min(limit, items.length) }, async () => {
    while (i < items.length) {
      const idx = i++;
      try { out[idx] = await fn(items[idx], idx); } catch (e) { out[idx] = null; }
    }
  });
  await Promise.all(workers);
  return out;
}

/**
 * 刷新：抓列表 → 合并 → 补抓详情 → 重新分析
 * @param {{pages?:number, enrich?:number, concurrency?:number}} opts
 */
export async function refresh({ pages = 2, enrich = 24, concurrency = 4 } = {}) {
  if (state.running) return { skipped: true, reason: 'running' };
  state.running = true;
  state.lastError = null;
  const started = Date.now();
  try {
    const batches = await Promise.all(COLUMNS.map((c) => crawlColumn(c, { pages, onLog: log })));
    const raw = batches.flat();
    log(`列表合计 ${raw.length} 条`);

    // 同一篇文章可能同时挂在多个栏目：按文章 id 合并
    const byKey = new Map(state.notices.map((n) => [n.id, n]));
    let added = 0;
    for (const item of raw) {
      const old = byKey.get(item.id);
      if (old) {
        const ids = new Set([...(old.columnIds || [old.column]), item.column]);
        const names = [...new Set([...(old.columnNames || [old.columnName]), item.columnName])];
        byKey.set(item.id, {
          ...old, ...item,
          columnIds: [...ids], columnNames: names,
          columnName: names.join(' / '),
          text: old.text, attachments: old.attachments
        });
      } else {
        byKey.set(item.id, { ...item, columnIds: [item.column], columnNames: [item.columnName] });
        added++;
      }
    }

    // 补抓详情：优先新通知
    const need = [...byKey.values()]
      .filter((n) => !n.text)
      .sort((a, b) => (b.date || '').localeCompare(a.date || ''))
      .slice(0, enrich);
    log(`详情待抓 ${need.length} 条（新增 ${added}）`);

    let okDetail = 0;
    await mapLimit(need, concurrency, async (n) => {
      try {
        const d = await parseDetail(n.url);
        n.text = d.text;
        n.attachments = d.attachments;
        if (!n.date && d.pubDate) n.date = d.pubDate;
        okDetail++;
        log(`[detail] ${n.title.slice(0, 22)} → ${d.text.length} 字 / 附件 ${d.attachments.length}`);
      } catch (e) {
        log(`[detail] 失败 ${n.title.slice(0, 18)}: ${e.message}`);
      }
      return n;
    });

    const now = new Date();
    state.notices = [...byKey.values()]
      .map((n) => analyze(n, now))
      .sort((a, b) => (b.date || '').localeCompare(a.date || '') || (b.clicks || 0) - (a.clicks || 0));    state.updatedAt = new Date().toISOString();
    await save();
    log(`完成：${state.notices.length} 条，详情 ${okDetail}，耗时 ${((Date.now() - started) / 1000).toFixed(1)}s`);
    return { added, detail: okDetail, total: state.notices.length, ms: Date.now() - started };
  } catch (e) {
    state.lastError = e.message;
    log(`刷新失败: ${e.message}`);
    throw e;
  } finally {
    state.running = false;
  }
}

const fresh = (n) => n.date && Date.now() - new Date(n.date + 'T00:00:00+08:00').getTime() < 45 * DAY;

/** 汇总：分类统计 + 近一周要点 + 待办时间线 */
export function digest() {
  const now = new Date();
  const pool = state.notices.filter((n) => n.date || n.text);
  const byCategory = CATEGORIES.map((c) => {
    const items = pool.filter((n) => n.category === c.key);
    return {
      key: c.key, icon: c.icon, color: c.color, count: items.length,
      top: [...items].sort((a, b) => b.importance - a.importance).slice(0, 3)
        .map((n) => ({ id: n.id, title: n.title, date: n.date, importance: n.importance }))
    };
  }).filter((c) => c.count > 0).sort((a, b) => b.count - a.count);

  const other = pool.filter((n) => n.category === '其他通知');
  if (other.length) {
    byCategory.push({
      key: '其他通知', icon: '📄', color: '#8b8b8b', count: other.length,
      top: other.slice(0, 3).map((n) => ({ id: n.id, title: n.title, date: n.date, importance: n.importance }))
    });
  }

  const week = pool.filter((n) => n.date && now - new Date(n.date + 'T00:00:00+08:00') <= 7 * DAY);
  const upcoming = pool
    .flatMap((n) => (n.deadlines || []).map((d) => ({ ...d, notice: n })))
    .filter((d) => {
      const t = new Date(d.iso + 'T' + (d.time || '23:59') + ':00+08:00');
      return t >= now && t - now < 21 * DAY;
    })
    .sort((a, b) => new Date(a.iso + 'T' + (a.time || '23:59') + ':00+08:00') - new Date(b.iso + 'T' + (b.time || '23:59') + ':00+08:00'))
    .slice(0, 20)
    .map((d) => ({ iso: d.iso, time: d.time, label: d.label, title: d.notice.title, id: d.notice.id, url: d.notice.url, category: d.notice.category }));

  const urgent = pool.filter(fresh).sort((a, b) => b.importance - a.importance).slice(0, 5)
    .map((n) => ({ id: n.id, title: n.title, abstract: n.abstract, category: n.category, date: n.date, importance: n.importance }));

  return {
    generatedAt: new Date().toISOString(),
    updatedAt: state.updatedAt,
    stats: {
      total: pool.length,
      week: week.length,
      withDeadline: pool.filter((n) => (n.deadlines || []).length).length,
      newest: pool[0]?.date || null
    },
    byCategory,
    weekTop: week.sort((a, b) => b.importance - a.importance).slice(0, 8)
      .map((n) => ({ id: n.id, title: n.title, abstract: n.abstract, category: n.category, date: n.date, importance: n.importance })),
    upcoming,
    urgent
  };
}

export function query({ column, category, q, days, sort = 'date', limit = 200 } = {}) {
  let list = state.notices;
  if (column && column !== 'all') list = list.filter((n) => (n.columnIds || [n.column]).includes(column));
  if (category && category !== 'all') list = list.filter((n) => n.category === category);
  if (days && +days > 0) {
    const t = Date.now() - +days * DAY;
    list = list.filter((n) => !n.date || new Date(n.date + 'T00:00:00+08:00').getTime() >= t);
  }
  if (q) {
    const k = String(q).toLowerCase().trim();
    list = list.filter((n) =>
      (n.title || '').toLowerCase().includes(k) ||
      (n.abstract || '').toLowerCase().includes(k) ||
      (n.text || '').toLowerCase().includes(k) ||
      (n.tags || []).join('').includes(k)
    );
  }
  const sorted = [...list].sort((a, b) =>
    sort === 'importance'
      ? b.importance - a.importance
      : (b.date || '').localeCompare(a.date || '') || (b.clicks || 0) - (a.clicks || 0));
  return {
    total: sorted.length,
    updatedAt: state.updatedAt,
    items: sorted.slice(0, Math.min(500, +limit || 200)).map((n) => ({
      id: n.id, column: n.column, columnName: n.columnName, columnIds: n.columnIds || [n.column],
      title: n.title, url: n.url,
      date: n.date, source: n.source, clicks: n.clicks,
      category: n.category, categoryColor: n.categoryColor, categoryIcon: n.categoryIcon,
      abstract: n.abstract, points: n.points, tags: n.tags, deadlines: n.deadlines,
      importance: n.importance, attachments: (n.attachments || []).length
    }))
  };
}

export function noticeDetail(id) {
  const n = state.notices.find((x) => x.id === id || x.url.includes(id));
  return n || null;
}
