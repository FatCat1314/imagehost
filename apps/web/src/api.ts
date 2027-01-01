import axios from 'axios';
import { ElMessage } from 'element-plus';

export const TOKEN_KEY = 'ih_token';

export interface User {
  id: number;
  username: string;
  email: string;
  nickname?: string;
  role: 'USER' | 'ADMIN' | 'SUPER_ADMIN';
  enabled: boolean;
  apiEnabled: boolean;
  quotaBytes: number;
  usedBytes: number;
  createdAt: string;
  avatarUrl?: string | null;
  /** "naixi" when the account signs in through third-party SSO, null for local accounts. */
  ssoProvider?: string | null;
  /** Preferred format used by every copy action. */
  copyFormat?: CopyFormat;
}

/** Link formats a copy action can produce. Stored per account on the server. */
export type CopyFormat = 'url' | 'markdown' | 'html' | 'bbcode' | 'thumb';

export interface ImageItem {
  id: number;
  name: string;
  url: string;
  thumbUrl: string;
  ext: string;
  mimeType: string;
  sizeBytes: number;
  width?: number;
  height?: number;
  albumId?: number | null;
  publicVisible: boolean;
  views: number;
  createdAt: string;
  ownerId: number;
  ownerName?: string;
  /** Upload metadata, returned for admin listings. */
  uploadIp?: string | null;
  uploadIpChain?: string | null;
  uploadBrowser?: string | null;
  uploadOs?: string | null;
  uploadUa?: string | null;
}

export interface Album {
  id: number;
  name: string;
  description?: string;
  coverUrl?: string;
  imageCount: number;
  createdAt: string;
}

export interface ApiToken {
  id: number;
  name: string;
  prefix: string;
  enabled: boolean;
  lastUsedAt?: string;
  expiresAt?: string;
  createdAt: string;
}

export interface PageRes<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

export interface UploadResult extends ImageItem {
  markdown: string;
  html: string;
  bbcode: string;
  dedup?: boolean;
}

export interface Stats {
  users: number;
  images: number;
  totalBytes: number;
  todayUploads: number;
  todayViews: number;
  totalViews: number;
}

export interface PublicConfig {
  siteName: string;
  siteLogo?: string;
  maxFileMb: number;
  allowedTypes: string[];
  defaultQuotaMb: number;
  turnstileEnabled: boolean;
  turnstileSiteKey: string;
  emailCodeRequired: boolean;
  codeResendSeconds: number;
  allowedEmailDomains: string[];
  ssoEnabled: boolean;
  ssoName: string;
}

export interface SendCodeResult {
  message: string;
  ttlSeconds: number;
  resendSeconds: number;
}

export interface RegisterPayload {
  username: string;
  email: string;
  password: string;
  nickname?: string;
  code?: string;
  turnstileToken?: string;
}

export interface AccessLogRow {
  id: number;
  imageId: number;
  ownerId: number;
  ownerName?: string | null;
  imageName?: string | null;
  host?: string | null;
  ip?: string;
  referer?: string;
  userAgent?: string;
  browser?: string;
  os?: string;
  device?: string;
  createdAt: string;
}

export interface RankItem {
  label: string;
  count: number;
  url?: string | null;
}

export interface RanksRes {
  days: number;
  retentionDays: number;
  totalViews: number;
  host: RankItem[];
  ip: RankItem[];
  referer: RankItem[];
  image: RankItem[];
  browser: RankItem[];
  device: RankItem[];
  os: RankItem[];
  userAgent: RankItem[];
}

/** SSO 接入设置（后台可填，保存即生效）。clientSecret 永远不会从后端返回。 */
export interface SsoSettings {
  enabled: boolean;
  name: string;
  issuer: string;
  clientId: string;
  hasClientSecret: boolean;
  scopes: string;
  redirectUri: string;
  authorizeEndpoint: string;
  tokenEndpoint: string;
  userinfoEndpoint: string;
  ready: boolean;
  provider: string;
}

