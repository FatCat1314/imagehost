# 图床部署指南

> 技术栈：Node.js Edge（上传/转码/分发） + Spring Boot API（账号/配额/元数据） + Vue 3（管理台），SQLite 存储，图片落本地磁盘。
> 无需 MySQL/Redis，备份 = 复制两个 data 目录。

## 一、环境要求

| 组件 | 版本 | 用途 |
|---|---|---|
| JDK | 17+ | 运行 API |
| Maven | 3.9+ | 仅打包时需要 |
| Node.js | 20+ | 运行 Edge、构建前端 |
| 内存 | 建议 1G+ | 1G 机器请按「附录：小内存调优」配置 |

## 二、目录规划（推荐）

```
/opt/imagehost/
├── api/
│   ├── imagehost-api.jar          ← 打包产物
│   └── data/imagehost.db          ← SQLite（自动创建）
├── edge/
│   ├── package.json / src/
│   ├── public/                    ← Vue 构建产物
│   └── data/uploads/              ← 图片文件（自动创建）
```

## 三、构建

```bash
# 1. 后端（JDK17 + Maven）
cd apps/api
mvn -DskipTests package
# 产物：target/imagehost-api.jar

# 2. 前端
cd apps/web
npm install
npm run build
# 产物：dist/ 整个目录

# 3. Edge 无需构建，部署时 npm install 即可
```

## 四、配置（环境变量）

### Java API

| 变量 | 必填 | 说明 |
|---|---|---|
| `DB_PATH` | 建议 | SQLite 路径，默认 `./data/imagehost.db` |
| `SERVER_PORT` | 否 | 默认 8080 |
| `PUBLIC_BASE_URL` | **是** | 对外主域名，如 `https://img.example.com`（图片直链/OG 用它） |
| `ALLOWED_HOSTS` | 否 | 允许对外服务的域名白名单，逗号分隔 |
| `JWT_SECRET` | **是** | `openssl rand -hex 32` 生成，泄露=所有人可伪造登录 |
| `INTERNAL_TOKEN` | **是** | edge↔api 内部接口令牌，`openssl rand -hex 24` |
| `ADMIN_USERNAME` / `ADMIN_INIT_PASSWORD` | 否 | 初始管理员，默认 admin / Admin@123456，**登录后立即改密** |
| `SITE_NAME` / `SITE_LOGO` | 否 | 站名与 logo URL |
| `MAX_FILE_MB` / `DEFAULT_QUOTA_MB` | 否 | 单文件上限（默认 20MB）/ 默认配额（默认 1024MB） |
| `ALLOWED_TYPES` | 否 | 允许的扩展名，默认 `jpg,jpeg,png,gif,webp,bmp` |
| `SSO_ENABLED` / `SSO_CLIENT_ID` / `SSO_CLIENT_SECRET` | 否 | 奶昔 SSO，见下文第六节 |
| `TURNSTILE_ENABLED` / `TURNSTILE_SITE_KEY` / `TURNSTILE_SECRET_KEY` | 否 | Cloudflare Turnstile 人机验证 |
| `SMTP_HOST` / `SMTP_PORT` / `SMTP_USER` / `SMTP_PASS` / `MAIL_FROM` | 否 | 邮箱验证码邮件；留空则邮件功能停用 |
| `EMAIL_CODE_REQUIRED` | 否 | 注册是否必须邮箱验证码（开 SMTP 后建议 true） |
| `ALLOWED_EMAIL_DOMAINS` | 否 | 自主注册邮箱域白名单，默认 `qq.com,163.com,126.com`；SSO 账号不受限 |

### Edge（Node）

| 变量 | 必填 | 说明 |
|---|---|---|
| `PORT` | 否 | 默认 3000 |
| `API_BASE` | **是** | Java API 地址，如 `http://127.0.0.1:8080` |
| `INTERNAL_TOKEN` | **是** | 与 Java 端一致 |
| `JWT_SECRET` | **是** | 与 Java 端一致 |
| `UPLOAD_DIR` | 否 | 图片存储目录，默认 `./data/uploads` |
| `WEB_DIST` | 否 | 前端构建产物目录，默认 `../web/dist` |
| `PUBLIC_BASE_URL` | 否 | 与 Java 端一致 |
| `MAX_FILE_MB` | 否 | 与 Java 端保持一致 |
| `THUMB_WIDTH` | 否 | 缩略图宽度，默认 480 |
| `REFERER_WHITELIST` | 否 | 防盗链白名单，留空=不防盗链 |
| `TRUST_PROXY` | 否 | 反代环境设 `true`（记录真实 IP） |

Edge 也可以直接在同目录放 `.env` 文件（参考 `.env.example`），无需逐个设置环境变量。

## 五、部署方式

### 方式 A：1Panel 运行环境（推荐）

1. 文件管理创建 `/opt/imagehost`，上传并解压部署包；
2. **Java 运行环境**：项目目录选 `/opt/imagehost/api`，JDK 17，入口 `imagehost-api.jar`，配置上面表格的环境变量；
3. **Node 运行环境**：项目目录选 `/opt/imagehost/edge`，启动命令 `start`，勾选安装依赖，外部端口 3000，`WEB_DIST=/opt/imagehost/edge/public`，`UPLOAD_DIR=/opt/imagehost/edge/data/uploads`；
4. **反向代理**：创建网站 → 反代到 `http://127.0.0.1:3000`，申请 Let's Encrypt 证书。**所有流量（页面/上传/图片直链）都走这一个域名**；
5. 浏览器打开域名 → 初始管理员登录 → 修改密码。

