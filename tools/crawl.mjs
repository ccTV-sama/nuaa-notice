// 手动/定时抓取：node tools/crawl.mjs [--pages 2] [--enrich 24] [--concurrency 4]
import { load, refresh, state, digest } from '../lib/store.mjs';

const arg = (name, def) => {
  const i = process.argv.indexOf('--' + name);
  return i > -1 ? process.argv[i + 1] : def;
};

await load();
const pages = +(arg('pages', 2));
const enrich = +(arg('enrich', 40));
const concurrency = +(arg('concurrency', 5));

console.log(`抓取中：栏目 ${4} 个 × 前 ${pages} 页，补详情 ${enrich} 条，并发 ${concurrency}`);
const r = await refresh({ pages, enrich, concurrency });
console.log('结果:', r);

const d = digest();
console.log('\n=== 分类统计 ===');
for (const c of d.byCategory) console.log(`${c.icon} ${c.key.padEnd(6, ' ')} ${String(c.count).padStart(3)} 条  例：${c.top[0]?.title?.slice(0, 26) || '-'}`);
console.log('\n=== 近三周待办 ===');
for (const u of d.upcoming.slice(0, 8)) console.log(`${u.iso} ${u.time || ''}  ${u.title.slice(0, 34)}`);
console.log('\n=== 最该先看 ===');
for (const n of d.urgent) console.log(`[${n.importance}] ${n.category} · ${n.title.slice(0, 34)}`);
