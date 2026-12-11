// 只重跑分析（分类/摘要/截止时间），不重新联网：node tools/reanalyze.mjs
import { load, save, state, digest } from '../lib/store.mjs';

await load();
await save();
console.log(`已重新分析 ${state.notices.length} 条`);

for (const n of state.notices.slice(0, 6)) {
  console.log('\n■', n.title);
  console.log('  分类:', n.category, '| 重要度', n.importance, '| 标签', n.tags.join(','));
  console.log('  摘要:', n.abstract);
  n.points.forEach((p, i) => console.log(`  ${i + 1}.`, p));
  console.log('  截止:', n.deadlines.map((d) => `${d.iso} ${d.time}`).join(' | ') || '—');
}
const d = digest();
console.log('\n分类统计:', d.byCategory.map((c) => `${c.key}=${c.count}`).join('  '));
