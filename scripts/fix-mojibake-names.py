#!/usr/bin/env python3
"""
修复历史「中文文件名乱码」记录（original_name 被按 Latin-1 误解码的 UTF-8 文本）。

背景：
  早期 edge 上传网关用 multer/busboy，它按 Latin-1 解码 multipart 文件名，
  于是「测试.png」被存成「æµ‹è¯•.png」写入 image.original_name。
  新版 upload.js 已修复新上传的文件名，本脚本用于把库里已有的乱码名还原。

安全性：
  - 只改 image.original_name（展示用名称），不碰 storage_key / 文件 / 其他字段；
  - 直链是 /i/{id}，与文件名无关，改名不影响任何已发出的链接；
  - 仅当名字「全部是 Latin-1 字符」且「按 UTF-8 严格解码成功且与原名不同」才改；
    纯英文/数字名、已是正常中文的名字一律跳过；幂等，可重复执行；
  - 默认 dry-run 只打印不写入；加 --apply 才真正提交，且会先自动备份数据库文件；
  - 使用 sqlite3 自带 backup API 做一致性备份，带 busy_timeout，可在 API 运行中执行。

用法（服务器上）：
  python3 scripts/fix-mojibake-names.py <数据库路径>            # 预览（不改）
  python3 scripts/fix-mojibake-names.py <数据库路径> --apply    # 执行（自动备份）
"""
import os
import sqlite3
import sys
import time


def restore_name(name: str):
    """返回还原后的 UTF-8 名称；不该改/还原失败则返回 None。"""
    if not name:
        return None
    # 含超出 Latin-1 范围的字符 => 已是正常 Unicode，跳过
    if any(ord(ch) > 0xFF for ch in name):
        return None
    try:
        raw = name.encode('latin1')
    except UnicodeEncodeError:
        return None
    try:
        candidate = raw.decode('utf-8')  # 严格模式：非法 UTF-8 序列会抛异常
    except UnicodeDecodeError:
        return None
    if candidate == name:
        return None  # 纯 ASCII 等，无需改
    # 防御：还原结果不应含控制字符
    if any(ord(ch) < 0x20 or ord(ch) == 0x7F for ch in candidate):
        return None
    return candidate


def backup_db(src_path: str) -> str:
    stamp = time.strftime('%Y%m%d-%H%M%S')
    dst = f'{src_path}.bak-{stamp}'
    src = sqlite3.connect(src_path, timeout=10)
    dst_conn = sqlite3.connect(dst)
    try:
        src.backup(dst_conn)
    finally:
        dst_conn.close()
        src.close()
    return dst


def main() -> int:
    args = [a for a in sys.argv[1:] if a != '--apply']
    apply = '--apply' in sys.argv[1:]
    if len(args) != 1:
        print(__doc__)
        return 2

    db_path = args[0]
    if not os.path.isfile(db_path):
        print(f'找不到数据库文件: {db_path}')
        return 2

    ro = sqlite3.connect(db_path, timeout=10)
    try:
        rows = ro.execute('SELECT id, original_name FROM image ORDER BY id').fetchall()
    finally:
        ro.close()

    changes = []
    for row_id, name in rows:
        fixed = restore_name(name)
        if fixed is not None:
            changes.append((row_id, name, fixed))

    total = len(rows)
    print(f'数据库: {db_path}')
    print(f'共 {total} 条图片记录，发现 {len(changes)} 条乱码文件名')
    for row_id, old, new in changes[:50]:
        print(f'  #{row_id}: {old!r}  ->  {new!r}')
    if len(changes) > 50:
        print(f'  ... 其余 {len(changes) - 50} 条省略')

    if not changes:
        print('无需修改。')
        return 0
    if not apply:
        print('\n[dry-run] 未做任何修改。确认无误后加 --apply 执行。')
        return 0

    bak = backup_db(db_path)
    print(f'\n已备份数据库 -> {bak}')

    conn = sqlite3.connect(db_path, timeout=10)
    try:
        conn.execute('PRAGMA busy_timeout = 10000')
        with conn:  # 单事务提交，失败自动回滚
            for row_id, old, new in changes:
                conn.execute(
                    'UPDATE image SET original_name = ? WHERE id = ? AND original_name = ?',
                    (new, row_id, old),
                )
        print(f'已更新 {len(changes)} 条记录。')
    finally:
        conn.close()
    return 0


if __name__ == '__main__':
    sys.exit(main())
