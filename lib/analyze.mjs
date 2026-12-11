// 分类 / 摘要 / 截止时间 / 重要度 —— 纯规则实现，无外部依赖，可离线复现
import { truncate, isoDate, pad2 } from './util.mjs';

/** 分类规则：key 为分类名，pat 为关键词（权重 1），标题命中权重 ×3 */
export const CATEGORIES = [
  {
    key: '考试考务', color: '#e5484d', icon: '📝',
    pat: ['考试', '监考', '四六级', '四级', '六级', 'CET', '口语考试', '补考', '缓考', '重修', '考场', '考务',
      '试卷', '停课考试', '等级考试', '雅思', '成绩录入', '成绩复核', '违纪', '作弊']
  },
  {
    key: '选课学籍', color: '#3e63dd', icon: '🎓',
    pat: ['选课', '退课', '选课系统', '学分认定', '学分替代', '学籍', '注册', '转专业', '辅修', '微专业',
      '毕业审核', '预审核', '学位', '退学', '休学', '复学', '信息变更', '成绩单', '第二学士学位', '培养计划']
  },
  {
    key: '教学运行', color: '#12a594', icon: '🗓️',
    pat: ['课表', '调课', '停课', '调停课', '教室', '借用教室', '上课', '教学安排', '校历', '班车', '开学',
      '教学周', '作息', '节假日', '课程调整', '线下教学', '线上教学', '监考班车', '教学秩序']
  },
  {
    key: '教材课程', color: '#8e4ec6', icon: '📚',
    pat: ['教材', '选用', '预订', '课程建设', '一流课程', '培养方案修订', '通识', '课程思政', '慕课', '在线课程',
      '金课', '课程大纲', '教学大纲', '课程评估', '新开课', '开课', '课程简介', '课程设置', '课程资源']
  },
  {
    key: '实践毕设', color: '#f76b15', icon: '🔬',
    pat: ['毕业设计', '毕设', '毕业论文', '实习', '实验', '实践', '创新创业', '大创', '创新训练', '竞赛',
      '大赛', '比赛', '数学建模', '挑战杯', '电子设计', '学科竞赛', '创新大赛', '学术论坛', '开放实验',
      '卓越工程师', '产教融合', '基地', '答辩', '开题', '科研训练', '科创']
  },
  {
    key: '教改质量', color: '#0d9488', icon: '🏅',
    pat: ['教改', '教学改革', '教学成果', '教学团队', '项目申报', '立项', '验收', '结题', '中期检查', '评估',
      '认证', '专业建设', '质量工程', '评审', '推荐', '遴选', '示范中心', '教学名师', '青年教师']
  },
  {
    key: '国际交流', color: '#5b5bd6', icon: '🌏',
    pat: ['出国', '出境', '境外', '交流项目', '留学', '交换生', '国际', '联合培养', '海外', '雅思', '托福', '访学']
  },
  {
    key: '公示公告', color: '#64748b', icon: '📢',
    pat: ['公示', '名单', '结果公布', '拟推荐', '拟立项', '获奖', '通报', '评选结果', '征求意见']
  }
];

const URGENT = ['务必', '紧急', '尽快', '截止', '逾期', '最后', '抓紧', '立即', '不可', '未按时'];
const ACTION = ['请', '须', '需要', '应', '登录', '登陆', '提交', '填报', '申请', '报名', '确认', '查询', '下载', '联系'];

/** 分句：保留中文句号/分号/换行 */
export function splitSentences(text = '') {
  return String(text)
    .replace(/\r/g, '')
    .split(/(?<=[。！？；;!?\n])/)
    .map((s) => s.replace(/^[\s　•·\-—\d.、()（）]+/, '').trim())
    .filter((s) => s.length >= 6);
}

const isHeading = (s) => /^((一|二|三|四|五|六|七|八|九|十)[、.]|\d+[、.]\s*$)/.test(s) && s.length < 24;

