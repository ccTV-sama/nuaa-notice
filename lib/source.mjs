// 站点抓取与解析：南航教务处「通知公告」四个栏目
import { cleanText, decodeEntities, sliceBalancedDiv, joinListDate, absUrl, truncate } from './util.mjs';

export const BASE = 'https://aao.nuaa.edu.cn';

/** 用户指定的四个栏目 */
export const COLUMNS = [
  { id: '8230', name: '教学服务', path: '/8230/list.htm' },
  { id: '8231', name: '学生培养', path: '/8231/list.htm' },
  { id: '8232', name: '教学建设', path: '/8232/list.htm' },
  { id: '8233', name: '教学资源', path: '/8233/list.htm' }
];

const UA = 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36';

export async function fetchText(url, { timeout = 20000, retries = 2 } = {}) {
  let lastErr;
  for (let i = 0; i <= retries; i++) {
    try {
      const res = await fetch(url, {
        headers: {
          'user-agent': UA,
          'accept': 'text/html,application/xhtml+xml,*/*;q=0.8',
          'accept-language': 'zh-CN,zh;q=0.9'
        },
        signal: AbortSignal.timeout(timeout),
        redirect: 'follow'
      });
      if (!res.ok) throw new Error(`HTTP ${res.status} ${url}`);
      const buf = await res.arrayBuffer();
      return new TextDecoder('utf-8').decode(buf);
    } catch (e) {
      lastErr = e;
      if (i < retries) await new Promise((r) => setTimeout(r, 600 * (i + 1)));
    }
  }
  throw lastErr;
}

/** 解析一页列表 */
export function parseList(html, column) {
  const items = [];
  const re = /<div class="p-list-item[^"]*">/g;
  const starts = [];
  let m;
  while ((m = re.exec(html))) starts.push(m.index);
  for (let i = 0; i < starts.length; i++) {
    const chunk = html.slice(starts[i], i + 1 < starts.length ? starts[i + 1] : starts[i] + 4000);
    const href = /<a[^>]+href="([^"]+)"/.exec(chunk)?.[1] || '';
    const titleHtml = /<h3 class="title">([\s\S]*?)<\/h3>/.exec(chunk)?.[1] || '';
    const title = cleanText(titleHtml);
    if (!title || !href) continue;
    const dm = /<div class="date[^"]*">\s*<span>(\d{1,2})<\/span>\s*<em>([\d-]{6,7})<\/em>/i.exec(chunk);
    const date = dm ? joinListDate(dm[2], dm[1]) : '';
    const clicks = +(/点击:\((\d+)\)/.exec(chunk)?.[1] || /点击[：:]\s*\(?(\d+)\)?/.exec(chunk)?.[1] || 0);
    const source = cleanText(/<span>来源[：:]\s*([^<]*)<\/span>/.exec(chunk)?.[1] || '');
    const des = cleanText(/<div class="des">([\s\S]*?)<\/div>/.exec(chunk)?.[1] || '');
    const id = /c\d+a(\d+)/.exec(href)?.[1] || href;
    items.push({
      id, column: column.id, columnName: column.name,
      title, url: absUrl(href, BASE + '/'), date, source, clicks,
      listAbstract: truncate(des.replace(/^(各[^：:]{0,12}[：:])/, ''), 160)
    });
  }
  return items;
}

/** 解析详情页正文、附件 */
export async function parseDetail(url) {
  const html = await fetchText(url);
  const idx = html.search(/<div class=['"]wp_articlecontent['"]/i);
  let bodyHtml = '';
  if (idx > -1) bodyHtml = sliceBalancedDiv(html, idx);
  else {
    const alt = html.indexOf('v_news_content');
    if (alt > -1) bodyHtml = sliceBalancedDiv(html, html.lastIndexOf('<div', alt));
  }
  const text = cleanText(bodyHtml);
  const attachments = [];
  const aRe = /<a[^>]+href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/gi;
  let m;
  while ((m = aRe.exec(bodyHtml))) {
    const href = m[1], label = cleanText(m[2]);
    if (!/(_upload|attach|\.(pdf|docx?|xlsx?|pptx?|zip|rar))(\?|$)/i.test(href)) continue;
    attachments.push({ name: label || decodeURIComponent(href.split('/').pop() || '附件'), url: absUrl(href, BASE + '/') });
  }
  const pubDate = /时间[:：]\s*(\d{4}-\d{1,2}-\d{1,2})/.exec(html)?.[1] || '';
  return { text, bodyHtml, attachments: dedupeBy(attachments, (a) => a.url).slice(0, 8), pubDate };
}

export function dedupeBy(arr, key) {
  const seen = new Set();
  return arr.filter((x) => {
    const k = key(x);
    if (seen.has(k)) return false;
    seen.add(k);
    return true;
  });
}

/** 抓一个栏目的多页列表 */
export async function crawlColumn(column, { pages = 1, onLog = () => {} } = {}) {
  const out = [];
  for (let p = 1; p <= pages; p++) {
    const url = p === 1 ? `${BASE}${column.path}` : `${BASE}${column.path.replace('list.htm', `list${p}.htm`)}`;
    try {
      const html = await fetchText(url);
      const items = parseList(html, column);
      onLog(`[list] ${column.name} p${p} → ${items.length} 条`);
      out.push(...items);
      if (items.length === 0) break;
    } catch (e) {
      onLog(`[list] ${column.name} p${p} 失败: ${e.message}`);
      break;
    }
  }
  return out;
}
