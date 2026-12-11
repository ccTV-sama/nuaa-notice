// 生成 PWA 图标 PNG（无第三方依赖：手写 zlib + CRC32）
import zlib from 'node:zlib';
import { promises as fs } from 'node:fs';

function crc32(buf) {
  let c, crc = 0xffffffff;
  for (let n = 0; n < buf.length; n++) {
    c = (crc ^ buf[n]) & 0xff;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    crc = (crc >>> 8) ^ c;
  }
  return (crc ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
  const len = Buffer.alloc(4); len.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
  const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(body));
  return Buffer.concat([len, body, crc]);
}

function png(size, pixelFn) {
  const raw = Buffer.alloc((size * 4 + 1) * size);
  for (let y = 0; y < size; y++) {
    const off = y * (size * 4 + 1);
    raw[off] = 0;
    for (let x = 0; x < size; x++) {
      const [r, g, b, a] = pixelFn(x / size, y / size);
      const p = off + 1 + x * 4;
      raw[p] = r; raw[p + 1] = g; raw[p + 2] = b; raw[p + 3] = a;
    }
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(size, 0); ihdr.writeUInt32BE(size, 4);
  ihdr[8] = 8; ihdr[9] = 6; ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0))
  ]);
}

// 圆角矩形 + 渐变 + “山峰”折线 + 底线，与 icon.svg 保持一致
const inRounded = (x, y, r) => {
  const cx = Math.min(Math.max(x, r), 1 - r), cy = Math.min(Math.max(y, r), 1 - r);
  return (x - cx) ** 2 + (y - cy) ** 2 <= r * r || (x >= r && x <= 1 - r) || (y >= r && y <= 1 - r)
    ? ((x >= r && x <= 1 - r) || (y >= r && y <= 1 - r) || (x - cx) ** 2 + (y - cy) ** 2 <= r * r)
    : false;
};
const distToSeg = (px, py, x1, y1, x2, y2) => {
  const dx = x2 - x1, dy = y2 - y1;
  const t = Math.max(0, Math.min(1, ((px - x1) * dx + (py - y1) * dy) / (dx * dx + dy * dy)));
  return Math.hypot(px - (x1 + t * dx), py - (y1 + t * dy));
};

for (const size of [192, 512]) {
  const buf = png(size, (u, v) => {
    const R = 0.22;
    const inside = (u > R && u < 1 - R) || (v > R && v < 1 - R)
      ? true
      : (() => { const cx = u < R ? R : 1 - R, cy = v < R ? R : 1 - R; return (u - cx) ** 2 + (v - cy) ** 2 <= R * R; })();
    if (!inside) return [0, 0, 0, 0];
    // 渐变 #2f6bff → #12c2a3
    const t = Math.min(1, Math.max(0, (u + v) / 2));
    let c = [
      Math.round(47 + (18 - 47) * t),
      Math.round(107 + (194 - 107) * t),
      Math.round(255 + (163 - 255) * t),
      255
    ];
    const w = 0.055;
    const strokes = [
      [0.24, 0.62, 0.5, 0.36], [0.5, 0.36, 0.76, 0.62], // 山峰
      [0.24, 0.75, 0.76, 0.75]                            // 底线
    ];
    for (const s of strokes) {
      if (distToSeg(u, v, ...s) <= w) c = [255, 255, 255, 255];
    }
    return c;
  });
  const path = `public/icon-${size}.png`;
  await fs.writeFile(path, buf);
  console.log('wrote', path, buf.length, 'bytes');
}
