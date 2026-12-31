import { Router } from 'express';
import multer from 'multer';
import crypto from 'node:crypto';
import path from 'node:path';
import { config } from '../config.js';
import { authenticate } from '../auth.js';
import { internal, ApiError } from '../api-client.js';
import { transform } from '../image-processor.js';
import * as storage from '../storage.js';

const router = Router();

const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: config.maxFileMb * 1024 * 1024, files: 1 },
}).single('file');

function runUpload(req, res) {
  return new Promise((resolve, reject) => {
    upload(req, res, (err) => {
      if (!err) return resolve();
      if (err.code === 'LIMIT_FILE_SIZE') {
        return reject(new ApiError(413, `文件超过 ${config.maxFileMb}MB 限制`));
      }
      if (err.code === 'LIMIT_UNEXPECTED_FILE') {
        return reject(new ApiError(400, '文件字段名应为 file'));
      }
      reject(new ApiError(400, err.message || '上传失败'));
    });
  });
}

/**
 * busboy (via multer) decodes multipart filenames as latin1, so UTF-8 Chinese names arrive as
 * mojibake such as "è¶å...". Restore the original UTF-8 text when the string is latin1-only.
 */
function decodeFileName(name = '') {
  if (!name) return '';
  const isLatin1Only = [...name].every((ch) => ch.codePointAt(0) <= 0xff);
  if (!isLatin1Only) return name;
  const candidate = Buffer.from(name, 'latin1').toString('utf8');
  return candidate.includes('\uFFFD') ? name : candidate;
}

function extFromName(name = '', fallback = '') {
  const ext = path.extname(name).replace('.', '').toLowerCase();
  return (ext || fallback).toLowerCase();
}

/**
 * 取出"有效客户端 IP"：优先 Cloudflare 真实 IP，其次 X-Forwarded-For 首跳，
 * 再退到 X-Real-IP，最后才是直连 socket 地址（即 VPN/代理出口）。
 */
function effectiveClientIp(req) {
  const cf = req.headers['cf-connecting-ip'];
  if (cf) return String(cf).split(',')[0].trim();
  const xff = req.headers['x-forwarded-for'];
  if (xff) return String(xff).split(',')[0].trim();
  const xri = req.headers['x-real-ip'];
  if (xri) return String(xri).trim();
  return req.socket?.remoteAddress || null;
}

/**
 * 完整转发链路，用于审计与识别代理/VPN：
 * peer=直连地址 | xff=原始转发链 | cf=CF 真实 IP | real=反向代理 IP。
 * 若包含多个跳点，即说明经过了代理或 VPN。
 */
function ipChain(req) {
  const parts = [];
  if (req.socket?.remoteAddress) parts.push(`peer=${req.socket.remoteAddress}`);
  const xff = req.headers['x-forwarded-for'];
  if (xff) parts.push(`xff=${String(xff).trim()}`);
  const cf = req.headers['cf-connecting-ip'];
  if (cf) parts.push(`cf=${String(cf).trim()}`);
  const xri = req.headers['x-real-ip'];
  if (xri) parts.push(`real=${String(xri).trim()}`);
  return parts.join(' | ') || null;
}

function links(dto) {
  return {
    id: dto.id,
    name: dto.name,
    url: dto.url,
    thumbUrl: dto.thumbUrl,
    ext: dto.ext,
    mimeType: dto.mimeType,
    size: dto.sizeBytes,
    width: dto.width,
    height: dto.height,
    createdAt: dto.createdAt,
    markdown: `![${dto.name}](${dto.url})`,
    html: `<img src="${dto.url}" alt="${String(dto.name).replace(/"/g, '&quot;')}" />`,
    bbcode: `[img]${dto.url}[/img]`,
  };
}

router.post('/api/upload', authenticate, async (req, res, next) => {
  let savedKeys = [];
  try {
    await runUpload(req, res);
    if (!req.file) throw new ApiError(400, '缺少文件');

    const ownerId = req.user.userId;
    const mime = (req.file.mimetype || '').toLowerCase();
    const originalName = decodeFileName(req.file.originalname);
    const ext = extFromName(originalName, mime.split('/')[1] || '');
    if (!config.allowedExt.includes(ext)) {
      throw new ApiError(415, `仅支持 ${config.allowedExt.join(' / ')}`);
    }
    if (req.file.size === 0) throw new ApiError(400, '文件为空');

    const sha256 = crypto.createHash('sha256').update(req.file.buffer).digest('hex');

    // 1) dedup + quota pre-check in one round trip
    const check = await internal.checkDuplicate(ownerId, sha256);
    if (check.exists && check.image) {
      return res.json({ ...links(check.image), dedup: true });
    }
    if (check.usedBytes + req.file.size > check.quotaBytes) {
      throw new ApiError(413, '存储空间不足，请删除部分图片或联系管理员扩容');
    }

    // 2) normalize image, strip metadata, build thumbnail
    const result = await transform(req.file.buffer, ext);

    const storageKey = storage.buildKey(ownerId, result.ext);
    const thumbKey = storage.buildKey(ownerId, 'webp', true);

    await storage.save(storageKey, result.data);
    savedKeys.push(storageKey);
    await storage.save(thumbKey, result.thumb);
    savedKeys.push(thumbKey);

    // 3) register metadata (quota is charged here, atomically with the row)
    const dto = await internal.createImage({
      ownerId,
      albumId: req.body?.albumId ? Number(req.body.albumId) : null,
      originalName: originalName || `${sha256.slice(0, 8)}.${result.ext}`,
      storageKey,
      thumbKey,
      mimeType: result.mimeType,
      ext: result.ext,
      sizeBytes: result.data.length,
      width: result.width,
      height: result.height,
      sha256,
      publicVisible: req.body?.publicVisible === undefined
        ? true
        : ['1', 'true', 'yes', 'on'].includes(String(req.body.publicVisible).toLowerCase()),
      uploadIp: effectiveClientIp(req),
      uploadIpChain: ipChain(req),
      uploadUa: req.headers['user-agent'] || null,
    });

    // a concurrent identical upload may win the race; report the stored row either way
    if (dto.storageKey && dto.storageKey !== storageKey) {
      await Promise.all(savedKeys.map(storage.remove));
    }
    res.status(201).json(links(dto));
  } catch (err) {
    await Promise.all(savedKeys.map(storage.remove));
    next(err);
  }
});

/** Pre-flight used by the web client to show "already uploaded" before sending bytes. */
router.post('/api/upload/check', authenticate, async (req, res, next) => {
  try {
    const { sha256 } = req.body || {};
    if (!sha256) throw new ApiError(400, '缺少 sha256');
    const check = await internal.checkDuplicate(req.user.userId, String(sha256).toLowerCase());
    res.json({
      exists: check.exists,
      image: check.image ? links(check.image) : null,
      usedBytes: check.usedBytes,
      quotaBytes: check.quotaBytes,
    });
  } catch (err) {
    next(err);
  }
});

router.get('/api/upload/policy', authenticate, async (req, res, next) => {
  try {
    const quota = await internal.quota(req.user.userId);
    res.json({
      maxFileMb: config.maxFileMb,
      allowedTypes: config.allowedExt,
      thumbWidth: config.thumbWidth,
      ...quota,
    });
  } catch (err) {
    next(err);
  }
});

export default router;
