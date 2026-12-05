#!/usr/bin/env python3
"""Polices du thème homeOS : woff2 de la charte → TTF Android.

La charte homeOS (SmartHome/[prod] homeos_theme) pose ses polices dans homeos/fonts/ par son
sync.py, au format woff2 (pages web). Android ne lit pas le woff2 : ce script en fait des TTF
dans app/src/main/res/font/ et note dans homeos-fonts.lock.json de quel woff2 vient chaque TTF.
HomeosThemeTest échoue si la charte a changé une police sans que ce script ait été relancé.

    python3 tools/import_homeos_fonts.py

Dépend de fontTools et brotli (pip install fonttools brotli).
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "homeos/fonts"
RES = ROOT / "app/src/main/res/font"
LOCK = ROOT / "homeos-fonts.lock.json"

# woff2 de la charte → ressource Android (Rajdhani 300 n'est pas utilisée par l'app).
FONTS = {
    "rajdhani-400.woff2": "homeos_rajdhani_400.ttf",
    "rajdhani-600.woff2": "homeos_rajdhani_600.ttf",
    "rajdhani-700.woff2": "homeos_rajdhani_700.ttf",
    "share-tech-mono-400.woff2": "homeos_share_tech_mono_400.ttf",
}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> None:
    entries = {}
    for woff2, ttf in FONTS.items():
        src, dest = SOURCE / woff2, RES / ttf
        font = TTFont(src, recalcTimestamp=False)  # sortie stable : pas de date du jour
        font.flavor = None
        font.save(dest, reorderTables=True)
        entries[dest.relative_to(ROOT).as_posix()] = {
            "from": src.relative_to(ROOT).as_posix(),
            "source_sha256": sha256(src),
            "sha256": sha256(dest),
        }
        print(f"{woff2} → {dest.relative_to(ROOT)} ({dest.stat().st_size} octets)")
    lock = {
        "_doc": "TTF Android du thème homeOS, convertis depuis les woff2 de la charte (homeos/fonts, "
                "posés par sync.py) par tools/import_homeos_fonts.py. Ne pas modifier à la main.",
        "fonts": entries,
    }
    LOCK.write_text(json.dumps(lock, indent=2, ensure_ascii=False) + "\n")


if __name__ == "__main__":
    main()