### 方式 B：systemd 手工部署

```bash
# Java
cat >/etc/systemd/system/imagehost-api.service <<'EOF'
[Unit]
Description=ImageHost API
After=network.target
[Service]
WorkingDirectory=/opt/imagehost/api
EnvironmentFile=/opt/imagehost/api/env
ExecStart=/usr/bin/java -Xms256m -Xmx512m -XX:MaxMetaspaceSize=192m -jar imagehost-api.jar
Restart=on-failure
[Install]
WantedBy=multi-user.target
EOF

# Edge
cat >/etc/systemd/system/imagehost-edge.service <<'EOF'
[Unit]
Description=ImageHost Edge
After=network.target imagehost-api.service
[Service]
WorkingDirectory=/opt/imagehost/edge
EnvironmentFile=/opt/imagehost/edge/env
ExecStart=/usr/bin/node --max-old-space-size=256 src/server.js
Restart=on-failure
[Install]
WantedBy=multi-user.target
EOF

systemctl daemon-reload && systemctl enable --now imagehost-api imagehost-edge
```

Nginx 反代示例（唯一入口）：

```nginx
server {
  listen 443 ssl;
  server_name img.example.com;
  client_max_body_size 30m;

  location / {
    proxy_pass http://127.0.0.1:3000;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_http_version 1.1;
    proxy_set_header Connection "";
  }
}
```

## 六、第三方登录 SSO 与 Turnstile（后台可填，任意服务商）

**推荐方式：管理员后台在线配置**。超级管理员登录后进入「站点设置」页：

- **第三方登录（SSO / OIDC）**：填 Issuer（发现地址）、Client ID、Client Secret，可改登录按钮文案；支持任意标准 OIDC 服务商（奶昔、Zitadel、Auth0、Keycloak 等），保存后立即生效，无需重启。页面可一键"测试 Issuer 连通性"验证服务商侧配置。
- **Cloudflare Turnstile 人机验证**：填 Site Key / Secret Key 并打开开关，注册/登录/发码表单即刻启用验证。

服务商侧（如奶昔论坛）创建应用时：应用主页填你的图床域名；**回调地址填 `{PUBLIC_BASE_URL}/api/auth/sso/callback`**（平台要求回调与主页同主机名）。设置页会直接显示该回调地址，照抄即可。

**环境变量方式（仍然有效，作为兜底/初始值）**：`SSO_ENABLED` / `SSO_CLIENT_ID` / `SSO_CLIENT_SECRET` / `SSO_ISSUER` / `TURNSTILE_ENABLED` / `TURNSTILE_SITE_KEY` / `TURNSTILE_SECRET_KEY` 等。后台一旦保存过对应项，数据库值优先于环境变量；删除数据库 settings 表中对应行即恢复环境变量值。

> 注意：Client Secret 只显示一次，请妥善保存；更换 Secret 后在站点设置页重新保存即可。

## 七、API 上传（PicGo / 脚本）

管理员在后台为用户开通 API 权限 → 用户在「API 上传」页创建 Token：

```bash
curl -X POST https://img.example.com/api/upload \
  -H "X-API-Token: ih_xxxxxxxx" \
  -F "file=@./photo.png"
# 返回 url / markdown / html / bbcode
```

PicGo：自定义 Web 上传器，API 地址 `https://img.example.com/api/upload`，Header 加 `X-API-Token`，文件字段名 `file`。

## 八、备份与升级

**备份 = 复制两个目录**（建议停写后复制或使用 `sqlite3 .backup`）：

```
/opt/imagehost/api/data/       数据库
/opt/imagehost/edge/data/      图片文件
```

**升级**：替换 `imagehost-api.jar` / `public/` 内容 → 重启。数据库结构变更由启动期幂等迁移自动完成，无需手工改表。

## 九、本地开发

```bash
cd apps/api  && mvn spring-boot:run      # :8080
cd apps/edge && npm i && npm run dev     # :3000
cd apps/web  && npm i && npm run dev     # :5173（Vite 已配置 /api 代理）
```

联调 SSO 可用 `scripts/mock-oidc.py` 起一个本地 OIDC Provider（默认 :9000），Java 环境变量指向它即可。

## 十、常见问题

| 现象 | 原因/解决 |
|---|---|
| 登录后立即失效 | `JWT_SECRET` 未设置（用了默认值）或两服务不一致 |
| 上传 403/401 | `INTERNAL_TOKEN` 两端不一致 |
| 图片 404 | `UPLOAD_DIR` 不一致或反代未转发 Host（需 `proxy_set_header Host $host`） |
| 直链 IP 显示为容器内网 | `TRUST_PROXY=true` 且反代正确转发 X-Forwarded-For |
| 注册收不到邮件 | 未配 SMTP，或服务商要求 `SMTP_SSL=true`（465 端口） |
| 1G 内存机器转码时被 OOM | 见附录 |

## 附录：小内存（1G）服务器调优

```
Java:  -Xms192m -Xmx256m -XX:MaxMetaspaceSize=160m -XX:MaxDirectMemorySize=64m -XX:+UseSerialGC -Xss512k
Edge:  node --max-old-space-size=160 src/server.js
系统:  swap ≥1G、vm.swappiness=10、vm.vfs_cache_pressure=50
应用:  转码并发限 1；建议前端上传前压缩大图
```
