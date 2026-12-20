#!/usr/bin/env bash
set -euo pipefail
ZIP_FILE="${1:-PaperCutStudio-Director-GitHub.zip}"
OUT_DIR="${2:-.}"
python3 - "$ZIP_FILE" "$OUT_DIR" <<'EOF'
import sys, zipfile
zip_path, out_dir = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(zip_path, "r") as zf:
    zf.extractall(out_dir)
print(f"Extracted {zip_path} -> {out_dir}")
EOF
