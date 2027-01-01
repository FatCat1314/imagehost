# 更新日志

格式参照 [Keep a Changelog](https://keepachangelog.com/)，版本遵循 [语义化版本](https://semver.org/)。

## [1.1.0] - 2027-01-01

### 新增
- **站点设置页**（超管后台）：第三方登录 SSO 与 Cloudflare Turnstile 改为后台在线配置，支持任意标准 OIDC 服务商（奶昔、Zitadel、Auth0、Keycloak 等），保存即生效、无需重启
- SSO 支持"测试 Issuer 连通性"一键探测服务商发现文档；回调地址在设置页直接展示
- 新增 `settings` 动态配置表：数据库配置优先于环境变量，未配置项自动回落 env，两种方式可混用；启动期幂等建表，旧库自动升级
- SMTP 邮件配置说明补全：未配置时注册不受影响、找回密码停用、管理员可后台重置密码，含后续补配步骤

### 修复
- 一键部署脚本升级路径：保留部署者手工添加的自定义环境变量（`SSO_*`、`TURNSTILE_*` 等），修复升级时 `ALLOWED_HOSTS` 被清空的问题

## [1.0.0] - 2026-12-31

### 新增
- 首个完整功能版
- 多用户与三级角色（USER / ADMIN / SUPER_ADMIN）
- 邮箱验证码注册、找回密码（SMTP 可选）
- 上传自动压缩（去 EXIF）、WebP 缩略图、同用户秒传去重
- 中文文件名修复（含历史乱码一键修复脚本）
- API Token 上传，兼容 PicGo / Typora / 脚本
- 奶昔 SSO（OIDC + PKCE S256）与 Cloudflare Turnstile（环境变量配置）
- 访问排行与访问记录：180 天保留、自定义时间窗口、弹窗排行 + 跳转分页
- 一键部署脚本 install.sh：一条命令完成依赖安装、构建、systemd 注册、可选 Nginx + HTTPS，所有交互项可直接回车（随机用户名密码 / IP 直连 / 跳过 SMTP），重跑即升级
