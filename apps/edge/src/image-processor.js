import sharp from 'sharp';
import { config } from './config.js';

const MIME_BY_EXT = {
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  gif: 'image/gif',
  webp: 'image/webp',
  bmp: 'image/bmp',
};

export const ALLOWED_MIME = new Set(Object.values(MIME_BY_EXT));

/**
 * Re-encodes the original (strips EXIF/GPS) and always produces a webp thumbnail.
 * Animated GIF keeps its frames by storing the original bytes untouched.
 */
export async function transform(buffer, srcExt) {
  const ext = srcExt === 'jpeg' ? 'jpg' : srcExt;
  if (!MIME_BY_EXT[ext]) {
    throw Object.assign(new Error('不支持的图片格式'), { status: 415 });
  }

  const meta = await sharp(buffer, { animated: ext === 'gif' }).metadata();
  const thumb = await sharp(buffer, { animated: false, pages: 1 })
    .rotate()
    .resize({ width: config.thumbWidth, withoutEnlargement: true })
    .webp({ quality: 78 })
    .toBuffer();

  if (ext === 'gif') {
    return {
      data: buffer,
      ext: 'gif',
      mimeType: 'image/gif',
      width: meta.width ?? null,
      height: meta.height ?? null,
      thumb,
      thumbExt: 'webp',
    };
  }

  let pipeline = sharp(buffer).rotate();
  switch (ext) {
    case 'jpg':
      pipeline = pipeline.jpeg({ quality: 88, mozjpeg: true });
      break;
    case 'png':
      pipeline = pipeline.png({ compressionLevel: 9, palette: true });
      break;
    case 'webp':
      pipeline = pipeline.webp({ quality: 88 });
      break;
    case 'bmp': {
      // browsers render png reliably and it is far smaller than bmp
      const data = await pipeline.png({ compressionLevel: 9 }).toBuffer();
      const out = await sharp(data).metadata();
      return {
        data,
        ext: 'png',
        mimeType: 'image/png',
        width: out.width ?? meta.width ?? null,
        height: out.height ?? meta.height ?? null,
        thumb,
        thumbExt: 'webp',
      };
    }
    default:
      break;
  }

  const { data, info } = await pipeline.toBuffer({ resolveWithObject: true });
  return {
    data,
    ext,
    mimeType: MIME_BY_EXT[ext],
    width: info.width ?? meta.width ?? null,
    height: info.height ?? meta.height ?? null,
    thumb,
    thumbExt: 'webp',
  };
}
