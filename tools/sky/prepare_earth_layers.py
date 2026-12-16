#!/usr/bin/env python3
"""Generate the REND-10 Earth textures. Usage: prepare_earth_layers.py <download dir>."""

import math
from pathlib import Path
from random import Random
import struct
import sys
import zipfile

from PIL import Image, ImageDraw

from prepare_sky_data import ASSETS, SOURCES, fetch

OCEAN = "ne_50m_ocean.zip"
SOURCES[OCEAN] = (
    "https://naturalearth.s3.amazonaws.com/5.1.2/50m_physical/ne_50m_ocean.zip",
    "abf268ba229f5eaab5012d7bfba340b424a4d25ed1efa085815c4a17ee0fd77d",
)


def ocean_mask(source):
    with zipfile.ZipFile(source) as archive:
        data = archive.read("ne_50m_ocean.shp")
    # ESRI Polygon records: clockwise exteriors, counterclockwise holes.
    # Natural Earth splits ocean polygons at the antimeridian.
    rings = []
    offset = 100
    while offset < len(data):
        _, words = struct.unpack_from(">2i", data, offset)
        content = offset + 8
        shape, parts, count = struct.unpack_from("<i32x2i", data, content)
        if shape != 5:
            raise ValueError(f"Expected a Polygon record, got {shape}")
        first = struct.unpack_from(f"<{parts}i", data, content + 44)
        points = list(struct.iter_unpack("<2d", data[content + 44 + 4 * parts:offset + 8 + 2 * words]))
        for start, end in zip(first, (*first[1:], count)):
            ring = points[start:end]
            area = sum(x * next_y - y * next_x for (x, y), (next_x, next_y) in zip(ring, ring[1:]))
            rings.append((area, ring))
        offset += 8 + 2 * words
    width, height = 4096, 2048
    image = Image.new("L", (width, height))
    draw = ImageDraw.Draw(image)
    # Paint large rings first so small islands and enclosed basins cut through them.
    for area, ring in sorted(rings, key=lambda pair: -abs(pair[0])):
        draw.polygon([((x / 360 + 0.5) * width, (0.5 - y / 180) * height) for x, y in ring],
                     fill=255 if area < 0 else 0)
    image = image.resize((2048, 1024), Image.Resampling.BOX)
    for lon, lat, expected in [(-140, 0, 255), (15, 24, 0), (179, 0, 255), (-179, 0, 255)]:
        assert image.getpixel((int((lon / 360 + 0.5) * 2048), int((0.5 - lat / 180) * 1024))) == expected
    return image


def noise(x, y, z, frequency):
    coordinates = [x * frequency, y * frequency, z * frequency]
    base = [math.floor(c) for c in coordinates]
    fraction = [c - b for c, b in zip(coordinates, base)]
    u, v, w = [f * f * (3 - 2 * f) for f in fraction]
    value = 0.0
    for dz, wz in enumerate((1 - w, w)):
        for dy, wy in enumerate((1 - v, v)):
            for dx, wx in enumerate((1 - u, u)):
                h = ((base[0] + dx) * 73856093 ^ (base[1] + dy) * 19349663
                     ^ (base[2] + dz) * 83492791 ^ 401021)
                h = ((h ^ (h >> 13)) * 1274126177) & 0xffffffff
                value += (h / 0xffffffff) * wx * wy * wz
    return value


def cloud_coverage():
    width, height = 1024, 512
    longitudes = [math.tau * ((i + 0.5) / width - 0.5) for i in range(width)]
    pixels = bytearray()
    for row in range(height):
        lat = math.pi * (0.5 - (row + 0.5) / height)
        z = math.sin(lat)
        for lon in longitudes:
            x, y = math.cos(lat) * math.cos(lon), math.cos(lat) * math.sin(lon)
            latitude_warp = noise(x, y, z, 4) - 0.5
            band = math.cos(18 * z + 7 * latitude_warp)
            stretched_z = z * 2.5 + latitude_warp * 0.30
            wind = 0.35 * math.sin(9 * z + 3 * latitude_warp) + 0.24 * (noise(z, x, y, 6) - 0.5)
            warped_x = math.cos(wind) * x - math.sin(wind) * y
            warped_y = math.sin(wind) * x + math.cos(wind) * y
            coverage = (0.39 * noise(warped_x, warped_y, stretched_z, 7)
                        + 0.27 * noise(warped_x, warped_y, stretched_z, 15)
                        + 0.18 * noise(warped_x, warped_y, z, 35)
                        + 0.10 * noise(warped_x, warped_y, z, 73)
                        + 0.06 * noise(warped_x, warped_y, z, 151) + 0.08 * band)
            pixels.append(round(255 * min(1, max(0, coverage))))
    return Image.frombytes("L", (width, height), bytes(pixels))


