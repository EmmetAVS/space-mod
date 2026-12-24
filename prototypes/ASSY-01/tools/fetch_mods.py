#!/usr/bin/env python3
"""Downloads the existing mods the compatibility runs use, checks their SHA-512, and never commits them."""
import hashlib, json, pathlib, urllib.request
OUT = pathlib.Path(__file__).resolve().parents[1] / "build/mods"
VERSIONS = {"create": "UjX6dr61", "mekanism": "FySlQ9qE", "ae2": "7Ac6mXbf", "immersiveengineering": "uNRARSH2"}
GUIDEME = "Ck4E7v7R"  # AE2 needs it


def get(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "mod-compat-check"}), timeout=60).read()


OUT.mkdir(parents=True, exist_ok=True)
api = "https://api.modrinth.com/v2/"
versions = [json.loads(get(api + "version/" + v)) for v in VERSIONS.values()]
versions.append(json.loads(get(api + f"project/{GUIDEME}/version?loaders=%5B%22neoforge%22%5D&game_versions=%5B%221.21.1%22%5D"))[0])
for version in versions:
    file = next((f for f in version["files"] if f["primary"]), version["files"][0])
    path = OUT / pathlib.Path(file["filename"]).name
    if not path.exists():
        data = get(file["url"])
        assert hashlib.sha512(data).hexdigest() == file["hashes"]["sha512"], path
        path.write_bytes(data)
    print(version["id"], path.name, file["hashes"]["sha512"][:16])
