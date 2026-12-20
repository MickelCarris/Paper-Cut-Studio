#!/usr/bin/env python3
import sys
import zipfile
from pathlib import Path

def main():
    zip_path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("PaperCutStudio-Director-GitHub.zip")
    out_dir = Path(sys.argv[2]) if len(sys.argv) > 2 else Path(".")
    with zipfile.ZipFile(zip_path, "r") as zf:
        zf.extractall(out_dir)
    print(f"Extracted {zip_path} -> {out_dir.resolve()}")

if __name__ == "__main__":
    main()