export interface SsoTestResult {
  issuer: string;
  ok: boolean;
  status: number;
  message: string;
  authorizationEndpoint?: string;
  tokenEndpoint?: string;
  userinfoEndpoint?: string;
}

export interface TurnstileSettings {
  enabled: boolean;
  siteKey: string;
  hasSecretKey: boolean;
  ready: boolean;
}

const http = axios.create({ baseURL: '/', timeout: 30_000 });

http.interceptors.request.use((cfg) => {
  const token = localStorage.getItem(TOKEN_KEY);
  if (token) cfg.headers.Authorization = `Bearer ${token}`;
  return cfg;
});

http.interceptors.response.use(
  (r) => r,
  (err) => {
    const status = err.response?.status;
    const message = err.response?.data?.message || err.message || '请求失败';
    if (status === 401) {
      localStorage.removeItem(TOKEN_KEY);
      clearAuthCookie();
      if (!location.pathname.startsWith('/login')) {
        location.href = '/login';
      }
    } else {
      ElMessage.error(message);
    }
    return Promise.reject(err);
  },
);

export function setAuthCookie(token: string) {
  // <img src> cannot send an Authorization header, so private images rely on this cookie.
  document.cookie = `ih_token=${encodeURIComponent(token)}; path=/; max-age=${7 * 24 * 3600}; SameSite=Lax`;
}

export function clearAuthCookie() {
  document.cookie = 'ih_token=; path=/; max-age=0; SameSite=Lax';
}