function grams(s) {
  const set = new Set();
  for (const ch of s.replace(/[^\u4e00-\u9fa5A-Za-z0-9]/g, '')) set.add(ch);
  return set;
}
function similarity(a, b) {
  const A = grams(a), B = grams(b);
  if (!A.size || !B.size) return 0;
  let inter = 0;
  for (const x of A) if (B.has(x)) inter++;
  return inter / Math.min(A.size, B.size);
}

/** 分类：返回 { key, score, hits } */
export function classify(notice) {
  const title = notice.title || '';
  const body = `${notice.listAbstract || ''}\n${notice.text || ''}`.slice(0, 4000);
  let best = { key: '其他通知', score: 0, hits: [] };
  for (const cat of CATEGORIES) {
    let score = 0;
    const hits = [];
    for (const kw of cat.pat) {
      let n = 0, i = -1;
      while ((i = title.indexOf(kw, i + 1)) > -1) n++;
      score += n * 3;
      if (n) hits.push(kw);
      if (body.includes(kw)) { score += 1; hits.push(kw); }
    }
    if (score > best.score) best = { key: cat.key, score, hits: [...new Set(hits)].slice(0, 6) };
  }
  if (best.score < 2) best.key = '其他通知';
  return best;
}

export function categoryMeta(key) {
  const c = CATEGORIES.find((x) => x.key === key);
  return c ? { key: c.key, color: c.color, icon: c.icon } : { key: '其他通知', color: '#8b8b8b', icon: '📄' };
}

/** 12 小时制修正 */
function fixHour(h, mer) {
  if (!mer) return h;
  if (/下午|晚上/.test(mer) && h < 12) return h + 12;
  if (/中午/.test(mer) && h < 11) return h + 12;
  return h;
}

const BRACKET = String.raw`(?:\s*[（(][^）)\n]{1,10}[）)])?`;
const MERIDIEM = String.raw`(上午|下午|晚上|中午)?`;
const HHMM = String.raw`(\d{1,2})\s*[:：]\s*(\d{2})`;

/** 从发布时间推断年份，把「12月10日16:00」规整成 ISO */
export function extractDates(text, baseISO) {
  const out = [];
  const base = baseISO ? new Date(baseISO + 'T00:00:00+08:00') : new Date();
  const by = base.getFullYear(), bm = base.getMonth() + 1;
  const push = (iso, time, raw, idx) => out.push({ iso, time: time || '', raw, idx });
  const inferYear = (mon) => (bm - mon >= 7 ? by + 1 : by);

  const re1 = new RegExp(String.raw`(\d{4})\s*[年\-/.]\s*(\d{1,2})\s*[月\-/.]\s*(\d{1,2})\s*日?` + BRACKET + MERIDIEM + String.raw`\s*` + HHMM, 'g');
  const re2 = new RegExp(String.raw`(\d{1,2})\s*月\s*(\d{1,2})\s*日` + BRACKET + MERIDIEM + String.raw`\s*` + HHMM, 'g');
  const re3 = /(\d{4})\s*[年\-/.]\s*(\d{1,2})\s*[月\-/.]\s*(\d{1,2})\s*日/g;
  const re4 = /(\d{1,2})\s*月\s*(\d{1,2})\s*日/g;
  const re5 = /(\d{4})-(\d{1,2})-(\d{1,2})/g;
  let m;

  while ((m = re1.exec(text))) {
    const h = fixHour(+m[5], m[4]) % 24;
    push(isoDate(+m[1], +m[2], +m[3]), `${pad2(h)}:${m[6]}`, m[0], m.index);
  }
  while ((m = re2.exec(text))) {
    const h = fixHour(+m[4], m[3]) % 24;
    push(isoDate(inferYear(+m[1]), +m[1], +m[2]), `${pad2(h)}:${m[5]}`, m[0], m.index);
  }
  while ((m = re5.exec(text))) push(isoDate(+m[1], +m[2], +m[3]), '', m[0], m.index);
  while ((m = re3.exec(text))) push(isoDate(+m[1], +m[2], +m[3]), '', m[0], m.index);
  while ((m = re4.exec(text))) push(isoDate(inferYear(+m[1]), +m[1], +m[2]), '', m[0], m.index);

  const seen = new Set();
  return out
    .filter((d) => !seen.has(d.iso + d.time) && seen.add(d.iso + d.time))
    .sort((a, b) => (a.iso + a.time).localeCompare(b.iso + b.time));
}

