#!/usr/bin/env bash
# ============================================================================
# ImageHost 一键部署脚本
#
# 用法（在全新 Linux 服务器上，root 或 sudo）：
#   bash install.sh
#   或远程一条命令：
#   curl -fsSL https://raw.githubusercontent.com/FatCat1314/imagehost/main/install.sh -o install.sh && bash install.sh
#
# 交互说明：
#   - 所有提示均可直接回车使用默认/随机值
#   - 管理员用户名/密码：回车 = 随机生成，或自行输入
#   - SMTP 邮件：直接回车 = 跳过（邮件功能停用），也可逐项填写
#
# 支持非交互模式（环境变量全部给定时不提问）：
#   sudo DOMAIN=img.example.com ADMIN_USERNAME=admin ADMIN_PASSWORD=xxx \
#        NONINTERACTIVE=1 bash install.sh
#
# 重复执行 = 升级：复用已有配置，重新构建并重启服务。
# ============================================================================
set -euo pipefail

REPO_RAW="https://raw.githubusercontent.com/FatCat1314/imagehost/main"
INSTALL_ROOT="/opt/imagehost"

# ---------------------------------------------------------------------------
# 0. 若通过管道执行（curl xxx | bash），stdin 是管道，read 交互会读到脚本流。
#    把自己下载为临时文件后重新执行，并将 stdin 接回终端 /dev/tty。
#    重执行后 stdin 为终端，不会再进入本分支（无死循环）。
# ---------------------------------------------------------------------------
if [ ! -t 0 ] && [ "${NONINTERACTIVE:-0}" != "1" ]; then
  TMP_SH="$(mktemp /tmp/imagehost-install.XXXXXX.sh)"
  if [ -f "${BASH_SOURCE[0]}" ]; then cp "${BASH_SOURCE[0]}" "$TMP_SH"; else curl -fsSL "$REPO_RAW/install.sh" -o "$TMP_SH"; fi
  if [ -e /dev/tty ]; then
    exec bash "$TMP_SH" < /dev/tty
  fi
  # 完全没有终端的环境（cron 等）：自动转为非交互模式，全部使用默认值
  export NONINTERACTIVE=1
  warn "未检测到终端，自动进入非交互模式（可用环境变量自定义，见脚本头部说明）"
fi

log()  { printf '\033[1;32m[安装]\033[0m %s\n' "$*"; }
warn() { printf '\033[1;33m[提示]\033[0m %s\n' "$*"; }
err()  { printf '\033[1;31m[错误]\033[0m %s\n' "$*"; exit 1; }

# ---------------------------------------------------------------------------
# 1. 前置检查
# ---------------------------------------------------------------------------
[ "$(id -u)" -eq 0 ] || err "请用 root 运行：sudo bash install.sh"

# 源码不在当前目录时（远程一条命令场景），从 GitHub 拉取
if [ ! -f "apps/api/pom.xml" ]; then
  log "当前目录没有源码，从 GitHub 拉取..."
  SRC_TGZ="$(mktemp /tmp/imagehost-src.XXXXXX.tar.gz)"
  curl -fsSL "https://github.com/FatCat1314/imagehost/archive/refs/heads/main.tar.gz" -o "$SRC_TGZ"
  SRC_DIR="$(mktemp -d /tmp/imagehost-src.XXXXXX)"
  tar -xzf "$SRC_TGZ" -C "$SRC_DIR" --strip-components=1
  cd "$SRC_DIR"
  log "源码已就绪：$SRC_DIR"
fi

# 检测包管理器
if command -v apt-get >/dev/null 2>&1; then PKG="apt"
elif command -v dnf >/dev/null 2>&1; then PKG="dnf"
elif command -v yum >/dev/null 2>&1; then PKG="yum"
else err "不支持的系统：未找到 apt-get/dnf/yum"; fi

# ---------------------------------------------------------------------------
# 2. 升级模式检测：已有部署则复用旧配置
# ---------------------------------------------------------------------------
UPGRADE=0
if [ -f "$INSTALL_ROOT/api/env" ] && [ -f "$INSTALL_ROOT/edge/env" ]; then
  UPGRADE=1
  warn "检测到已有部署（$INSTALL_ROOT），本次将复用配置、重新构建并重启（升级模式）。"
  # 升级模式继承旧配置（DOMAIN 置空：升级时不动 Nginx/证书，PUBLIC_BASE_URL 沿用 env）
  source "$INSTALL_ROOT/api/env" 2>/dev/null || true
  source "$INSTALL_ROOT/edge/env" 2>/dev/null || true
  unset DOMAIN
