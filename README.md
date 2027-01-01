# 肥喵公益图床 · FatCat Image Host

一个轻量、可自托管的公益图床：Node.js 负责上传/转码/分发，Spring Boot 负责账号/配额/元数据，Vue 3 提供用户与管理后台。SQLite 存元数据，图片落本地磁盘，无 MySQL / Redis 依赖，1C1G 小机器也能跑。

> 适合个人、社区、博客作者自建图片托管，支持多用户隔离、API Token 上传（PicGo / Typora）、全站访问审计与排行。

## ✨ 特性

**上传与分发**
- 上传自动压缩、去 EXIF、生成 WebP 缩略图；GIF 保留动图
- 同用户相同内容秒传去重，不重复占用配额
- 中文文件名正确还原，历史乱码数据提供一键修复脚本
- 公开直链 / 私有图片；默认关闭防盗链，可直接外链，也可配置 Referer 白名单
- 默认复制格式（直链 / Markdown / HTML / BBCode / 缩略图）全入口统一跟随

**用户与权限**
- 多用户注册登录，数据完全隔离；支持邮箱验证码注册与找回密码
- 三级角色 `USER` / `ADMIN` / `SUPER_ADMIN`：普通管理员仅可管理用户状态、配额、API 权限与昵称，不能设置角色或查看全站图片
- API Token 上传（管理员开通），兼容 PicGo / Typora / 脚本
- 任意 OIDC 服务商第三方登录（SSO + PKCE）：奶昔 / Zitadel / Auth0 / Keycloak 等，**超管后台「站点设置」页直接填 Client ID / Secret，保存即生效**
- Cloudflare Turnstile 人机验证，同样后台可填可开关

**管理与统计**
- 全站图片详情显示上传者 UA / 浏览器 / 系统 / IP
- 管理概览提供 7 项访问排行（图片 ID、IP、浏览器、设备、操作系统、UA 等）+ 访问记录弹窗
- 时间范围支持近 1 小时 / 24 小时 / 7 天 / 30 天 / 自定义起止时间
- 访问记录含时间、图片（可点击新标签打开）、图片用户、IP、浏览器·系统、Referer、UA；分页可跳转任意页，数据保留至少 180 天
- 支持邮箱白名单、单文件上限、用户配额、自定义站点名与 Logo

## 🏗️ 架构

```
浏览器 / PicGo / Typora
        │
        ▼
Node Edge (:3000)                     Spring Boot API (:8080, 内网)
 ├ POST /api/upload   上传/压缩/秒传  ←→  /api/internal/**  (X-Internal-Token)
 ├ GET  /i/:id /t/:id 图片分发          ├ /api/auth/**       注册登录/找回密码/JWT/SSO
 ├ DELETE /api/images/** 删图+删文件    ├ /api/images/**     图库/批量操作
 ├ /api/** 其余请求 ──反向代理──→        ├ /api/albums/**     相册
 └ Vue SPA 静态托管                     ├ /api/tokens/**     API Token
                                        └ /api/admin/**      用户/排行/访问记录/统计
```

所有流量（页面、上传、图片直链）统一走一个对外域名，由 Nginx / 1Panel 反代到 Edge。SQLite 数据库与图片文件分别位于 `api/data/` 与 `edge/data/`，**备份 = 复制两个 data 目录**。

## 📁 目录结构

```
.
├── apps/
│   ├── api/     Spring Boot 3.3 + Java 17 + JPA + SQLite
│   ├── edge/    Node.js 上传/转码/分发网关
│   └── web/     Vue 3 + TypeScript + Element Plus + Vite
├── scripts/     历史数据修复、本地 OIDC 模拟
├── install.sh   一键部署脚本（全新 Linux 服务器一条命令）
└── docs/DEPLOY.md  完整部署文档
```

## 🚀 快速开始

### 一键部署（全新 Linux 服务器）

> 适合 CentOS / Rocky / Alma / Ubuntu / Debian，root 或 sudo，1G 内存起。

```bash
curl -fsSL https://raw.githubusercontent.com/FatCat1314/imagehost/main/install.sh -o install.sh && sudo bash install.sh
```

脚本自动完成：安装 JDK 17 / Maven / Node 20 / Nginx → 构建前后端 → 生成随机密钥 → 注册 systemd 服务 →（可选）Nginx 反代 + HTTPS 证书 → 健康检查。