export const api = {
  publicConfig: () => http.get<PublicConfig>('/api/public/config').then((r) => r.data),
  login: (account: string, password: string) =>
    http.post<{ token: string; user: User }>('/api/auth/login', { account, password }).then((r) => r.data),
  sendCode: (email: string, turnstileToken?: string) =>
    http.post<SendCodeResult>('/api/auth/send-code', { email, turnstileToken }).then((r) => r.data),
  sendResetCode: (email: string, turnstileToken?: string) =>
    http.post<SendCodeResult>('/api/auth/reset/send-code', { email, turnstileToken }).then((r) => r.data),
  resetPassword: (payload: { email: string; code: string; newPassword: string }) =>
    http.post<{ message: string }>('/api/auth/reset/password', payload).then((r) => r.data),
  register: (payload: RegisterPayload) =>
    http.post<{ token: string; user: User }>('/api/auth/register', payload).then((r) => r.data),
  /** Full-page redirect target that starts the OIDC dance. */
  ssoAuthorizeUrl: () => '/api/auth/sso/authorize',
  ssoExchange: (code: string) =>
    http.post<{ token: string; user: User }>('/api/auth/sso/exchange', { code }).then((r) => r.data),
  me: () => http.get<User>('/api/auth/me').then((r) => r.data),
  updateProfile: (payload: { nickname?: string; email?: string; copyFormat?: CopyFormat }) =>
    http.patch<User>('/api/auth/me', payload).then((r) => r.data),
  changePassword: (oldPassword: string, newPassword: string) =>
    http.post('/api/auth/password', { oldPassword, newPassword }).then((r) => r.data),

  images: (params: { page?: number; size?: number; albumId?: number | null; keyword?: string }) =>
    http.get<PageRes<ImageItem>>('/api/images', { params }).then((r) => r.data),
  updateImage: (id: number, payload: { name?: string; albumId?: number | null; publicVisible?: boolean }) =>
    http.patch<ImageItem>(`/api/images/${id}`, payload).then((r) => r.data),
  deleteImage: (id: number) => http.delete(`/api/images/${id}`).then((r) => r.data),
  batchDelete: (ids: number[]) => http.post('/api/images/batch-delete', { ids }).then((r) => r.data),

  albums: () => http.get<Album[]>('/api/albums').then((r) => r.data),
  createAlbum: (payload: { name: string; description?: string }) =>
    http.post<Album>('/api/albums', payload).then((r) => r.data),
  updateAlbum: (id: number, payload: { name: string; description?: string }) =>
    http.patch<Album>(`/api/albums/${id}`, payload).then((r) => r.data),
  deleteAlbum: (id: number) => http.delete(`/api/albums/${id}`).then((r) => r.data),

  tokens: () => http.get<ApiToken[]>('/api/tokens').then((r) => r.data),
  createToken: (payload: { name: string; expiresDays?: number }) =>
    http.post<{ id: number; name: string; token: string; expiresAt?: string }>('/api/tokens', payload).then((r) => r.data),
  deleteToken: (id: number) => http.delete(`/api/tokens/${id}`).then((r) => r.data),

  adminStats: () => http.get<Stats>('/api/admin/stats').then((r) => r.data),
  adminUsers: (params: { page?: number; size?: number; keyword?: string }) =>
    http.get<PageRes<User>>('/api/admin/users', { params }).then((r) => r.data),
  adminUpdateUser: (id: number, payload: Partial<Pick<User, 'enabled' | 'role' | 'quotaBytes' | 'apiEnabled' | 'nickname'>>) =>
    http.patch<User>(`/api/admin/users/${id}`, payload).then((r) => r.data),
  adminDeleteUser: (id: number) =>
    http.delete<{ id: number; username: string; imagesKept: number; message: string }>(`/api/admin/users/${id}`).then((r) => r.data),
  adminImages: (params: { page?: number; size?: number; keyword?: string; ownerId?: number }) =>
    http.get<PageRes<ImageItem>>('/api/admin/images', { params }).then((r) => r.data),
  adminLogs: (params: { page?: number; size?: number; ownerId?: number }) =>
    http.get<PageRes<AccessLogRow>>('/api/admin/logs', { params }).then((r) => r.data),
  adminRanks: (params: { days?: number; from?: number; to?: number; limit?: number } = {}) =>
    http.get<RanksRes>('/api/admin/ranks', { params: { limit: 20, ...params } }).then((r) => r.data),

  adminGetSsoSettings: () =>
    http.get<SsoSettings>('/api/admin/settings/sso').then((r) => r.data),
  adminUpdateSsoSettings: (payload: Partial<SsoSettings & { clientSecret?: string; clearClientSecret?: boolean }>) =>
    http.put<SsoSettings>('/api/admin/settings/sso', payload).then((r) => r.data),
  adminTestSso: (issuer: string) =>
    http.post<SsoTestResult>('/api/admin/settings/sso/test', { issuer }).then((r) => r.data),
  adminGetTurnstileSettings: () =>
    http.get<TurnstileSettings>('/api/admin/settings/turnstile').then((r) => r.data),
  adminUpdateTurnstileSettings: (payload: Partial<TurnstileSettings & { secretKey?: string; clearSecretKey?: boolean }>) =>
    http.put<TurnstileSettings>('/api/admin/settings/turnstile', payload).then((r) => r.data),
};

export function uploadFile(
  file: File,
  options: { albumId?: number | null; publicVisible?: boolean; onProgress?: (percent: number) => void } = {},
) {
  const form = new FormData();
  form.append('file', file);
  if (options.albumId) form.append('albumId', String(options.albumId));
  if (options.publicVisible !== undefined) form.append('publicVisible', options.publicVisible ? '1' : '0');
  return http
    .post<UploadResult>('/api/upload', form, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 120_000,
      onUploadProgress: (e) => {
        if (options.onProgress && e.total) {
          options.onProgress(Math.round((e.loaded / e.total) * 100));
        }
      },
    })
    .then((r) => r.data);
}

export function formatBytes(bytes = 0): string {
  if (bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.min(units.length - 1, Math.floor(Math.log(bytes) / Math.log(1024)));
  return `${(bytes / 1024 ** i).toFixed(i === 0 ? 0 : 1)} ${units[i]}`;
}

export function formatDate(iso?: string): string {
  if (!iso) return '-';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '-';
  return d.toLocaleString('zh-CN', { hour12: false });
}

export default http;
