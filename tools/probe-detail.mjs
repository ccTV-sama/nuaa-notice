const url = process.argv[2] || 'https://aao.nuaa.edu.cn/2026/1208/c8230a419893/page.htm';
const r = await fetch(url, { headers: { 'user-agent': 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Mobile Safari/537.36' } });
const t = await r.text();
console.log('status', r.status, 'len', t.length);
const idx = t.indexOf('wp_articlecontent');
console.log('wp_articlecontent idx', idx);
if (idx > -1) console.log(t.slice(idx - 400, idx + 3000));
else {
  const i2 = t.indexOf('v_news_content');
  console.log('v_news_content idx', i2);
  if (i2 > -1) console.log(t.slice(i2 - 400, i2 + 3000));
  else console.log(t.slice(0, 4000));
}
