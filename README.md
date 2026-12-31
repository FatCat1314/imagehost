# 自建图床 Image Host

Node.js（上传/分发网关） + Spring Boot（用户/配额/元数据） + Vue 3（管理台），SQLite 存储，本地磁盘放图。部署方式：1Panel 运行环境（Node.js + Java），无手写 Docker。

## 🚀 一键部署（全新 Linux 服务器）

> 适合：CentOS / Rocky / Alma / Ubuntu / Debian，root 或 sudo 权限，1G 内存起。

```bash
curl -fsSL https://raw.githubusercontent.com/FatCat1314/imagehost/main/install.sh -o install.sh && sudo bash install.sh
```

脚本会自动完成：安装 JDK 17 / Maven / Node 20 / Nginx → 构建前后端 → 生成 JWT 密钥 → 注册 systemd 服务 →（可选）Nginx 反代 + HTTPS 证书 → 健康检查。

**所有提问都可以直接回车**：

| 提问 | 直接回车的行为 | 也可自定义输入 |
|---|---|---|
| 对外域名 | 用 `http://服务器IP:3000` 直连 | 填已解析的域名（自动配 Nginx，可选 HTTPS） |
| 站点名称 | `图床` | 任意名称 |
| 管理员用户名 | 随机生成（如 `ih_mx4z`） | 自定义 |
| 管理员密码 | 随机生成 14 位强密码 | 自定义 |
| SMTP 服务器 | 跳过（邮件功能停用） | 填 `smtp.qq.com` 等后按提示逐项填写（端口/账号/授权码），465 与 587 端口自动匹配 SSL/STARTTLS |

- 管理员账号密码部署完会打印并保存到 `/opt/imagehost/credentials.txt`（600 权限），登录后请改密并可删除该文件。
- 密钥（JWT_SECRET / INTERNAL_TOKEN）自动随机生成，写在 `/opt/imagehost/api/env` 与 `/opt/imagehost/edge/env`（600 权限）。
- **重复执行同一命令 = 升级**：自动复用已有配置，重新构建并重启，数据不受影响。
- 全自动（免交互）模式：`sudo DOMAIN=img.example.com ADMIN_USERNAME=admin ADMIN_PASSWORD=xxx NONINTERACTIVE=1 bash install.sh`
- 部署后防火墙/安全组放行 `80、443`（走域名）或 `3000`（IP 直连）。

> 1Panel 用户可跳过脚本，按下方「部署步骤（1Panel）」手工部署；详细说明见 `docs/DEPLOY.md`。

## 架构

```
浏览器 / PicGo
     │
     ▼
Node Edge (:3000)                     Spring Boot API (:8080, 内网)
 ├ POST /api/upload   上传/压缩/秒传  ←→  /api/internal/**  (X-Internal-Token)
 ├ GET  /i/:id /t/:id 图片分发          ├ /api/auth/**       注册登录 JWT
 ├ DELETE /api/images/** 删图+删文件    ├ /api/images/**     图库/批量操作
 ├ /api/** 其余请求 ──反向代理──→        ├ /api/albums/**     相册
 └ Vue SPA 静态托管                     ├ /api/tokens/**     API Token
                                        └ /api/admin/**      用户/统计/审计
SQLite + 磁盘图片都在各自项目目录 data/ 内，备份=复制目录
```

## 功能

- 多用户注册，数据完全隔离；管理员可查看/管理所有用户与图片
- 上传自动压缩（去 EXIF）、生成 WebP 缩略图；GIF 保留动图
- 同用户相同内容秒传去重，不重复占用配额
- 图片可设为私有（仅本人可见）或公开直链
- API Token 上传（需管理员开通），可接 PicGo / Typora / 脚本
- 配额限制、访问统计；防盗链默认关闭，任何站点可直接外链

## 服务器目录规划（1Panel）

```
/opt/imagehost/
├── api/                 Java 运行环境项目目录
│   ├── imagehost-api.jar
│   └── data/imagehost.db      ← SQLite
├── edge/                Node 运行环境项目目录
│   ├── package.json / src/
│   ├── public/                ← Vue 构建产物
│   └── data/uploads/          ← 图片文件
```

## 部署步骤（1Panel）

1. **上传**：文件管理在 `/opt` 新建 `imagehost` 目录，用「上传/下载 → 远程下载」拉取部署包并解压。
2. **Java 运行环境**：网站 → 运行环境 → Java → 创建，选择 `/opt/imagehost/api/imagehost-api.jar`，JDK 17，配置环境变量（见下）。
3. **Node 运行环境**：网站 → 运行环境 → Node.js → 创建，项目目录 `/opt/imagehost/edge`，启动命令 `start`，勾选安装 node_modules，外部映射端口 3000，配置环境变量（见下）。
4. **反向代理**：网站 → 创建网站 → 反向代理，域名 `img.maau.qzz.io` → `http://127.0.0.1:3000`，申请 Let's Encrypt 证书；`img.fatcattech.cn` 同理。

### 环境变量（两个运行环境都要配，值保持一致）

```
PUBLIC_BASE_URL=https://img.maau.qzz.io
JWT_SECRET=<openssl rand -hex 32 生成>
INTERNAL_TOKEN=<openssl rand -hex 24 生成>
SITE_NAME=图床
ADMIN_INIT_PASSWORD=<首次登录密码，登录后请修改>
```

Java 额外：`DB_PATH=/opt/imagehost/api/data/imagehost.db`、`JAVA_OPTS=-Xms128m -Xmx384m`
Node 额外：`API_BASE=http://<api容器名或宿主网关>:8080`、`UPLOAD_DIR=/opt/imagehost/edge/data/uploads`、`WEB_DIST=/opt/imagehost/edge/public`、`TRUST_PROXY=true`、`REFERER_WHITELIST=`（留空=不防盗链）

## API 上传示例

```bash
curl -X POST https://img.maau.qzz.io/api/upload \
  -H "X-API-Token: ih_xxxxxxxx" \
  -F "file=@./photo.png"
# {"id":1,"url":"https://.../i/1","markdown":"...","html":"...","bbcode":"..."}
```

## 本地开发

```bash
cd apps/api  && mvn spring-boot:run           # :8080
cd apps/edge && npm i && npm run dev          # :3000
cd apps/web  && npm i && npm run dev          # :5173
```
