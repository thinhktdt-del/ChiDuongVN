#!/usr/bin/env bash
# Tải phông chữ (glyph) cho nhãn bản đồ offline, chỉ lấy các dải ký tự cần cho tiếng Việt.
set -euo pipefail
cd "$(dirname "$0")/.."
tmp="$(mktemp -d)"
git clone --depth 1 https://github.com/protomaps/basemaps-assets "$tmp"
dst="app/src/main/assets/glyphs/NotoSansRegular"
mkdir -p "$dst"
# 0-255: Latin, 256-511: ă đ ơ ư, 7680-7935: ạ ả ấ ầ ... (Latin mở rộng), 8192-8447: dấu câu
for r in 0-255 256-511 7680-7935 8192-8447; do
  cp "$tmp/fonts/Noto Sans Regular/$r.pbf" "$dst/" || echo "Thiếu dải $r"
done
ls -l "$dst"
