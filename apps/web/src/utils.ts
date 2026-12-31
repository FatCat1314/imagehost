import { ElMessage } from 'element-plus';
import type { CopyFormat } from '@/api';

/** Link shape a copy action produces; needs only the fields every image payload carries. */
export interface LinkSource {
  name: string;
  url: string;
  thumbUrl: string;
}

export const COPY_FORMAT_OPTIONS: { value: CopyFormat; label: string; hint: string }[] = [
  { value: 'url', label: '直链', hint: 'https://img.example.com/2026/11/abc.webp' },
  { value: 'markdown', label: 'Markdown', hint: '![图片名](https://img.example.com/abc.webp)' },
  { value: 'html', label: 'HTML', hint: '<img src="https://img.example.com/abc.webp" alt="图片名" />' },
  { value: 'bbcode', label: 'BBCode', hint: '[img]https://img.example.com/abc.webp[/img]' },
  { value: 'thumb', label: '缩略图', hint: '缩略图地址，体积小、加载快，适合列表展示' },
];

export function copyFormatLabel(format?: CopyFormat | null): string {
  return COPY_FORMAT_OPTIONS.find((o) => o.value === format)?.label ?? '直链';
}

/** Renders the link for the given format; unknown formats fall back to the plain URL. */
export function buildLinkText(item: LinkSource, format?: CopyFormat | null): string {
  switch (format) {
    case 'markdown':
      return `![${item.name}](${item.url})`;
    case 'html':
      return `<img src="${item.url}" alt="${item.name}" />`;
    case 'bbcode':
      return `[img]${item.url}[/img]`;
    case 'thumb':
      return item.thumbUrl;
    default:
      return item.url;
  }
}

export async function copyText(text: string, tip = '已复制') {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text);
    } else {
      const ta = document.createElement('textarea');
      ta.value = text;
      ta.style.position = 'fixed';
      ta.style.opacity = '0';
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
    }
    ElMessage.success(tip);
  } catch {
    ElMessage.error('复制失败，请手动选择复制');
  }
}

export function debounce<T extends (...args: any[]) => void>(fn: T, wait = 300) {
  let timer: number | undefined;
  return (...args: Parameters<T>) => {
    window.clearTimeout(timer);
    timer = window.setTimeout(() => fn(...args), wait);
  };
}

export function download(url: string, filename: string) {
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.target = '_blank';
  a.rel = 'noopener';
  a.click();
}
