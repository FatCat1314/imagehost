import { Router } from 'express';
import fs from 'node:fs';
import { config } from '../config.js';
import { authenticate, optionalAuth, extractToken } from '../auth.js';
import { internal, userApi, ApiError } from '../api-client.js';
import * as storage from '../storage.js';

const router = Router();

const accessCache = new Map();
const ACCESS_TTL = 30_000;
const viewThrottle = new Map();
const VIEW_WINDOW = 60_000;

async function getAccess(id) {
  const now = Date.now();
  const hit = accessCache.get(id);
  if (hit && hit.exp > now) return hit.data;
  const data = await internal.access(id);
  if (accessCache.size > 5000) accessCache.clear();
  accessCache.set(id, { data, exp: now + ACCESS_TTL });
  return data;
}

function hotlinkBlocked(req) {
  if (config.refererWhitelist.length === 0) return false;
  const referer = req.headers.referer;
  if (!referer) return config.requireReferer;
  try {
    const host = new URL(referer).hostname.toLowerCase();
    const self = new URL(config.publicBaseUrl).hostname.toLowerCase();
    return host !== self && !config.refererWhitelist.includes(host);
  } catch {
    return config.requireReferer;
  }
}

function scheduleView(req, id) {
  const now = Date.now();
  const last = viewThrottle.get(id) || 0;
  if (now - last < VIEW_WINDOW) return;
  viewThrottle.set(id, now);
  if (viewThrottle.size > 5000) viewThrottle.clear();
  internal.view(id, {
    ip: req.ip,
    referer: req.headers.referer || null,
    userAgent: req.headers['user-agent'] || null,
    host: req.headers.host || null,
  }).catch(() => {});
}

async function serveImage(req, res, next) {
  try {
    const isThumb = req.path.startsWith('/t/');
    const id = Number(req.params.id);
    if (!Number.isSafeInteger(id) || id <= 0) throw new ApiError(404, '图片不存在');

    const access = await getAccess(id);
    if (!access.found || access.deleted) throw new ApiError(404, '图片不存在');

    if (!access.publicVisible) {
      const user = req.user;
      const allowed = user && (user.role === 'ADMIN' || user.role === 'SUPER_ADMIN'
        || user.userId === access.ownerId);
      if (!allowed) throw new ApiError(403, '该图片未开启直链分享');
    }

    if (hotlinkBlocked(req)) throw new ApiError(403, '该图片禁止外链');

    const key = (isThumb ? access.thumbKey : access.storageKey) || access.storageKey;
    const stat = storage.stat(key);
    if (!stat) throw new ApiError(404, '文件不存在');

    res.setHeader('Content-Type', isThumb ? 'image/webp' : access.mimeType || 'application/octet-stream');
    res.setHeader('Content-Length', stat.size);
    res.setHeader('Cache-Control', 'public, max-age=31536000, immutable');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Cross-Origin-Resource-Policy', 'cross-origin');
    res.setHeader('Last-Modified', stat.mtime.toUTCString());

    fs.createReadStream(storage.resolvePath(key))
      .on('error', next)
      .pipe(res);

    if (!isThumb) scheduleView(req, id);
  } catch (err) {
    next(err);
  }
}

router.get('/i/:id', optionalAuth, serveImage);
router.get('/t/:id', optionalAuth, serveImage);

// ---- deletions need to clean both the row and the bytes ----

router.delete('/api/images/:id', authenticate, async (req, res, next) => {
  try {
    const token = extractToken(req);
    if (!token) throw new ApiError(403, '请使用网页端删除（API Token 仅支持上传）');
    const result = await userApi.deleteImage(token, Number(req.params.id));
    await Promise.all((result.keys || []).map(storage.remove));
    accessCache.delete(Number(req.params.id));
    res.json(result);
  } catch (err) {
    next(err);
  }
});

router.post('/api/images/batch-delete', authenticate, async (req, res, next) => {
  try {
    const token = extractToken(req);
    if (!token) throw new ApiError(403, '请使用网页端删除（API Token 仅支持上传）');
    const ids = Array.isArray(req.body?.ids) ? req.body.ids.map(Number) : [];
    if (ids.length === 0) throw new ApiError(400, 'ids 不能为空');
    const result = await userApi.batchDelete(token, ids);
    await Promise.all((result.keys || []).map(storage.remove));
    ids.forEach((id) => accessCache.delete(id));
    res.json(result);
  } catch (err) {
    next(err);
  }
});

export default router;
