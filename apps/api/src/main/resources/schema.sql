-- Image host schema (SQLite)

CREATE TABLE IF NOT EXISTS sys_user (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    username      TEXT    NOT NULL UNIQUE,
    email         TEXT    NOT NULL UNIQUE,
    password_hash TEXT    NOT NULL,
    nickname      TEXT,
    role          TEXT    NOT NULL DEFAULT 'USER',
    enabled       INTEGER NOT NULL DEFAULT 1,
    api_enabled   INTEGER NOT NULL DEFAULT 0,
    quota_bytes   INTEGER NOT NULL DEFAULT 1073741824,
    used_bytes    INTEGER NOT NULL DEFAULT 0,
    sso_provider  TEXT,
    sso_subject   TEXT,
    avatar_url    TEXT,
    copy_format   TEXT    NOT NULL DEFAULT 'url',
    created_at    TEXT    NOT NULL,
    updated_at    TEXT    NOT NULL
);


CREATE TABLE IF NOT EXISTS album (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    owner_id    INTEGER NOT NULL,
    name        TEXT    NOT NULL,
    description TEXT,
    cover_key   TEXT,
    created_at  TEXT    NOT NULL,
    UNIQUE (owner_id, name)
);

CREATE TABLE IF NOT EXISTS image (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    owner_id       INTEGER NOT NULL,
    album_id       INTEGER,
    original_name  TEXT    NOT NULL,
    storage_key    TEXT    NOT NULL UNIQUE,
    thumb_key      TEXT,
    mime_type      TEXT    NOT NULL,
    ext            TEXT    NOT NULL,
    size_bytes     INTEGER NOT NULL,
    width          INTEGER,
    height         INTEGER,
    sha256         TEXT    NOT NULL,
    public_visible INTEGER NOT NULL DEFAULT 1,
    views          INTEGER NOT NULL DEFAULT 0,
    deleted        INTEGER NOT NULL DEFAULT 0,
    upload_ip      TEXT,
    upload_ip_chain TEXT,
    upload_ua      TEXT,
    upload_browser TEXT,
    upload_os      TEXT,
    created_at     TEXT    NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_image_owner ON image (owner_id, created_at);
CREATE INDEX IF NOT EXISTS idx_image_album ON image (album_id);
CREATE INDEX IF NOT EXISTS idx_image_sha ON image (owner_id, sha256);
CREATE INDEX IF NOT EXISTS idx_image_deleted ON image (deleted);

CREATE TABLE IF NOT EXISTS api_token (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    owner_id     INTEGER NOT NULL,
    name         TEXT    NOT NULL,
    token_hash   TEXT    NOT NULL UNIQUE,
    token_prefix TEXT    NOT NULL,
    enabled      INTEGER NOT NULL DEFAULT 1,
    last_used_at TEXT,
    expires_at   TEXT,
    created_at   TEXT    NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_token_owner ON api_token (owner_id);

CREATE TABLE IF NOT EXISTS access_log (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    image_id   INTEGER NOT NULL,
    owner_id   INTEGER NOT NULL,
    host       TEXT,
    ip         TEXT,
    referer    TEXT,
    user_agent TEXT,
    created_at TEXT    NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_access_image ON access_log (image_id, created_at);
CREATE INDEX IF NOT EXISTS idx_access_owner ON access_log (owner_id, created_at);

CREATE TABLE IF NOT EXISTS email_code (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    email      TEXT    NOT NULL,
    code_hash  TEXT    NOT NULL,
    purpose    TEXT    NOT NULL DEFAULT 'register',
    ip         TEXT,
    attempts   INTEGER NOT NULL DEFAULT 0,
    used       INTEGER NOT NULL DEFAULT 0,
    expires_at TEXT    NOT NULL,
    created_at TEXT    NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_email_code ON email_code (email, purpose, created_at);

-- Site-level dynamic settings (admin panel editable, overrides env defaults)
CREATE TABLE IF NOT EXISTS settings (
    key        TEXT PRIMARY KEY,
    value      TEXT NOT NULL,
    updated_at TEXT NOT NULL
);
