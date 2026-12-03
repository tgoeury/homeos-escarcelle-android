#!/usr/bin/env python3
"""Importe les icônes Phosphor (MIT, https://phosphoricons.com) en vector drawables.

    python3 tools/import_icons.py

Génère app/src/main/res/drawable/ph_<nom>.xml et la table Kotlin PhosphorIcons.kt
(nom « ph-<nom> » tel qu'échangé avec le serveur → ressource). Pour ajouter une icône :
l'ajouter à ICONS puis relancer le script.
"""

import re
import sys
import urllib.request
from pathlib import Path

VERSION = "2.1.1"
BASE = f"https://cdn.jsdelivr.net/npm/@phosphor-icons/core@{VERSION}/assets"
ROOT = Path(__file__).resolve().parent.parent
DRAWABLES = ROOT / "app/src/main/res/drawable"
KOTLIN = ROOT / "app/src/main/java/io/github/tgoeury/escarcelle/ui/theme/PhosphorIcons.kt"

ICONS = """
house list-bullets chart-pie-slice chart-line-up plus minus x check check-circle caret-right
caret-down caret-left arrow-left magnifying-glass gear wallet basket shopping-cart fork-knife car
gas-pump train first-aid-kit paw-print stethoscope bone ticket bag repeat wrench gift dots-three
briefcase coins lightning drop flame wifi-high device-mobile music-notes television lifebuoy
airplane-tilt armchair piggy-bank arrow-down-left arrow-up-right arrows-left-right trend-up
trend-down camera receipt file-pdf file-arrow-up qr-code cloud-check cloud-slash arrow-clockwise
download-simple trash pencil-simple calendar-blank bank user users paperclip warning bell target
scan image archive star heart book graduation-cap baby tree globe t-shirt sparkle square
check-square backspace dots-six-vertical cloud-arrow-up
""".split()
FILLED = "house list-bullets chart-pie-slice chart-line-up check-square check-circle".split()

TEMPLATE = """<?xml version="1.0" encoding="utf-8"?>
<!-- Phosphor Icons {version} ({weight}) — MIT — généré par tools/import_icons.py -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="256"
    android:viewportHeight="256">
{paths}
</vector>
"""


def fetch(weight: str, name: str) -> str:
    suffix = "" if weight == "regular" else f"-{weight}"
    with urllib.request.urlopen(f"{BASE}/{weight}/{name}{suffix}.svg", timeout=20) as r:
        return r.read().decode()


def convert(svg: str, weight: str) -> str:
    paths = re.findall(r'<path d="([^"]+)"', svg)
    if not paths or "<circle" in svg or "<rect" in svg:
        raise ValueError("forme SVG non gérée")
    body = "\n".join(
        f'    <path android:fillColor="#FF000000" android:pathData="{d}" />' for d in paths
    )
    return TEMPLATE.format(version=VERSION, weight=weight, paths=body)


def main() -> int:
    DRAWABLES.mkdir(parents=True, exist_ok=True)
    entries = []
    for weight, names in (("regular", ICONS), ("fill", FILLED)):
        for name in names:
            res = "ph_" + name.replace("-", "_") + ("" if weight == "regular" else "_fill")
            (DRAWABLES / f"{res}.xml").write_text(convert(fetch(weight, name), weight))
            key = f"ph-{name}" + ("" if weight == "regular" else "-fill")
            entries.append(f'        "{key}" to R.drawable.{res},')
    KOTLIN.parent.mkdir(parents=True, exist_ok=True)
    KOTLIN.write_text(
        "// Généré par tools/import_icons.py — ne pas modifier à la main.\n"
        "package io.github.tgoeury.escarcelle.ui.theme\n\n"
        "import io.github.tgoeury.escarcelle.R\n\n"
        "/** Icônes Phosphor par nom (« ph-house »), tel que le serveur les échange. */\n"
        "object PhosphorIcons {\n"
        "    val byName: Map<String, Int> = mapOf(\n" + "\n".join(entries) + "\n    )\n\n"
        "    fun resolve(name: String?): Int = byName[name] ?: R.drawable.ph_dots_three\n"
        "}\n"
    )
    print(f"{len(entries)} icônes importées")
    return 0


if __name__ == "__main__":
    sys.exit(main())
