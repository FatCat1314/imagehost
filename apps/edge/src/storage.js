import fs from 'node:fs';
import fsp from 'node:fs/promises';
import path from 'node:path';
import crypto from 'node:crypto';
import { config } from './config.js';

const THUMB_PREFIX = '.thumbs/';

export function randomName() {
  return crypto.randomUUID().replace(/-/g, '');
}

export function buildKey(ownerId, ext, isThumb = false) {
  const now = new Date();
  const ym = `${now.getUTCFullYear()}${String(now.getUTCMonth() + 1).padStart(2, '0')}`;
  const name = `${randomName()}.${ext}`;
  return isThumb ? `${THUMB_PREFIX}${ownerId}/${ym}/${name}` : `${ownerId}/${ym}/${name}`;
}

/** Resolves a storage key inside the upload root, blocking traversal. */
export function resolvePath(key) {
  const full = path.resolve(config.uploadDir, key);
  const root = config.uploadDir.endsWith(path.sep) ? config.uploadDir : config.uploadDir + path.sep;
  if (!full.startsWith(root)) {
    throw new Error('invalid storage key');
  }
  return full;
}

export async function save(key, buffer) {
  const full = resolvePath(key);
  await fsp.mkdir(path.dirname(full), { recursive: true });
  await fsp.writeFile(full, buffer);
  return key;
}

export async function remove(key) {
  if (!key) return;
  try {
    await fsp.unlink(resolvePath(key));
  } catch (err) {
    if (err.code !== 'ENOENT') {
      console.warn('[storage] remove failed', key, err.message);
    }
  }
}

export function exists(key) {
  try {
    return fs.existsSync(resolvePath(key));
  } catch {
    return false;
  }
}

export function stat(key) {
  try {
    return fs.statSync(resolvePath(key));
  } catch {
    return null;
  }
}

export { THUMB_PREFIX };
