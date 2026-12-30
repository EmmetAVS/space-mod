#!/usr/bin/env python3
"""How much the picture jumps when a viewer passes the drawn clouds, 8 km up, with the product's Earth shader and with
the prototype's copy of it.

Compiles the text of both shaders for the processor, with a few lines that give C++ the shader language's types, and
draws the Earth from one frame's way below the clouds and above them. Needs no window and no graphics card, only
clang++. Writes strips of pictures to run/clouds/ and fails if the prototype's shader still jumps, or if it changes
the picture where there are no clouds or from a low orbit.
"""
import pathlib
import re
import struct
import subprocess
import sys
import zlib

HERE = pathlib.Path(__file__).resolve().parent.parent
SHADER = "assets/spacemod/shaders/core/celestial_earth.fsh"
OUT = HERE / "run" / "clouds"

SHIM = r"""
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <string>
#include <thread>
#include <vector>
typedef float vec2 __attribute__((ext_vector_type(2)));
typedef float vec3 __attribute__((ext_vector_type(3)));
typedef float vec4 __attribute__((ext_vector_type(4)));
struct ivec2 { int x, y; };
static vec2 mk2(float a, float b) { vec2 v; v.x = a; v.y = b; return v; }
static vec2 mk2(float a) { return mk2(a, a); }
static vec2 mk2(ivec2 a) { return mk2(a.x, a.y); }
static vec3 mk3(float a, float b, float c) { vec3 v; v.x = a; v.y = b; v.z = c; return v; }
static vec3 mk3(float a) { return mk3(a, a, a); }
static vec4 mk4(vec3 a, float b) { vec4 v; v.xyz = a; v.w = b; return v; }
static ivec2 mki(vec2 a) { return {int(a.x), int(a.y)}; }
struct mat3 { vec3 c[3]; };
static vec3 operator*(const mat3 &m, vec3 v) { return m.c[0] * v.x + m.c[1] * v.y + m.c[2] * v.z; }
static float dot(vec2 a, vec2 b) { return a.x * b.x + a.y * b.y; }
static float dot(vec3 a, vec3 b) { return a.x * b.x + a.y * b.y + a.z * b.z; }
static float length(vec3 a) { return std::sqrt(dot(a, a)); }
static float length(vec2 a) { return std::sqrt(dot(a, a)); }
static vec3 normalize(vec3 a) { return a / length(a); }
static vec3 cross(vec3 a, vec3 b) { return mk3(a.y*b.z - a.z*b.y, a.z*b.x - a.x*b.z, a.x*b.y - a.y*b.x); }
static mat3 transpose(const mat3 &m) {
    return {mk3(m.c[0].x, m.c[1].x, m.c[2].x), mk3(m.c[0].y, m.c[1].y, m.c[2].y), mk3(m.c[0].z, m.c[1].z, m.c[2].z)};
}
static float max(float a, float b) { return a > b ? a : b; }
static float min(float a, float b) { return a < b ? a : b; }
static float abs_(float a) { return std::fabs(a); }
static vec3 exp(vec3 a) { return mk3(std::exp(a.x), std::exp(a.y), std::exp(a.z)); }
static vec2 sqrt(vec2 a) { return mk2(std::sqrt(a.x), std::sqrt(a.y)); }
static float atan(float y, float x) { return std::atan2(y, x); }
static float clamp(float a, float lo, float hi) { return min(max(a, lo), hi); }
static vec2 clamp(vec2 a, float lo, float hi) { return mk2(clamp(a.x, lo, hi), clamp(a.y, lo, hi)); }
static float mix(float a, float b, float t) { return a + (b - a) * t; }
static vec3 mix(vec3 a, vec3 b, float t) { return a + (b - a) * t; }
static float smoothstep(float a, float b, float x) { x = clamp((x - a) / (b - a), 0, 1); return x * x * (3 - 2 * x); }

struct Level { int w, h; std::vector<vec4> p; };
struct Texture { std::vector<Level> levels; bool wrap = true; };
typedef const Texture *sampler2D;
static vec4 at(const Texture *t, const Level &l, int x, int y) {
    x = t->wrap ? ((x % l.w) + l.w) % l.w : std::clamp(x, 0, l.w - 1);
    return l.p[size_t(std::clamp(y, 0, l.h - 1)) * l.w + x];
}
static vec4 linear(const Texture *t, int level, vec2 uv) {
    const Level &l = t->levels[level];
    float x = uv.x * l.w - 0.5f, y = uv.y * l.h - 0.5f;
    int i = int(std::floor(x)), j = int(std::floor(y));
    float u = x - i, v = y - j;
    return (at(t, l, i, j) * (1 - u) + at(t, l, i + 1, j) * u) * (1 - v)
            + (at(t, l, i, j + 1) * (1 - u) + at(t, l, i + 1, j + 1) * u) * v;
}
static vec4 textureGrad(const Texture *t, vec2 uv, vec2 dx, vec2 dy) {
    float w = t->levels[0].w, h = t->levels[0].h;
    float size = max(std::hypot(dx.x * w, dx.y * h), std::hypot(dy.x * w, dy.y * h));
    float lod = clamp(std::log2(max(size, 1e-9f)), 0, t->levels.size() - 1);
    int low = int(lod), high = std::min(low + 1, int(t->levels.size()) - 1);
    return linear(t, low, uv) * (1 - (lod - low)) + linear(t, high, uv) * (lod - low);
}
static vec4 textureLod(const Texture *t, vec2 uv, float) { return linear(t, 0, uv); }
static ivec2 textureSize(const Texture *t, int) { return {t->levels[0].w, t->levels[0].h}; }
static vec4 texelFetch(const Texture *t, ivec2 p, int) { return t->levels[0].p[0]; }
thread_local vec4 gl_FragCoord;
thread_local vec3 rayDx, rayDy;
#define dFdx(q) rayDx
#define dFdy(q) rayDy
#define vec2(...) mk2(__VA_ARGS__)
#define vec3(...) mk3(__VA_ARGS__)
#define vec4(...) mk4(__VA_ARGS__)
#define ivec2(...) mki(__VA_ARGS__)
#define abs abs_
"""

