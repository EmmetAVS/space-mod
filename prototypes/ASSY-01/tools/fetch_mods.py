#!/usr/bin/env python3
"""Downloads the existing mods the compatibility runs use, checks their SHA-512, and never commits them."""
import hashlib, json, pathlib, urllib.request
OUT = pathlib.Path(__file__).resolve().parents[1] / "build/mods"
VERSIONS = {"create": "UjX6dr61", "mekanism": "FySlQ9qE", "ae2": "7Ac6mXbf", "immersiveengineering": "uNRARSH2",
            "guideme": "QeYKsstN"}  # AE2 needs GuideME.


def get(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "mod-compat-check"}), timeout=60).read()


OUT.mkdir(parents=True, exist_ok=True)
api = "https://api.modrinth.com/v2/"
versions = [json.loads(get(api + "version/" + v)) for v in VERSIONS.values()]
for version in versions:
    file = next((f for f in version["files"] if f["primary"]), version["files"][0])
    path = OUT / pathlib.Path(file["filename"]).name
    if not path.exists():
        data = get(file["url"])
        assert hashlib.sha512(data).hexdigest() == file["hashes"]["sha512"], path
        path.write_bytes(data)
    print(version["id"], path.name, file["hashes"]["sha512"][:16])
