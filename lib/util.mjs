// 通用工具：HTML 取文本、实体解码、日期规整
const ENTITIES = {
  amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ',
  ldquo: '“', rdquo: '”', lsquo: '‘', rsquo: '’', mdash: '—', ndash: '–',
  hellip: '…', middot: '·', times: '×', ensp: ' ', emsp: ' ', copy: '©'
};

export function decodeEntities(s = '') {
  return String(s)
    .replace(/&#x([0-9a-fA-F]+);/g, (_, h) => String.fromCodePoint(parseInt(h, 16)))
    .replace(/&#(\d+);/g, (_, d) => String.fromCodePoint(parseInt(d, 10)))
    .replace(/&([a-zA-Z]+);/g, (m, n) => (ENTITIES[n] != null ? ENTITIES[n] : m));
}

export function stripTags(html = '') {
  return decodeEntities(
    String(html)
      .replace(/<script[\s\S]*?<\/script>/gi, ' ')
      .replace(/<style[\s\S]*?<\/style>/gi, ' ')
      .replace(/<br\s*\/?>/gi, '\n')
      .replace(/<\/(p|div|li|tr|h[1-6]|table|section)>/gi, '\n')
      .replace(/<[^>]+>/g, ' ')
  );
}

export function cleanText(html = '') {
  return stripTags(html)
    .replace(/\u00a0|\u3000/g, ' ')
    .replace(/[ \t\f\v]+/g, ' ')
    .replace(/\s*\n\s*/g, '\n')
    .replace(/\n{2,}/g, '\n')
    .trim();
}

/** 从 startIdx 处的 <div 开始，截取配对闭合的 div 内部 HTML */
export function sliceBalancedDiv(html, startIdx) {
  if (startIdx < 0) return '';
  const re = /<div\b[^>]*>|<\/div>/gi;
  re.lastIndex = startIdx;
  let depth = 0, m, open = -1;
  while ((m = re.exec(html))) {
    if (m[0][1] !== '/') {
      if (depth === 0) open = re.lastIndex;
      depth++;
    } else {
      depth--;
      if (depth === 0) return html.slice(open, m.index);
      if (depth < 0) break;
    }
  }
  return html.slice(open > 0 ? open : startIdx, Math.min(html.length, startIdx + 20000));
}

export const pad2 = (n) => String(n).padStart(2, '0');

export function isoDate(y, m, d) {
  return `${y}-${pad2(m)}-${pad2(d)}`;
}

/** 把 "2026-12" + "09" → "2026-12-09" */
export function joinListDate(ym, day) {
  const m = /(\d{4})-(\d{1,2})/.exec(ym || '');
  if (!m) return '';
  return isoDate(+m[1], +m[2], +(day || 1));
}

export function absUrl(href, base = 'https://aao.nuaa.edu.cn/') {
  if (!href) return '';
  try { return new URL(href, base).href; } catch { return href; }
}

export function truncate(s, n = 100) {
  s = String(s || '').trim();
  return s.length > n ? s.slice(0, n - 1) + '…' : s;
}

export function sleep(ms) {
  return new Promise((r) => setTimeout(r, ms));
}