DRAW = r"""
#undef vec2
#undef vec3
#undef vec4
#undef ivec2
#undef abs
const int W = 320, H = 180;
const double R = 6371000;
static Texture load(const std::string &file, bool srgb, bool map) {
    std::ifstream in(file, std::ios::binary);
    int head[3];
    in.read((char *) head, 12);
    std::vector<unsigned char> raw(size_t(head[0]) * head[1] * head[2]);
    in.read((char *) raw.data(), raw.size());
    if (!in) { std::fprintf(stderr, "cannot read %s\n", file.c_str()); std::exit(2); }
    Texture t;
    t.wrap = map;
    Level l{head[0], head[1], {}};
    l.p.resize(size_t(l.w) * l.h);
    for (size_t i = 0; i < l.p.size(); i++) {
        for (int c = 0; c < 4; c++) {
            float v = c < head[2] ? raw[i * head[2] + c] / 255.0f : c == 3 ? 1 : raw[i * head[2]] / 255.0f;
            l.p[i][c] = !srgb || c == 3 ? v : v <= 0.04045f ? v / 12.92f : std::pow((v + 0.055f) / 1.055f, 2.4f);
        }
    }
    t.levels.push_back(l);
    for (int i = 0; map && i < 8; i++) {
        const Level &a = t.levels.back();
        Level b{a.w / 2, a.h / 2, {}};
        b.p.resize(size_t(b.w) * b.h);
        for (int y = 0; y < b.h; y++) for (int x = 0; x < b.w; x++) {
            b.p[size_t(y) * b.w + x] = (a.p[size_t(2*y) * a.w + 2*x] + a.p[size_t(2*y) * a.w + 2*x + 1]
                    + a.p[size_t(2*y + 1) * a.w + 2*x] + a.p[size_t(2*y + 1) * a.w + 2*x + 1]) * 0.25f;
        }
        t.levels.push_back(b);
    }
    return t;
}
/** What is shown, 0 to 1, from the top left; axes x east, y up, z south; looking north. */
static std::vector<float> draw(double lat, double lon, double pitch, double height) {
    lat *= M_PI / 180; lon *= M_PI / 180; pitch *= M_PI / 180;
    vec3 east = mk3(-sin(lon), cos(lon), 0), up = mk3(cos(lat) * cos(lon), cos(lat) * sin(lon), sin(lat));
    vec3 south = mk3(sin(lat) * cos(lon), sin(lat) * sin(lon), -cos(lat));
    for (int i = 0; i < 3; i++) Orient.c[i] = mk3(east[i], up[i], south[i]);
    CentreDir = mk3(0, -1, 0);
    SunDir = mk3(0, 0.8f, 0.6f);
    RadiusRatio = float(R / (R + height));
    GroundRadius = float(R);
    std::vector<float> shown(W * H * 3);
    std::vector<std::thread> threads;
    for (int part = 0; part < 8; part++) threads.emplace_back([&, part] {
        auto ray = [&](double x, double y) {
            double tan = std::tan(35 * M_PI / 180), a = (2 * x / W - 1) * tan * W / H, b = (1 - 2 * y / H) * tan;
            return mk3(a, b * cos(pitch) + sin(pitch), b * sin(pitch) - cos(pitch));
        };
        for (int y = part; y < H; y += 8) for (int x = 0; x < W; x++) {
            viewRay = ray(x + 0.5, y + 0.5);
            rayDx = normalize(ray(x + 1.5, y + 0.5)) - normalize(viewRay);
            rayDy = normalize(ray(x + 0.5, y - 0.5)) - normalize(viewRay);
            shade();
            // A plain display curve; the product's exposure follows the brightness.
            for (int c = 0; c < 3; c++) shown[3 * (y * W + x) + c] = pow(clamp(fragColor[c], 0, 1), 1 / 2.2f);
        }
    });
    for (auto &thread : threads) thread.join();
    return shown;
}
int main(int, char **argv) {
    std::string maps = argv[1], out = argv[2];
    Texture black, earth = load(maps + "/earth", true, true), water = load(maps + "/earth_water", false, true);
    Texture clouds = load(maps + "/earth_clouds", false, true), air = load(maps + "/earth_air", false, false);
    black.levels.push_back({1, 1, {mk4(mk3(0), 1)}});
    Background = &black; SurfaceMap = &earth; WaterMap = &water; CloudMap = &clouds; SolarColumns = &air;
    const char *names[] = {"sahara", "cape", "yucatan"};
    const double sites[][2] = {{20.9, 0}, {28.5, -80.6}, {20.9, -90.4}};
    // 7,996.5 to 8,003.5: one frame at 800 m/s and 110 frames a second.
    const std::vector<double> heights = {3100, 6000, 7996.5, 8003.5, 10000, 16000, 400000};
    for (int s = 0; s < 3; s++) for (int pitch : {-60, 0, 60}) {
        std::vector<std::vector<float>> seen;
        for (double h : heights) seen.push_back(draw(sites[s][0], sites[s][1], pitch, h));
        double jump = 0;
        for (size_t i = 0; i < seen[0].size(); i++) jump += std::fabs(seen[3][i] - seen[2][i]) / seen[0].size();
        std::printf("%s %d %.5f\n", names[s], pitch, jump);
        std::string base = out + "/" + names[s] + "_" + std::to_string(pitch);
        std::ofstream file(base + ".raw", std::ios::binary);
        for (auto &one : seen) for (float v : one) file.put(char(std::lround(255 * v)));
    }
}
"""