**所有提问均可直接回车**：

| 提问 | 直接回车的行为 | 也可自定义输入 |
|---|---|---|
| 对外域名 | 用 `http://服务器IP:3000` 直连 | 填已解析的域名（自动配 Nginx，可选 HTTPS） |
| 站点名称 | `图床` | 任意名称 |
| 管理员用户名 | 随机生成（如 `ih_mx4z`） | 自定义 |
| 管理员密码 | 随机生成 14 位强密码 | 自定义 |
| SMTP 邮件 | 跳过（邮件功能停用） | 填 `smtp.qq.com` 等后按提示逐项填写（465/587 端口自动匹配 SSL/STARTTLS） |

管理员账号密码部署完会打印并保存到 `/opt/imagehost/credentials.txt`（600 权限），登录后请改密并可删除该文件。**重复执行同一命令 = 升级**：复用已有配置重新构建并重启，数据不受影响。免交互模式：`sudo DOMAIN=img.example.com ADMIN_USERNAME=admin ADMIN_PASSWORD=xxx NONINTERACTIVE=1 bash install.sh`。部署后防火墙放行 `80、443`（域名）或 `3000`（IP 直连）。

### 环境要求

| 组件 | 版本 |
|---|---|
| JDK | 17+ |
| Maven | 3.9+（仅构建） |
| Node.js | 20+ |
| 内存 | 建议 1G+ |

### 本地开发

```bash
cd apps/api  && mvn spring-boot:run           # :8080
cd apps/edge && npm i && npm run dev          # :3000
cd apps/web  && npm i && npm run dev          # :5173（已配置 /api 代理）
```

联调 SSO 可用 `scripts/mock-oidc.py` 起本地 OIDC Provider（默认 :9000）。

### 构建产物

```bash
cd apps/api && mvn -DskipTests package     # target/imagehost-api.jar
cd apps/web && npm i && npm run build      # dist/
```

## ⚙️ 部署（1Panel / systemd）

推荐 1Panel「运行环境」：Java 运行 `imagehost-api.jar`，Node 运行 `edge`（`npm start`），再建一个反向代理站点指向 `http://127.0.0.1:3000` 并申请 HTTPS 证书。详细步骤与 systemd + Nginx 示例见 [docs/DEPLOY.md](docs/DEPLOY.md)。

服务器目录规划：

```
/opt/imagehost/
├── api/
│   ├── imagehost-api.jar
│   └── data/imagehost.db      # SQLite（自动创建）
└── edge/
    ├── src/ package.json
    ├── public/                # Vue 构建产物
    └── data/uploads/          # 图片文件（自动创建）
```

### 环境变量

Java API 与 Edge 都要配置 `PUBLIC_BASE_URL`、`JWT_SECRET`、`INTERNAL_TOKEN` 且**值保持一致**。

| 变量 | 服务 | 说明 |
|---|---|---|
| `PUBLIC_BASE_URL` | 两者 | 对外主域名，如 `https://img.example.com` |
| `JWT_SECRET` | 两者 | `openssl rand -hex 32` 生成 |
| `INTERNAL_TOKEN` | 两者 | `openssl rand -hex 24` 生成 |
| `API_BASE` | Edge | Java API 地址，如 `http://127.0.0.1:8080` |
| `UPLOAD_DIR` / `WEB_DIST` | Edge | 图片目录 / 前端静态目录 |
| `TRUST_PROXY` | Edge | 反代环境设 `true`，用于记录真实 IP |
| `REFERER_WHITELIST` | Edge | 防盗链白名单，留空=不防盗链 |
| `DB_PATH` | API | SQLite 路径，默认 `./data/imagehost.db` |
| `ADMIN_USERNAME` / `ADMIN_INIT_PASSWORD` | API | 初始管理员，默认 `admin` / `Admin@123456`，**登录后立即改密** |
| `MAX_FILE_MB` / `DEFAULT_QUOTA_MB` | 两者 / API | 单文件上限（20MB）/ 默认配额（1024MB） |
| `SMTP_HOST` / `SMTP_PORT` / `SMTP_USER` / `SMTP_PASS` / `MAIL_FROM` | API | 邮箱验证码与找回密码；留空则邮件功能停用 |
| `EMAIL_CODE_REQUIRED` / `ALLOWED_EMAIL_DOMAINS` | API | 注册邮箱验证与域名白名单 |
| `SSO_ENABLED` / `SSO_CLIENT_ID` / `SSO_CLIENT_SECRET` | API | 第三方登录（可选）；也可由超管在后台「站点设置」页填写，数据库值优先 |
| `TURNSTILE_ENABLED` / `TURNSTILE_SITE_KEY` / `TURNSTILE_SECRET_KEY` | API | 人机验证（可选）；同样支持后台填写 |