fi

ask() { # ask 变量名 提示语 默认值  -> 结果存 REPLY_ASK
  local __var="$1" __prompt="$2" __default="${3:-}"
  if [ "${NONINTERACTIVE:-0}" = "1" ]; then return; fi
  if [ -n "$__default" ]; then
    read -r -p "$__prompt [回车=$__default]: " REPLY_ASK
    REPLY_ASK="${REPLY_ASK:-$__default}"
  else
    read -r -p "$__prompt [回车=跳过/随机]: " REPLY_ASK
  fi
  export "$__var=$REPLY_ASK"
}

ask_secret() { # ask_secret 变量名 提示语（隐藏输入；回车=随机生成）
  local __var="$1" __prompt="$2"
  if [ "${NONINTERACTIVE:-0}" = "1" ]; then return; fi
  read -r -s -p "$__prompt [直接回车=随机生成]: " REPLY_ASK; echo
  export "$__var=$REPLY_ASK"
}

gen_random() { # 随机字符串，openssl 优先，/dev/urandom 兜底
  if command -v openssl >/dev/null 2>&1; then openssl rand -base64 18 | tr -dc 'A-Za-z0-9' | cut -c1-"$1"
  else tr -dc 'A-Za-z0-9' </dev/urandom | head -c "$1"; fi
}

# 升级时保留部署者手工添加的自定义环境变量（SSO_*、TURNSTILE_*、THUMB_WIDTH 等）
preserve_custom_env() { # $1=旧env文件  $2=新env文件  $3=受管key列表（空格分隔）
  local old="$1" new="$2" managed="$3" key line
  [ -f "$old" ] || return 0
  while IFS= read -r line; do
    case "$line" in ''|\#*) continue ;; esac
    key="${line%%=*}"
    case "$key" in *[!A-Za-z0-9_]*|'') continue ;; esac
    if ! printf '%s\n' "$managed" | tr ' ' '\n' | grep -qx "$key" && ! grep -q "^${key}=" "$new"; then
      printf '%s\n' "$line" >> "$new"
    fi
  done < "$old"
}

# ---------------------------------------------------------------------------
# 3. 交互式配置（全部可回车）
# ---------------------------------------------------------------------------
echo ""
echo "=============================================="
echo "  ImageHost 一键部署  $( [ "$UPGRADE" = "1" ] && echo '(升级模式)' )"
echo "  以下问题直接回车即可使用默认/随机值"
echo "=============================================="
echo ""

# 域名：留空则用 http://本机IP:3000 直连 Edge
if [ "$UPGRADE" != "1" ]; then
  SERVER_IP="$(curl -fss --max-time 5 https://api.ipify.org 2>/dev/null || hostname -I | awk '{print $1}')"
  ask DOMAIN "对外访问域名（如 img.example.com，需已解析到本机）" ""
  if [ -z "$DOMAIN" ]; then
    PUBLIC_BASE_URL="http://${SERVER_IP}:3000"
    warn "未填域名，将使用 ${PUBLIC_BASE_URL} 直连（后续可在 /opt/imagehost/*/env 修改后重启）"
  else
    PUBLIC_BASE_URL="https://${DOMAIN}"
  fi
  ask SITE_NAME "站点名称" "图床"
  ask ADMIN_USERNAME "管理员用户名" ""
  [ -z "$ADMIN_USERNAME" ] && ADMIN_USERNAME="ih_$(gen_random 4 | tr 'A-Z' 'a-z')"
  ask_secret ADMIN_PASSWORD "管理员密码"
  [ -z "$ADMIN_PASSWORD" ] && ADMIN_PASSWORD="$(gen_random 14)"
fi