const DEADLINE_HINT = /(截止|之前|前完成|报名时间|申请时间|提交时间|上报|报送|受理|选课时间|开放|结束|至)/;

/** 抽取关键截止时间（最多 3 个） */
export function extractDeadlines(text, baseISO) {
  const dates = extractDates(text, baseISO);
  const scored = dates.map((d) => {
    const around = text.slice(Math.max(0, d.idx - 26), d.idx + 26);
    let s = 0;
    if (DEADLINE_HINT.test(around)) s += 3;
    if (d.time) s += 2;
    if (/至|到/.test(around)) s += 1;
    if (/(前|截止)/.test(around)) s += 2;
    return { ...d, s, sentence: around.replace(/\s+/g, ' ') };
  }).filter((d) => d.s > 0 || d.time);
  scored.sort((a, b) => b.s - a.s || (a.iso + a.time).localeCompare(b.iso + b.time));
  return scored.slice(0, 3).map((d) => ({
    iso: d.iso, time: d.time,
    label: d.raw.replace(/\s+/g, ''),
    context: truncate(d.sentence, 46)
  })).sort((a, b) => (a.iso + a.time).localeCompare(b.iso + b.time));
}

/** 生成摘要：一句话 + 要点列表 */
export function summarize(notice) {
  const text = (notice.text || '').trim();
  const pool = splitSentences(text).filter((s) => !isHeading(s));
  const baseISO = notice.date;

  if (!pool.length) {
    const fallback = (notice.listAbstract || notice.title || '').trim();
    return { abstract: truncate(fallback, 100), points: [], keywords: [] };
  }

  const scored = pool.map((s, i) => {
    const core = s.replace(/[。；，、\s]+$/, '');
    let sc = 0;
    if (ACTION.some((w) => s.includes(w))) sc += 2;
    if (URGENT.some((w) => s.includes(w))) sc += 2;
    if (/\d/.test(s)) sc += 1;
    if (/(\d{1,2}月\d{1,2}日|\d{1,2}[:：]\d{2}|\d{4}年)/.test(s)) sc += 3;
    if (/(系统|平台|网址|邮箱|附件|群|二维码|公众号)/.test(s)) sc += 1;
    if (s.length >= 16 && s.length <= 90) sc += 2;
    else if (s.length > 130) sc -= 1;
    if (i < 3) sc += 1;
    if (/^(各学院|各教学单位|各位同学|各部门|各单位)/.test(s)) sc -= 2;
    if (/^(特此通知|联系人|联系电话)/.test(s)) sc -= 1;
    // 标题式 / 引导式 / 清单式句子信息量低
    if (/[：:]$/.test(core)) sc -= 3;
    if (/(如下|以下|有关事项|具体安排|通知如下)$/.test(core)) sc -= 4;
    if (/^(一|二|三|四|五|六|七|八|九|十)[、.]/.test(core)) sc -= 3;
    if (/^\d+[、.．]/.test(core) && core.length < 20) sc -= 2;
    if (/^[《（(“"]/.test(core)) sc -= 3;
    if (/^附件/.test(core)) sc -= 2;
    if (/[；;]$/.test(s)) sc -= 1;
    if (core.length < 14) sc -= 1;
    return { s, i, sc, core };
  });

  scored.sort((a, b) => b.sc - a.sc || a.i - b.i);
  const picked = [];
  for (const cand of scored) {
    if (picked.length >= 3) break;
    if (picked.some((p) => similarity(p.s, cand.s) > 0.72)) continue;
    if (picked.some((p) => p.s.includes(cand.s) || cand.s.includes(p.s))) continue;
    picked.push(cand);
  }
  picked.sort((a, b) => a.i - b.i);

  const points = picked.map((p) => truncate(p.core, 78));
  const better = picked.filter((p) => p.core.length >= 20 && !/^[《（(附件“‘"]/.test(p.core));
  const best = (better.length ? better : picked).sort((a, b) => b.sc - a.sc)[0];
  let abstractSrc = best?.core || notice.listAbstract || notice.title;
  if (abstractSrc.replace(/\s/g, '').length < 18 && (notice.listAbstract || '').length > 20) {
    abstractSrc = notice.listAbstract;
  }
  const deadlines = extractDeadlines(text, baseISO);
  const dlTip = deadlines[0] ? `${deadlines[0].label}${deadlines[0].time ? ' ' + deadlines[0].time : ''}` : '';
  let abstract = truncate(abstractSrc, 100);
  if (dlTip && !abstract.includes(dlTip.slice(0, 6))) abstract = truncate(`${abstractSrc}｜关键时间 ${dlTip}`, 118);

  const kwPool = ['选课', '考试', '监考', '教材', '毕业设计', '实习', '创新创业', '竞赛', '教改', '申报',
    '评审', '公示', '学籍', '学分', '成绩', '课表', '教室', '四六级', '培养方案'];
  return { abstract, points, keywords: kwPool.filter((k) => text.includes(k)).slice(0, 5), deadlines };
}

/** 重要度 0-100 */
export function importance(notice, today = new Date()) {
  let s = 40;
  const title = notice.title || '';
  if (/公示|名单|结果/.test(title)) s -= 6;
  if (/务必|紧急|最后|逾期|截止/.test(title)) s += 14;
  if (URGENT.some((w) => (notice.text || '').includes(w))) s += 6;
  if (/选课|考试|四六级|毕业|学籍|注册|申报|报名/.test(title)) s += 10;
  const dl = (notice.deadlines || [])[0];
  if (dl) {
    const days = Math.round((new Date(dl.iso + 'T23:59:59+08:00') - today) / 86400000);
    if (days >= 0 && days <= 3) s += 22;
    else if (days <= 7) s += 16;
    else if (days <= 20) s += 8;
    else if (days < 0) s -= 12;
  }
  const ageDays = notice.date ? Math.round((today - new Date(notice.date + 'T00:00:00+08:00')) / 86400000) : 30;
  if (ageDays <= 3) s += 8;
  else if (ageDays <= 10) s += 3;
  else if (ageDays > 60) s -= 10;
  if ((notice.clicks || 0) > 3000) s += 6;
  else if ((notice.clicks || 0) > 800) s += 3;
  return Math.max(5, Math.min(99, Math.round(s)));
}

/** 标签 */
export function tags(notice) {
  const t = [];
  const all = `${notice.title}\n${notice.text || ''}`;
  if (/(教务系统|jwxt|教务管理系统)/i.test(all)) t.push('教务系统');
  if (/附件/.test(all)) t.push('含附件');
  if (/公示/.test(notice.title || '')) t.push('公示');
  if (/(各学院|各教学单位|教师)/.test(all) && !/各位同学/.test(all)) t.push('面向教师');
  if (/各位同学|学生|本科生/.test(all)) t.push('面向学生');
  if (/(天目湖)/.test(all)) t.push('天目湖');
  if (/(将军路)/.test(all)) t.push('将军路');
  if (notice.attachments?.length) t.push(`附件${notice.attachments.length}`);
  return [...new Set(t)].slice(0, 5);
}

/** 主入口：给一条通知补全分析字段 */
export function analyze(notice, now = new Date()) {
  const sum = summarize(notice);
  const cls = classify(notice);
  const meta = categoryMeta(cls.key);
  const out = {
    ...notice,
    category: cls.key,
    categoryColor: meta.color,
    categoryIcon: meta.icon,
    matched: cls.hits,
    abstract: sum.abstract,
    points: sum.points,
    keywords: sum.keywords,
    deadlines: sum.deadlines || [],
    tags: tags({ ...notice, deadlines: sum.deadlines || [] })
  };
  out.importance = importance(out, now);
  return out;
}