def png(path):
    """Width, height, bands and the bytes of an 8-bit PNG that is not interlaced."""
    data = path.read_bytes()
    at, idat = 8, b""
    while at < len(data):
        size, kind = struct.unpack(">I4s", data[at:at + 8])
        body = data[at + 8:at + 8 + size]
        if kind == b"IHDR":
            width, height, depth, colour, _, _, interlace = struct.unpack(">IIBBBBB", body)
        elif kind == b"IDAT":
            idat += body
        at += size + 12
    bands = {0: 1, 2: 3, 6: 4}[colour]
    assert depth == 8 and not interlace, path
    raw = zlib.decompress(idat)
    stride = width * bands
    before = bytearray(stride)
    out = bytearray()
    for y in range(height):
        start = y * (stride + 1)
        way, row = raw[start], bytearray(raw[start + 1:start + 1 + stride])
        if way == 1:
            for i in range(bands, stride):
                row[i] = (row[i] + row[i - bands]) & 255
        elif way == 2:
            for i in range(stride):
                row[i] = (row[i] + before[i]) & 255
        elif way == 3:
            for i in range(stride):
                row[i] = (row[i] + ((row[i - bands] if i >= bands else 0) + before[i]) // 2) & 255
        elif way == 4:
            for i in range(stride):
                a, b, c = (row[i - bands], before[i], before[i - bands]) if i >= bands else (0, before[i], 0)
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                row[i] = (row[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        out += row
        before = row
    return width, height, bands, bytes(out)


def write_png(path, width, height, rgb):
    def chunk(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))
    rows = b"".join(b"\0" + rgb[y * width * 3:(y + 1) * width * 3] for y in range(height))
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b""))


