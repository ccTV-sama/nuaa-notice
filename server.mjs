// 手机端服务：静态页面 + /api/*，零依赖
import http from 'node:http';
import os from 'node:os';
import { promises as fs } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { load, refresh, state, digest, query, noticeDetail } from './lib/store.mjs';
import { COLUMNS } from './lib/source.mjs';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PUBLIC = path.join(__dirname, 'public');
const PORT = +(process.env.PORT || 8787);
const HOST = process.env.HOST || '0.0.0.0';
const AUTO_REFRESH_MIN = +(process.env.AUTO_REFRESH_MIN || 30);

const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8', '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon',
  '.webmanifest': 'application/manifest+json; charset=utf-8', '.txt': 'text/plain; charset=utf-8'
};

const json = (res, code, body) => {
  const buf = Buffer.from(JSON.stringify(body));
  res.writeHead(code, {
    'content-type': 'application/json; charset=utf-8',
    'content-length': buf.length,
    'cache-control': 'no-store',
    'access-control-allow-origin': '*'
  });
  res.end(buf);
};

async function serveStatic(req, res, pathname) {
  let rel = decodeURIComponent(pathname);
  if (rel === '/' || rel === '') rel = '/index.html';
  const file = path.join(PUBLIC, rel);
  if (!file.startsWith(PUBLIC)) return json(res, 403, { error: 'forbidden' });
  try {
    const data = await fs.readFile(file);
    const ext = path.extname(file).toLowerCase();
    res.writeHead(200, {
      'content-type': MIME[ext] || 'application/octet-stream',
      'content-length': data.length,
      'cache-control': ext === '.html' ? 'no-cache' : 'public, max-age=600'
    });
    res.end(data);
  } catch {
    res.writeHead(404, { 'content-type': 'text/plain; charset=utf-8' });
    res.end('404 Not Found');
  }
}

function maybeAutoRefresh() {
  if (!state.updatedAt) { refresh({ pages: 2 }).catch(() => {}); return; }
  const age = Date.now() - new Date(state.updatedAt).getTime();
  if (age > AUTO_REFRESH_MIN * 60000 && !state.running) {
    console.log('[auto] 缓存过期，后台刷新');
    refresh({ pages: 1 }).catch((e) => console.error('[auto]', e.message));
  }
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host || 'localhost'}`);
  const p = url.pathname;

  if (req.method === 'OPTIONS') {
    res.writeHead(204, {
      'access-control-allow-origin': '*',
      'access-control-allow-methods': 'GET,POST,OPTIONS',
      'access-control-allow-headers': 'content-type'
    });
    return res.end();
  }

  try {
    if (p === '/api/health') return json(res, 200, { ok: true, total: state.notices.length, updatedAt: state.updatedAt, running: state.running });

    if (p === '/api/columns') return json(res, 200, { columns: COLUMNS });

    if (p === '/api/categories') {
      const { CATEGORIES } = await import('./lib/analyze.mjs');
      return json(res, 200, {
        categories: CATEGORIES.map((c) => ({ key: c.key, color: c.color, icon: c.icon }))
      });
    }

    if (p === '/api/notices') {
      maybeAutoRefresh();
      const data = query({
        column: url.searchParams.get('column'),
        category: url.searchParams.get('category'),
        q: url.searchParams.get('q'),
        days: url.searchParams.get('days'),
        sort: url.searchParams.get('sort') || 'date',
        limit: url.searchParams.get('limit')
      });
      return json(res, 200, data);
    }

    if (p === '/api/digest') {
      maybeAutoRefresh();
      return json(res, 200, digest());
    }

    if (p.startsWith('/api/notice/')) {
      const n = noticeDetail(decodeURIComponent(p.slice('/api/notice/'.length)));
      return n ? json(res, 200, n) : json(res, 404, { error: 'not found' });
    }

    if (p === '/api/refresh') {
      if (state.running) return json(res, 202, { started: false, running: true });
      const deep = url.searchParams.get('deep') === '1';
      refresh({ pages: deep ? 3 : 2, enrich: deep ? 60 : 24 }).catch((e) => console.error(e.message));
      return json(res, 202, { started: true });
    }

    if (p === '/api/log') return json(res, 200, { running: state.running, error: state.lastError, log: state.lastLog.slice(-80) });

    return serveStatic(req, res, p);
  } catch (e) {
    console.error('[err]', e);
    return json(res, 500, { error: e.message });
  }
});

await load();
server.listen(PORT, HOST, () => {
  console.log('');
  console.log('  南航教务通知 · 手机端已启动');
  console.log(`  本机:   http://localhost:${PORT}`);
  for (const ip of localIPs()) console.log(`  手机:   http://${ip}:${PORT}   (同一 WiFi)`);
  console.log('');
  if (!state.notices.length) {
    console.log('  首次运行，正在抓取数据…');
    refresh({ pages: 2 }).catch((e) => console.error('首次抓取失败:', e.message));
  } else {
    maybeAutoRefresh();
  }
});

function localIPs() {
  return Object.values(os.networkInterfaces()).flat()
    .filter((i) => i && i.family === 'IPv4' && !i.internal).map((i) => i.address);
}