Edge 也支持在同一目录放 `.env`（参考 `apps/edge/.env.example`）。

> 安全提示：请务必替换为随机密钥，不要使用配置文件中的默认值；不要把真实密钥提交到仓库。

### SMTP 邮件说明（可选，没配也能跑）

未配置 SMTP 时各功能的表现：

| 功能 | 未配 SMTP | 配好 SMTP 后 |
|---|---|---|
| 注册 | **正常使用**。默认 `EMAIL_CODE_REQUIRED=false`，注册页不显示验证码输入框 | 想强制邮箱验证就设 `EMAIL_CODE_REQUIRED=true`，注册页自动出现验证码框，无需改前端 |
| 发送验证码 | 接口返回 503「邮件服务未配置，请联系管理员」，不会静默失败 | 正常发送 |
| 找回密码 | **不可用**（该页邮箱验证码为必填）。期间用户忘记密码可由管理员在后台直接重置 | 正常使用 |

**后续补配无需重装**：一键部署已把 SMTP 变量预写进 `/opt/imagehost/api/env`（留空），填上后重启即可：

```bash
vim /opt/imagehost/api/env     # 填 SMTP_HOST / SMTP_PORT / SMTP_USER / SMTP_PASS / MAIL_FROM
systemctl restart imagehost-api
```

端口与加密方式必须配套：**465 → `SMTP_SSL=true`、`SMTP_STARTTLS=false`**；**587 → `SMTP_SSL=false`、`SMTP_STARTTLS=true`**（配错是"收不到邮件"的最常见原因）。QQ / 163 等邮箱使用设置里生成的**授权码**，不是邮箱登录密码。

## 🔑 API 上传

管理员在后台为用户开通 API 权限 → 用户在「API 上传」页创建 Token：

```bash
curl -X POST https://img.example.com/api/upload \
  -H "X-API-Token: ih_xxxxxxxx" \
  -F "file=@./photo.png"
# 返回 {"id":1,"url":"...","markdown":"...","html":"...","bbcode":"..."}
```

PicGo：自定义 Web 上传器，地址 `https://img.example.com/api/upload`，请求头 `X-API-Token`，文件字段名 `file`。

## 💾 备份与升级

- **备份**：停写后复制 `/opt/imagehost/api/data/` 与 `/opt/imagehost/edge/data/`（或用 `sqlite3 .backup` 热备数据库）。
- **升级**：替换 `imagehost-api.jar` 与 `public/` 后重启 Java 与 Node；数据库结构变更由启动期幂等迁移自动完成，无需手工改表。
- **历史中文文件名乱码**：`python scripts/fix-mojibake-names.py` 默认 dry-run，确认后加 `--apply`（自动备份数据库），不影响图片直链。

## ❓ 常见问题

| 现象 | 原因 / 解决 |
|---|---|
| 登录后立即失效 | `JWT_SECRET` 用了默认值或两端不一致 |
| 上传 403 / 401 | `INTERNAL_TOKEN` 两端不一致 |
| 图片 404 | `UPLOAD_DIR` 不一致，或反代未转发 `Host` 头 |
| 直链 IP 显示为内网 | 设置 `TRUST_PROXY=true` 并正确转发 `X-Forwarded-For` |
| 注册收不到邮件 | 未配 SMTP，或服务商要求 SSL 465 端口（见上方「SMTP 邮件说明」） |
| 忘记密码无法自助找回 | 未配 SMTP 时找回密码停用：管理员可后台重置密码，或按「SMTP 邮件说明」补配 |
| 1G 内存转码 OOM | 优先调小 JVM 堆与 Node 老生代、限制转码并发，见 [docs/DEPLOY.md](docs/DEPLOY.md) 附录 |

## 📄 License

MIT（如需其他协议请自行修改）。

---

> 本项目为个人自托管实践，部署前请自行评估存储成本、内容合规与备份策略。
