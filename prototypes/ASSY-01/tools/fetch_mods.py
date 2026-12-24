#!/usr/bin/env python3
"""Downloads the existing mods the compatibility runs use, checks them against the
checksums below, and never commits them."""
import hashlib, json, pathlib, urllib.request
OUT = pathlib.Path(__file__).resolve().parents[1] / "build/mods"
VERSIONS = {"create": "UjX6dr61", "mekanism": "FySlQ9qE", "ae2": "7Ac6mXbf", "immersiveengineering": "uNRARSH2",
            "guideme": "QeYKsstN"}  # AE2 needs GuideME.
# The files the tests were run with, by SHA-256.
TESTED = {
    "ImmersiveEngineering-1.21.1-12.4.2-194.jar":
        "45942985a4a4aebf265b8e22a0c54a96208637471f36f2532ff5d4911322debc",
    "Mekanism-1.21.1-10.7.20.86.jar":
        "b0d02064d44af822a25df3c95a9bef976ce31594f1cbc030e8e923dbaf544af0",
    "appliedenergistics2-19.2.20.jar":
        "219cbf2b3e677567d843ddeea568eda75db35dea545b04b7b904c8587c264077",
    "create-1.21.1-6.0.10.jar":
        "ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a",
    "guideme-21.1.22.jar":
        "108337ff98c706b18ed2fbec077b3337ba72c08f8b46a273534886280e89ef0d",
}


def get(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "mod-compat-check"}), timeout=60).read()


OUT.mkdir(parents=True, exist_ok=True)
# Nothing to fetch when the tested files are already there.
if all((OUT / name).is_file() and hashlib.sha256((OUT / name).read_bytes()).hexdigest() == wanted
       for name, wanted in TESTED.items()):
    print("the mods are there")
    raise SystemExit
api = "https://api.modrinth.com/v2/"
versions = [json.loads(get(api + "version/" + v)) for v in VERSIONS.values()]
for version in versions:
    file = next((f for f in version["files"] if f["primary"]), version["files"][0])
    path = OUT / pathlib.Path(file["filename"]).name
    if not path.exists():
        data = get(file["url"])
        assert hashlib.sha512(data).hexdigest() == file["hashes"]["sha512"], path
        path.write_bytes(data)
    found = hashlib.sha256(path.read_bytes()).hexdigest()
    assert found == TESTED[path.name], f"{path.name} is not the file that was tested: {found}"
    print(version["id"], path.name, found[:16])
