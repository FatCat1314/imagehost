import path from 'node:path';
import fs from 'node:fs';

const bool = (v, d = false) => (v == null ? d : ['1', 'true', 'yes', 'on'].includes(String(v).toLowerCase()));

export const config = {
  port: Number(process.env.PORT || 3000),
  apiBase: (process.env.API_BASE || 'http://127.0.0.1:8080').replace(/\/$/, ''),
  internalToken: process.env.INTERNAL_TOKEN || 'dev-only-internal-token',
  jwtSecret: process.env.JWT_SECRET || 'dev-only-secret-change-me-0123456789abcdef',
  uploadDir: path.resolve(process.env.UPLOAD_DIR || './data/uploads'),
  publicBaseUrl: (process.env.PUBLIC_BASE_URL || `http://localhost:${process.env.PORT || 3000}`).replace(/\/$/, ''),
  maxFileMb: Number(process.env.MAX_FILE_MB || 20),
  thumbWidth: Number(process.env.THUMB_WIDTH || 480),
  allowedExt: (process.env.ALLOWED_TYPES || 'jpg,jpeg,png,gif,webp,bmp')
    .split(',').map((s) => s.trim().toLowerCase()).filter(Boolean),
  refererWhitelist: (process.env.REFERER_WHITELIST || '')
    .split(',').map((s) => s.trim().toLowerCase()).filter(Boolean),
  requireReferer: bool(process.env.REQUIRE_REFERER, false),
  trustProxy: bool(process.env.TRUST_PROXY, true),
  webDist: path.resolve(process.env.WEB_DIST || '../web/dist'),
};

export function ensureDirs() {
  for (const dir of [config.uploadDir, path.join(config.uploadDir, '.thumbs')]) {
    fs.mkdirSync(dir, { recursive: true });
  }
}
