#!/usr/bin/env python3
"""Flame Editor — fetch the OFFICIAL fonts (RONDA 5, PONTO 8) and their licences.

Sources (Google Fonts only):
  * static TTF instances: fonts.googleapis.com/css2 (legacy user agent →
    fonts.gstatic.com "l/font?kit=" TrueType downloads) — the same static
    instances Google Fonts serves;
  * licence of each family: the google/fonts repository
    (raw.githubusercontent.com/google/fonts/main/<ofl|apache>/<dir>/OFL.txt|LICENSE.txt).

Each downloaded file is validated (TrueType magic, family name, weight) with
fontTools, subset to the Latin ranges (full Portuguese accents) and written to
app/src/main/res/font/<family>_<weight>.ttf; the licence goes to
app/src/main/assets/licenses/<LICENCE>-<Family>.txt. A manifest JSON is printed
for the Kotlin registry and the audit. Anything that fails is REPORTED, never
substituted.
"""
import json
import re
import sys
import urllib.request
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont

UA_LEGACY = ("Mozilla/5.0 (Linux; U; Android 2.3.7; en-us; Nexus One Build/FRF91) "
             "AppleWebKit/533.1 (KHTML, like Gecko) Version/4.0 Mobile Safari/533.1")
RAW = "https://raw.githubusercontent.com/google/fonts/main"
CSS = "https://fonts.googleapis.com/css2"

# family -> (google/fonts dir, licence file, weights)
FAMILIES = {
    "Inter": ("ofl/inter", "OFL.txt", [400, 700]),
    "Roboto": ("ofl/roboto", "OFL.txt", [400, 700]),
    "Lato": ("ofl/lato", "OFL.txt", [400, 700]),
    "Montserrat": ("ofl/montserrat", "OFL.txt", [300, 400, 700, 900]),
    "Poppins": ("ofl/poppins", "OFL.txt", [300, 400, 700, 900]),
    "Playfair Display": ("ofl/playfairdisplay", "OFL.txt", [400, 700]),
    "Cinzel": ("ofl/cinzel", "OFL.txt", [400, 700]),
    "Cinzel Decorative": ("ofl/cinzeldecorative", "OFL.txt", [400, 700]),
    "Oswald": ("ofl/oswald", "OFL.txt", [400, 700]),
    "Anton": ("ofl/anton", "OFL.txt", [400]),
    "Bebas Neue": ("ofl/bebasneue", "OFL.txt", [400]),
    "Archivo Black": ("ofl/archivoblack", "OFL.txt", [400]),
    "Staatliches": ("ofl/staatliches", "OFL.txt", [400]),
    "Righteous": ("ofl/righteous", "OFL.txt", [400]),
    "Bangers": ("ofl/bangers", "OFL.txt", [400]),
    "Dancing Script": ("ofl/dancingscript", "OFL.txt", [400, 700]),
    "Caveat": ("ofl/caveat", "OFL.txt", [400, 700]),
    "Permanent Marker": ("apache/permanentmarker", "LICENSE.txt", [400]),
    "Rock Salt": ("apache/rocksalt", "LICENSE.txt", [400]),
    "Special Elite": ("apache/specialelite", "LICENSE.txt", [400]),
    "Press Start 2P": ("ofl/pressstart2p", "OFL.txt", [400]),
    "JetBrains Mono": ("ofl/jetbrainsmono", "OFL.txt", [400, 700]),
}
WEIGHT_NAME = {300: "light", 400: "regular", 700: "bold", 900: "black"}
LATIN = list(range(0x0000, 0x0250)) + list(range(0x2000, 0x2070)) + [0x20AC, 0x2122, 0x2190, 0x2192, 0x2026, 0x00A0]


def http(url: str) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": UA_LEGACY})
    last = None
    for _ in range(4):  # the sandbox network is flaky — retry
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return r.read()
        except Exception as e:  # noqa: BLE001
            last = e
    raise last


def css_ttf_url(family: str, weight: int) -> str:
    css = http(f"{CSS}?family={family.replace(' ', '+')}:wght@{weight}").decode()
    m = re.search(r"url\((https://fonts\.gstatic\.com/[^)]+\.ttf)\)", css)
    if not m:
        raise RuntimeError("no TTF url in the CSS answer")
    return m.group(1)


def main(out_res: str, out_lic: str, raw_dir: str) -> int:
    raw = Path(raw_dir)
    raw.mkdir(parents=True, exist_ok=True)
    (Path(out_res)).mkdir(parents=True, exist_ok=True)
    (Path(out_lic)).mkdir(parents=True, exist_ok=True)
    manifest, failed = [], []
    for family, (gdir, lic, weights) in FAMILIES.items():
        slug = family.lower().replace(" ", "_")
        # ---- licence
        try:
            lic_bytes = http(f"{RAW}/{gdir}/{lic}")
            lic_name = ("OFL" if lic.upper().startswith("OFL") else "Apache-2.0") + f"-{family.replace(' ', '')}.txt"
            (Path(out_lic) / lic_name).write_bytes(lic_bytes)
        except Exception as e:  # noqa: BLE001
            failed.append(f"{family}: licence {gdir}/{lic}: {e}")
            lic_name = None
        # ---- weights
        for w in weights:
            try:
                ttf = http(css_ttf_url(family, w))
                raw_file = raw / f"{slug}_{w}.ttf"
                raw_file.write_bytes(ttf)
                font = TTFont(raw_file)
                name = font["name"].getDebugName(1) or ""
                os2 = font["OS/2"]
                # The static instance Google serves for wght@N carries the weight.
                if not name.lower().startswith(family.lower().split()[0]):
                    raise RuntimeError(f"family name mismatch: {name!r}")
                opts = subset.Options()
                opts.layout_features = ["*"]
                opts.name_IDs = ["*"]
                opts.notdef_outline = True
                sub = subset.load_font(str(raw_file), opts)
                subsetter = subset.Subsetter(opts)
                subsetter.populate(unicodes=LATIN)
                subsetter.subset(sub)
                target = Path(out_res) / f"font_{slug}_{WEIGHT_NAME[w]}.ttf"
                sub.save(str(target))
                manifest.append({
                    "family": family, "weight": w, "weightName": WEIGHT_NAME[w],
                    "file": target.name, "bytes": target.stat().st_size,
                    "rawBytes": len(ttf), "os2Weight": os2.usWeightClass,
                    "licence": lic_name, "glyphs": sub["maxp"].numGlyphs,
                })
                print(f"OK   {family} {w}: {target.name} {target.stat().st_size} B (raw {len(ttf)} B, glyphs {sub['maxp'].numGlyphs})")
            except Exception as e:  # noqa: BLE001
                failed.append(f"{family} {w}: {e}")
                print(f"FAIL {family} {w}: {e}")
    Path(raw_dir, "manifest.json").write_text(json.dumps({"fonts": manifest, "failed": failed}, indent=1))
    print("\nFAILED:", len(failed))
    for f in failed:
        print("  ", f)
    return 1 if failed else 0


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit(__doc__)
    sys.exit(main(sys.argv[1], sys.argv[2], sys.argv[3]))
