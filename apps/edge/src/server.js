import 'dotenv/config';
import express from 'express';
import compression from 'compression';
import path from 'node:path';
import fs from 'node:fs';
import { createProxyMiddleware } from 'http-proxy-middleware';
import { config, ensureDirs } from './config.js';
import uploadRoutes from './routes/upload.js';
import imageRoutes from './routes/images.js';
import { ApiError } from './api-client.js';

ensureDirs();

const app = express();
app.disable('x-powered-by');
if (config.trustProxy) app.set('trust proxy', true);

app.use(compression());
// NOTE: do NOT parse bodies globally — proxied /api/** requests must keep their
// raw stream, otherwise http-proxy-middleware hangs waiting for an empty body.
// JSON parsing is mounted only for the edge-owned endpoints that need req.body.
app.post('/api/upload/check', express.json({ limit: '64kb' }), (_req, _res, next) => next());
app.post('/api/images/batch-delete', express.json({ limit: '64kb' }), (_req, _res, next) => next());

app.use((req, res, next) => {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');
  if (req.path.startsWith('/api/') || req.path.startsWith('/i/') || req.path.startsWith('/t/')) {
    res.setHeader('Access-Control-Allow-Origin', req.headers.origin || '*');
    res.setHeader('Access-Control-Allow-Headers', 'Authorization,Content-Type,X-API-Token');
    res.setHeader('Access-Control-Allow-Methods', 'GET,POST,PATCH,DELETE,OPTIONS');
    if (req.method === 'OPTIONS') return res.sendStatus(204);
  }
  next();
});

app.get('/healthz', (_req, res) => {
  res.json({ status: 'ok', uptime: process.uptime(), node: process.version });
});

// 1) upload + delivery are handled here, everything else is proxied upstream
app.use(uploadRoutes);
app.use(imageRoutes);

app.use(createProxyMiddleware({
  target: config.apiBase,
  changeOrigin: true,
  xfwd: true,
  pathFilter: '/api/**',
  proxyTimeout: 30_000,
  on: {
    error: (_err, _req, res) => {
      if (res && !res.headersSent && typeof res.writeHead === 'function') {
        res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
        res.end(JSON.stringify({ message: '核心服务暂时不可用' }));
      }
    },
  },
}));

// 2) Vue SPA
const indexHtml = path.join(config.webDist, 'index.html');
if (fs.existsSync(indexHtml)) {
  app.use(express.static(config.webDist, {
    index: false,
    maxAge: '1h',
    setHeaders: (res, filePath) => {
      if (filePath.endsWith('index.html')) res.setHeader('Cache-Control', 'no-cache');
    },
  }));
  app.get('*', (req, res, next) => {
    if (req.method !== 'GET') return next();
    if (req.path.startsWith('/api/')) return next();
    res.sendFile(indexHtml);
  });
} else {
  app.get('/', (_req, res) => {
    res.status(503).type('text/plain').send('前端未构建：请在 apps/web 执行 npm run build');
  });
}

app.use((req, res) => {
  res.status(404).json({ message: '接口不存在' });
});

// eslint-disable-next-line no-unused-vars
app.use((err, req, res, _next) => {
  const status = err.status || err.statusCode || 500;
  if (status >= 500) console.error('[edge]', req.method, req.originalUrl, err);
  const message = status >= 500 ? '服务器内部错误' : err.message;
  if (res.headersSent) return res.end();
  res.status(status).json({ message });
});

const server = app.listen(config.port, () => {
  console.log(`[edge] listening on :${config.port}  api=${config.apiBase}  uploads=${config.uploadDir}`);
});

for (const signal of ['SIGTERM', 'SIGINT']) {
  process.on(signal, () => {
    console.log(`[edge] ${signal} received, shutting down`);
    server.close(() => process.exit(0));
  });
}
