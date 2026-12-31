import jwt from 'jsonwebtoken';
import { config } from './config.js';
import { internal, ApiError } from './api-client.js';

const tokenCache = new Map(); // apiToken -> { user, expiresAt }

export function extractToken(req) {
  const header = req.headers.authorization;
  if (header && header.startsWith('Bearer ')) return header.slice(7).trim();
  const cookie = req.headers.cookie || '';
  const match = cookie.match(/(?:^|;\s*)ih_token=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : null;
}

export function verifyJwt(token) {
  try {
    const payload = jwt.verify(token, config.jwtSecret, { algorithms: ['HS256', 'HS512'] });
    return { userId: Number(payload.sub), username: payload.username, role: payload.role };
  } catch {
    return null;
  }
}

async function verifyApiToken(raw) {
  const cached = tokenCache.get(raw);
  if (cached && cached.expiresAt > Date.now()) return cached.user;
  const res = await internal.verifyToken(raw);
  if (!res?.valid) throw new ApiError(401, res?.reason || 'API Token 无效');
  const user = { userId: res.userId, username: res.username, role: 'USER', viaApiToken: true };
  tokenCache.set(raw, { user, expiresAt: Date.now() + 60_000 });
  return user;
}

/**
 * Accepts either a JWT (Authorization header or ih_token cookie) or an API token
 * (X-API-Token header / api_token query param, used by PicGo style clients).
 */
export async function authenticate(req, res, next) {
  try {
    const apiToken = req.headers['x-api-token'] || req.query.api_token;
    if (apiToken) {
      req.user = await verifyApiToken(String(apiToken).trim());
      return next();
    }
    const token = extractToken(req);
    const user = token ? verifyJwt(token) : null;
    if (!user) throw new ApiError(401, '未登录或登录已过期');
    req.user = user;
    next();
  } catch (err) {
    next(err);
  }
}

/** Optional auth: never rejects, just fills req.user when a valid token exists. */
export function optionalAuth(req, _res, next) {
  const token = extractToken(req);
  const user = token ? verifyJwt(token) : null;
  if (user) req.user = user;
  next();
}

export function requireAdmin(req, _res, next) {
  if (req.user?.role !== 'ADMIN' && req.user?.role !== 'SUPER_ADMIN') {
    return next(new ApiError(403, '需要管理员权限'));
  }
  next();
}
