// 下载 Android 命令行工具（走 Node 的 OpenSSL，绕开 Windows schannel 握手失败）
// 用法: node tools/download.mjs <url> <输出文件>
import { createWriteStream, mkdirSync, existsSync, statSync } from 'node:fs';
import { pipeline } from 'node:stream/promises';
import { Readable } from 'node:stream';
import { dirname } from 'node:path';

const url = process.argv[2];
const out = process.argv[3];
if (!url || !out) { console.error('用法: node tools/download.mjs <url> <out>'); process.exit(1); }
if (existsSync(out) && statSync(out).size > 1024 * 1024) {
  console.log('已存在，跳过:', out, (statSync(out).size / 1048576).toFixed(1), 'MB');
  process.exit(0);
}
mkdirSync(dirname(out), { recursive: true });
const res = await fetch(url);
if (!res.ok) { console.error('HTTP', res.status); process.exit(1); }
const total = +(res.headers.get('content-length') || 0);
let got = 0, last = 0;
const src = Readable.fromWeb(res.body);
src.on('data', (c) => {
  got += c.length;
  if (total && got - last > total / 10) {
    last = got;
    console.log(`${(got / 1048576).toFixed(1)} / ${(total / 1048576).toFixed(1)} MB`);
  }
});
await pipeline(src, createWriteStream(out));
console.log('完成:', out, (got / 1048576).toFixed(1), 'MB');
