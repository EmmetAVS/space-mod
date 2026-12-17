#!/usr/bin/env python3
"""Derive the sky data shipped with the mod (REND-04, task spec R9).

usage: prepare_sky_data.py <download dir>

Fetches any missing source into <download dir> (with curl), checks each SHA-256 and writes, under
mod/src/main/resources/assets/spacemod/:
  sky/stars.csv                 HYG stars of magnitude 6.5 or brighter, Sun excluded
  textures/sky/earth.png        2048 x 1024, Lanczos-downscaled Blue Marble
  textures/sky/moon.png         2048 x 1024, format conversion only
  sky/NOTICE.md                 sources, terms, credit lines and changes
Running it twice leaves the outputs byte-identical. The mod never downloads anything.
"""
import csv
import gzip
import hashlib
import io
import subprocess
import sys
from pathlib import Path

from PIL import Image

SOURCES = {
    "hyg_v44.csv.gz": (
        "https://codeberg.org/astronexus/hyg/media/branch/main/data/hyg/CURRENT/hyg_v44.csv.gz",
        "00b349893b9a53106dd488d8371e8d2fa586043e500bb3cdb8bff3931682197d",
    ),
    "earth_bmng_200408.jpg": (
        "https://assets.science.nasa.gov/content/dam/science/esd/eo/images/bmng/"
        "bmng-topography-bathymetry/august/world.topo.bathy.200408.3x5400x2700.jpg",
        "f76d7b94445e8975a755c849ddaa93ed07b7e01118fb0b7e6bc5546a68c18d5c",
    ),
    "moon_lroc_color_2k.jpg": (
        "https://svs.gsfc.nasa.gov/vis/a000000/a004700/a004720/lroc_color_2k.jpg",
        "f7130a1822681fa7512d7dcfd40db8c10b9ba4f06777910348698260ed7a2170",
    ),
}
MAX_MAGNITUDE = 6.5
MAP_SIZE = (2048, 1024)
ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "mod/src/main/resources/assets/spacemod"

NOTICE = """# Sky data notice

The sky of the space dimension is drawn from the following data. It is derived by
`tools/sky/prepare_sky_data.py` in the mod's repository, which lists each source's URL and SHA-256.

## Stars: `sky/stars.csv`

- Source: HYG database v4.4 by the astronexus project (https://codeberg.org/astronexus/hyg), which
  combines the Hipparcos, Yale Bright Star and Gliese catalogues.
- Terms: Creative Commons Attribution-ShareAlike 4.0 (https://creativecommons.org/licenses/by-sa/4.0/).
- Changes: rows filtered to apparent visual magnitude 6.5 or brighter, the Sun removed, and reduced
  to five columns (HYG id, right ascension in degrees, declination in degrees, magnitude, B-V
  colour index). Right ascension was converted from hours to degrees.
- `stars.csv` is distributed under CC BY-SA 4.0. This licence applies to that file, not to the
  mod's code.

## Earth map: `textures/sky/earth.png`

- Source: NASA Blue Marble: Next Generation, August 2004, with topography and bathymetry.
- Credit: NASA Earth Observatory.
- Terms: NASA media usage guidelines (https://www.nasa.gov/nasa-brand-center/images-and-media/).
- Changes: downscaled from 5400 x 2700 to 2048 x 1024 pixels and saved as PNG.

## Moon map: `textures/sky/moon.png`

- Source: NASA CGI Moon Kit (SVS 4720), `lroc_color_2k.jpg`.
- Credit: NASA's Scientific Visualization Studio.
- Terms: NASA media usage guidelines (https://www.nasa.gov/nasa-brand-center/images-and-media/).
- Changes: converted from JPEG to PNG.

## Earth layers: `textures/sky/earth_water.png`, `earth_clouds.png`, `earth_air.png`

- Water: made with Natural Earth 1:50m Oceans, public domain
  (https://www.naturalearthdata.com/about/terms-of-use/). Ocean polygons rasterized to the same
  longitude and latitude grid as the Earth map; inland waters are not included.
- Clouds: original synthetic pattern by Space Mod contributors, distributed under CC0 1.0
  (https://creativecommons.org/publicdomain/zero/1.0/). Seeded (`401021`) spherical noise is
  warped into bands, then combined with seam-wrapped fine detail to make a 4096 × 2048 grayscale
  opacity field. The fine detail fades toward the poles.
- Air: original Space Mod numerical lookup, distributed under CC0 1.0. Stores integrated
  density columns for exponential molecular and aerosol layers, with no external input.
- Reproduce all three with `tools/sky/prepare_earth_layers.py <download dir>` and
  `tools/sky/requirements.txt`. The generator pins the ocean download URL and SHA-256.

No NASA logo or insignia is used. Nothing here states or implies endorsement by NASA, the astronexus
project or any other source.
"""


def fetch(directory: Path, name: str) -> Path:
    url, sha = SOURCES[name]
    path = directory / name
    if not path.exists():
        subprocess.run(["curl", "-fsSL", "-m", "600", "-o", str(path), url], check=True)
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    if digest != sha:
        sys.exit(f"{name}: SHA-256 {digest} differs from the expected {sha}")
    return path


def stars(source: Path) -> int:
    rows = []
    with gzip.open(source, "rt", encoding="utf-8", newline="") as handle:
        for row in csv.DictReader(handle):
            if row["proper"] == "Sol" or row["id"] == "0" or not row["mag"]:
                continue
            if float(row["mag"]) > MAX_MAGNITUDE:
                continue
            rows.append((int(row["id"]), float(row["ra"]) * 15.0, float(row["dec"]),
                         row["mag"], row["ci"]))
    rows.sort()
    out = ASSETS / "sky/stars.csv"
    out.parent.mkdir(parents=True, exist_ok=True)
    with out.open("w", encoding="utf-8", newline="\n") as handle:
        handle.write("id,ra_deg,dec_deg,mag,ci\n")
        for id_, ra, dec, mag, ci in rows:
            handle.write(f"{id_},{ra:.6f},{dec:.6f},{mag},{ci}\n")
    return len(rows)


def texture(source: Path, name: str) -> None:
    image = Image.open(source).convert("RGB")
    if image.size != MAP_SIZE:
        image = image.resize(MAP_SIZE, Image.LANCZOS)
    out = ASSETS / "textures/sky" / name
    out.parent.mkdir(parents=True, exist_ok=True)
    image.save(out, format="PNG", optimize=True)


def main() -> None:
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    directory = Path(sys.argv[1])
    directory.mkdir(parents=True, exist_ok=True)
    paths = {name: fetch(directory, name) for name in SOURCES}
    count = stars(paths["hyg_v44.csv.gz"])
    texture(paths["earth_bmng_200408.jpg"], "earth.png")
    texture(paths["moon_lroc_color_2k.jpg"], "moon.png")
    (ASSETS / "sky/NOTICE.md").write_text(NOTICE, encoding="utf-8")
    print(f"stars: {count}")


if __name__ == "__main__":
    main()