# --- SMTP 邮件配置（可选，直接回车跳过） ---
if [ "$UPGRADE" != "1" ]; then
  echo ""
  echo "---- SMTP 邮件（用于注册邮箱验证码，可不配）----"
  ask SMTP_HOST "SMTP 服务器（如 smtp.qq.com / smtp.163.com）" ""
  if [ -n "$SMTP_HOST" ]; then
    ask SMTP_PORT "SMTP 端口" "465"
    ask SMTP_USER "SMTP 账号（通常是邮箱地址）" ""
    ask_secret SMTP_PASS "SMTP 密码/授权码（邮箱设置里生成的授权码）"
    if [ -z "${MAIL_FROM:-}" ]; then MAIL_FROM="$SMTP_USER"; fi
    ask MAIL_FROM "发件人地址（默认同 SMTP 账号）" "$SMTP_USER"
    if [ "$SMTP_PORT" = "465" ]; then SMTP_SSL_DEFAULT="true"; SMTP_STARTTLS_DEFAULT="false"
    else SMTP_SSL_DEFAULT="false"; SMTP_STARTTLS_DEFAULT="true"; fi
    ask SMTP_SSL "SMTP_SSL（465 端口=true，587 端口=false）" "$SMTP_SSL_DEFAULT"
    ask SMTP_STARTTLS "SMTP_STARTTLS" "$SMTP_STARTTLS_DEFAULT"
    ask EMAIL_CODE_REQUIRED "注册是否必须邮箱验证码（true/false）" "true"
    ask ALLOWED_EMAIL_DOMAINS "允许注册的邮箱域（逗号分隔）" "qq.com,163.com,126.com,gmail.com"
    warn "已启用邮件功能：配好域名后建议把 EMAIL_CODE_REQUIRED 保持 true"
  else
    warn "跳过 SMTP：注册将不需要邮箱验证码（邮件功能停用）"
    SMTP_HOST=""; EMAIL_CODE_REQUIRED="false"
  fi
fi

# ---------------------------------------------------------------------------
# 4. 安装系统依赖（JDK17 / Maven / Node 20 / Nginx / openssl / curl）
# ---------------------------------------------------------------------------
log "安装系统依赖（首次约几分钟）..."
case "$PKG" in
  apt)
    export DEBIAN_FRONTEND=noninteractive
    apt-get update -y
    apt-get install -y curl openssl nginx ca-certificates
    if ! command -v java >/dev/null 2>&1 || ! java -version 2>&1 | grep -q '17\|21'; then
      apt-get install -y openjdk-17-jdk-headless
    fi
    command -v mvn >/dev/null 2>&1 || apt-get install -y maven
    if ! command -v node >/dev/null 2>&1 || [ "$(node -v | sed 's/^v//' | cut -d. -f1)" -lt 20 ]; then
      curl -fsSL https://deb.nodesource.com/setup_20.x | bash -
      apt-get install -y nodejs
    fi
    ;;
  dnf|yum)
    $PKG install -y curl openssl nginx java-17-openjdk java-17-openjdk-devel maven nodejs
    ;;
esac
log "依赖就绪：$(java -version 2>&1 | head -1 | cut -d'"' -f2) / node $(node -v) / maven $(mvn -v | head -1 | awk '{print $3}')"

# ---------------------------------------------------------------------------
# 5. 构建
# ---------------------------------------------------------------------------
log "构建后端（Maven，跳过测试）..."
( cd apps/api && mvn -q -DskipTests package )
JAR_FILE="$(ls apps/api/target/imagehost-api-*.jar 2>/dev/null | head -1 || ls apps/api/target/*.jar | head -1)"

log "构建前端（Vite）..."
( cd apps/web && npm ci --silent 2>/dev/null || npm install --silent; npm run build )

log "安装 Edge 依赖..."
( cd apps/edge && npm ci --silent 2>/dev/null || npm install --silent )

# ---------------------------------------------------------------------------
# 6. 生成密钥与部署文件
# ---------------------------------------------------------------------------
log "写入 $INSTALL_ROOT ..."
mkdir -p "$INSTALL_ROOT/api/data" "$INSTALL_ROOT/edge/data/uploads" "$INSTALL_ROOT/edge/public"

JWT_SECRET="${JWT_SECRET:-$( [ "$UPGRADE" = "1" ] && grep -oP '(?<=^JWT_SECRET=).*' "$INSTALL_ROOT/api/env" 2>/dev/null || true )}"
JWT_SECRET="${JWT_SECRET:-$(openssl rand -hex 32 2>/dev/null || gen_random 64)}"
INTERNAL_TOKEN="${INTERNAL_TOKEN:-$( [ "$UPGRADE" = "1" ] && grep -oP '(?<=^INTERNAL_TOKEN=).*' "$INSTALL_ROOT/api/env" 2>/dev/null || true )}"
INTERNAL_TOKEN="${INTERNAL_TOKEN:-$(openssl rand -hex 24 2>/dev/null || gen_random 48)}"