def resize_wrapped(image, size):
    # Bicubic sampling must see across the antimeridian just like the game sampler.
    width, height = image.size
    padded = Image.new("L", (width + 4, height))
    padded.paste(image.crop((width - 2, 0, width, height)), (0, 0))
    padded.paste(image, (2, 0))
    padded.paste(image.crop((0, 0, 2, height)), (width + 2, 0))
    return padded.resize(size, Image.Resampling.BICUBIC, box=(2, 0, width + 2, height))


def cloud_map():
    size = (4096, 2048)
    broad = resize_wrapped(cloud_coverage(), size)
    rng = Random(401021)
    detail = Image.new("L", size, 128)
    for columns, weight in ((96, 0.65), (192, 0.38), (384, 0.25), (768, 0.16)):
        rows = columns // 2
        grid = Image.frombytes("L", (columns, rows), rng.randbytes(columns * rows))
        detail = Image.blend(detail, resize_wrapped(grid, size), weight)
    # The fine longitude/latitude noise is suppressed at the poles, where only the
    # spherical field is well defined. It supplies texture across transitions elsewhere.
    polar_weight = Image.frombytes("L", (1, size[1]), bytes(
        round(255 * math.sin(math.pi * (row + 0.5) / size[1]) ** 0.7) for row in range(size[1])
    )).resize(size, Image.Resampling.NEAREST)
    coverage = Image.blend(broad, Image.composite(detail, Image.new("L", size, 128), polar_weight), 0.29)
    opacity_curve = []
    for value in range(256):
        opacity = min(1, max(0, (value / 255 - 0.43) / 0.32))
        opacity_curve.append(round(255 * opacity * opacity * (3 - 2 * opacity)))
    return coverage.point(opacity_curve)


def solar_columns():
    """Integrated molecular/aerosol density in metres, for rays that clear the ground."""
    width, height = 256, 64
    radius, atmosphere = 6371000, 100000
    image = Image.new("RGBA", (width, height))
    pixels = image.load()
    for y in range(height):
        altitude = atmosphere * (y / (height - 1)) ** 2
        r = radius + altitude
        horizon = -math.sqrt(1 - (radius / r) ** 2)
        for x in range(width):
            mu = horizon + (1 - horizon) * (x / (width - 1)) ** 2
            offset = r * mu
            end = math.sqrt((radius + atmosphere) ** 2 - r * r + offset * offset) - offset
            # Split at closest approach so near-horizontal paths sample the dense air well.
            split = max(0, -offset)
            rayleigh, mie = 0.0, 0.0
            for start, stop in ((0, split), (split, end)):
                step = (stop - start) / 96
                for i in range(96):
                    t = start + (i + 0.5) * step
                    h = max(0, math.sqrt(r * r + t * (t + 2 * offset)) - radius)
                    rayleigh += step * math.exp(-h / 8000)
                    mie += step * math.exp(-h / 1200)
            # Two unsigned 16-bit values, encoded in high/low byte pairs. Linear texture
            # filtering interpolates the decoded columns since both weights are linear.
            a = round(rayleigh / 600000 * 65535)
            b = round(mie / 250000 * 65535)
            pixels[x, y] = (a >> 8, a & 255, b >> 8, b & 255)
    return image


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    cache = Path(sys.argv[1])
    cache.mkdir(parents=True, exist_ok=True)
    out = ASSETS / "textures/sky"
    ocean_mask(fetch(cache, OCEAN)).save(out / "earth_water.png")
    cloud_map().save(out / "earth_clouds.png")
    solar_columns().save(out / "earth_air.png")


if __name__ == "__main__":
    main()