def translated(text):
    """The shader as C++: its inputs become variables, its main a function, its numbers floats."""
    text = re.sub(r"^#version.*$", "", text, flags=re.M)
    text = re.sub(r"^uniform (\w+) (\w+);", r"static \1 \2;", text, flags=re.M)
    text = re.sub(r"^(?:in|out) (\w+) (\w+);", r"thread_local \1 \2;", text, flags=re.M)
    text = text.replace("void main()", "void shade()")
    return re.sub(r"(?<![\w.])(\d+\.\d*(?:e-?\d+)?|\d+e-?\d+)", r"\1f", text)


def main():
    product = HERE / "build" / "product" / "mod" / "src" / "main" / "resources"
    maps = OUT / "maps"
    maps.mkdir(parents=True, exist_ok=True)
    textures = product / "assets/spacemod/textures/sky"
    for name in ("earth", "earth_water", "earth_clouds", "earth_air"):
        source, target = textures / f"{name}.png", maps / name
        if not target.exists() or target.stat().st_mtime < source.stat().st_mtime:
            width, height, bands, data = png(source)
            target.write_bytes(struct.pack("<3i", width, height, bands) + data)
    commit = re.search(r"product_commit\s*=\s*(\w+)", (HERE / "gradle.properties").read_text()).group(1)
    shaders = {
        "product": subprocess.run(["git", "show", f"{commit}:mod/src/main/resources/{SHADER}"], cwd=HERE, check=True,
                                  capture_output=True, text=True).stdout,
        "faded": (HERE / "src/main/resources" / SHADER).read_text(),
    }
    jumps, pictures = {}, {}
    for name, text in shaders.items():
        folder = OUT / name
        folder.mkdir(exist_ok=True)
        (folder / "shader.cpp").write_text(SHIM + translated(text) + DRAW)
        subprocess.run(["clang++", "-std=c++20", "-O2", "-w", "-o", folder / "shader", folder / "shader.cpp"], check=True)
        lines = subprocess.run([folder / "shader", maps, folder], check=True, capture_output=True, text=True).stdout
        for line in lines.splitlines():
            site, pitch, jump = line.split()
            jumps[name, site, int(pitch)] = float(jump)
            pictures[name, site, int(pitch)] = (folder / f"{site}_{pitch}.raw").read_bytes()
    width, height, size = 320, 180, 320 * 180 * 3
    wrong = []
    print("Mean change of the picture in the frame that passes the clouds, % of full brightness, and pictures that differ")
    for (name, site, pitch), jump in jumps.items():
        if name != "product":
            continue
        after = jumps["faded", site, pitch]
        old, new = pictures[name, site, pitch], pictures["faded", site, pitch]
        orbit = old[-size:] == new[-size:]
        same = max(abs(a - b) for a, b in zip(old, new))
        print(f"{site:8} looking {pitch:4}°: product {100 * jump:6.2f}  faded {100 * after:6.2f}   "
              f"largest difference at any height {same:3} of 255, from 400 km {'none' if orbit else 'SOME'}")
        if after > 0.002:
            wrong.append(f"{site} {pitch}: still jumps")
        if not orbit:
            wrong.append(f"{site} {pitch}: changed from orbit")
        if len(old) != 7 * size:
            wrong.append(f"{site} {pitch}: picture incomplete")
        # Rows: product, faded. Columns: the heights.
        rows = [b"".join(data[h * size + y * width * 3:h * size + (y + 1) * width * 3] for h in range(7))
                for data in (old, new) for y in range(height)]
        write_png(OUT / f"{site}_{pitch}.png", 7 * width, 2 * height, b"".join(rows))
    if jumps["product", "sahara", -60] < 0.02:
        wrong.append("the product's shader does not jump either: this check proves nothing")
    print("\n".join(wrong) or "ok")
    return bool(wrong)


if __name__ == "__main__":
    sys.exit(main())