cp -r apps/edge/* "$INSTALL_ROOT/edge/" 2>/dev/null || true
rm -rf "$INSTALL_ROOT/edge/node_modules"
cp -r apps/edge/src "$INSTALL_ROOT/edge/"
cp apps/edge/package.json apps/edge/package-lock.json "$INSTALL_ROOT/edge/" 2>/dev/null || cp apps/edge/package.json "$INSTALL_ROOT/edge/"
rm -rf "$INSTALL_ROOT/edge/public" && cp -r apps/web/dist "$INSTALL_ROOT/edge/public"
cp "$JAR_FILE" "$INSTALL_ROOT/api/imagehost-api.jar"

# API 环境文件（升级时先备份旧文件，写完再把自定义变量并回来）
cp -f "$INSTALL_ROOT/api/env" "$INSTALL_ROOT/api/env.bak-upgrade" 2>/dev/null || true
cat > "$INSTALL_ROOT/api/env" <<EOF
DB_PATH=$INSTALL_ROOT/api/data/imagehost.db
SERVER_PORT=8080
PUBLIC_BASE_URL=$PUBLIC_BASE_URL
ALLOWED_HOSTS=${ALLOWED_HOSTS:-${DOMAIN:-}}
SITE_NAME=${SITE_NAME:-图床}
JWT_SECRET=$JWT_SECRET
INTERNAL_TOKEN=$INTERNAL_TOKEN
ADMIN_USERNAME=${ADMIN_USERNAME:-}
ADMIN_INIT_PASSWORD=${ADMIN_PASSWORD:-}
SMTP_HOST=${SMTP_HOST:-}
SMTP_PORT=${SMTP_PORT:-465}
SMTP_USER=${SMTP_USER:-}
SMTP_PASS=${SMTP_PASS:-}
SMTP_SSL=${SMTP_SSL:-true}
SMTP_STARTTLS=${SMTP_STARTTLS:-false}
MAIL_FROM=${MAIL_FROM:-}
MAIL_FROM_NAME=${SITE_NAME:-图床}
EMAIL_CODE_REQUIRED=${EMAIL_CODE_REQUIRED:-false}
ALLOWED_EMAIL_DOMAINS=${ALLOWED_EMAIL_DOMAINS:-qq.com,163.com,126.com}
EOF
preserve_custom_env "$INSTALL_ROOT/api/env.bak-upgrade" "$INSTALL_ROOT/api/env" \
  "DB_PATH SERVER_PORT PUBLIC_BASE_URL ALLOWED_HOSTS SITE_NAME JWT_SECRET INTERNAL_TOKEN ADMIN_USERNAME ADMIN_INIT_PASSWORD SMTP_HOST SMTP_PORT SMTP_USER SMTP_PASS SMTP_SSL SMTP_STARTTLS MAIL_FROM MAIL_FROM_NAME EMAIL_CODE_REQUIRED ALLOWED_EMAIL_DOMAINS"

# Edge 环境文件（同样保留自定义变量）
cp -f "$INSTALL_ROOT/edge/env" "$INSTALL_ROOT/edge/env.bak-upgrade" 2>/dev/null || true
cat > "$INSTALL_ROOT/edge/env" <<EOF
PORT=3000
API_BASE=http://127.0.0.1:8080
PUBLIC_BASE_URL=$PUBLIC_BASE_URL
JWT_SECRET=$JWT_SECRET
INTERNAL_TOKEN=$INTERNAL_TOKEN
UPLOAD_DIR=$INSTALL_ROOT/edge/data/uploads
WEB_DIST=$INSTALL_ROOT/edge/public
MAX_FILE_MB=20
TRUST_PROXY=true
EOF
preserve_custom_env "$INSTALL_ROOT/edge/env.bak-upgrade" "$INSTALL_ROOT/edge/env" \
  "PORT API_BASE PUBLIC_BASE_URL JWT_SECRET INTERNAL_TOKEN UPLOAD_DIR WEB_DIST MAX_FILE_MB TRUST_PROXY"
rm -f "$INSTALL_ROOT/api/env.bak-upgrade" "$INSTALL_ROOT/edge/env.bak-upgrade"
chmod 600 "$INSTALL_ROOT/api/env" "$INSTALL_ROOT/edge/env"

# ---------------------------------------------------------------------------
# 7. systemd 服务
# ---------------------------------------------------------------------------
log "注册 systemd 服务..."
cat > /etc/systemd/system/imagehost-api.service <<EOF
[Unit]
Description=ImageHost API
After=network.target
[Service]
WorkingDirectory=$INSTALL_ROOT/api
EnvironmentFile=$INSTALL_ROOT/api/env
Environment=JAVA_OPTS=-Xms192m -Xmx512m -XX:MaxMetaspaceSize=192m
ExecStart=/usr/bin/java \$JAVA_OPTS -jar imagehost-api.jar
Restart=on-failure
[Install]
WantedBy=multi-user.target
EOF

cat > /etc/systemd/system/imagehost-edge.service <<EOF
[Unit]
Description=ImageHost Edge
After=network.target imagehost-api.service
[Service]
WorkingDirectory=$INSTALL_ROOT/edge
EnvironmentFile=$INSTALL_ROOT/edge/env
ExecStart=$(command -v node) --max-old-space-size=256 src/server.js
Restart=on-failure
[Install]
WantedBy=multi-user.target
EOF
systemctl daemon-reload
systemctl enable --now imagehost-api imagehost-edge >/dev/null 2>&1

# ---------------------------------------------------------------------------
# 8. Nginx 反代 + HTTPS（填了域名才配置）
# ---------------------------------------------------------------------------
if [ -n "${DOMAIN:-}" ]; then
  log "配置 Nginx 反代：$DOMAIN -> 127.0.0.1:3000"
  cat > /etc/nginx/conf.d/imagehost.conf <<EOF
server {
  listen 80;
  server_name $DOMAIN;
  client_max_body_size 30m;
  location / {
    proxy_pass http://127.0.0.1:3000;
    proxy_set_header Host \$host;
    proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto \$scheme;
    proxy_http_version 1.1;
    proxy_set_header Connection "";
  }
}
EOF
  nginx -t && systemctl reload nginx
  # HTTPS 证书（可选）
  if [ "${NONINTERACTIVE:-0}" != "1" ]; then
    read -r -p "是否申请 Let's Encrypt HTTPS 证书？[回车=是/N=否]: " WANT_CERT
  else WANT_CERT="n"; fi
  if [ "${WANT_CERT:-y}" != "N" ] && [ "${WANT_CERT:-y}" != "n" ]; then
    if ! command -v certbot >/dev/null 2>&1; then
      case "$PKG" in
        apt) apt-get install -y certbot python3-certbot-nginx ;;
        dnf|yum) $PKG install -y certbot python3-certbot-nginx ;;
      esac
    fi
    certbot --nginx -d "$DOMAIN" --non-interactive --agree-tos --register-unsafely-without-email \
      && sed -i 's|PUBLIC_BASE_URL=.*|PUBLIC_BASE_URL=https://'"$DOMAIN"'|' "$INSTALL_ROOT/api/env" "$INSTALL_ROOT/edge/env" \
      && systemctl restart imagehost-api imagehost-edge
  fi
else
  warn "未配置 Nginx（无域名）。防火墙/安全组请放行 3000 端口。"
fi

# ---------------------------------------------------------------------------
# 9. 健康检查
# ---------------------------------------------------------------------------
log "等待服务启动..."
HEALTH_OK=0
for i in $(seq 1 60); do
  if curl -fsso /dev/null "http://127.0.0.1:3000/healthz" 2>/dev/null && \
     curl -fsso /dev/null "http://127.0.0.1:8080/api/public/config" 2>/dev/null; then HEALTH_OK=1; break; fi
  sleep 2
done
if [ "$HEALTH_OK" = "1" ]; then log "服务启动成功 ✓"
else warn "健康检查未通过，请排查：journalctl -u imagehost-api -u imagehost-edge -e"; fi

# ---------------------------------------------------------------------------
# 10. 保存凭据并输出摘要
# ---------------------------------------------------------------------------
if [ "$UPGRADE" != "1" ]; then
  cat > "$INSTALL_ROOT/credentials.txt" <<EOF
# ImageHost 初始管理员（请登录后尽快修改密码，并可删除本文件）
地址: $PUBLIC_BASE_URL
用户名: $ADMIN_USERNAME
密码: $ADMIN_PASSWORD
EOF
  chmod 600 "$INSTALL_ROOT/credentials.txt"
fi

echo ""
echo "=================================================="
echo "  ✓ 部署完成  $( [ "$UPGRADE" = "1" ] && echo '(已升级)' )"
echo "=================================================="
echo "  访问地址: $PUBLIC_BASE_URL"
if [ "$UPGRADE" != "1" ]; then
  echo "  管理员  : $ADMIN_USERNAME"
  echo "  密码    : $ADMIN_PASSWORD"
  echo "  （已保存到 $INSTALL_ROOT/credentials.txt，登录后请改密）"
fi
echo "  SMTP    : ${SMTP_HOST:+已配置 ${SMTP_HOST}:${SMTP_PORT:-465}}${SMTP_HOST:-未配置（邮件功能停用）}"
echo ""
echo "  常用命令:"
echo "    systemctl restart imagehost-api imagehost-edge   # 重启"
echo "    journalctl -u imagehost-edge -f                  # 看日志"
echo "    vim $INSTALL_ROOT/api/env                        # 改配置后需重启"
echo "=================================================="
