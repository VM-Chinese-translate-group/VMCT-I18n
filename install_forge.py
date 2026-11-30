"""Install the pinned Forge development libraries from the official client installer."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
from urllib.request import Request, urlopen

INSTALLER = "https://maven.minecraftforge.net/releases/net/minecraftforge/forge/1.20.1-47.4.10/forge-1.20.1-47.4.10-installer.jar"
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"

def download(url):
    with urlopen(Request(url, headers={"User-Agent": "Mozilla/5.0 VMCT-I18n CI"}), timeout=120) as response:
        return response.read()

def install(folder):
    folder.mkdir(parents=True, exist_ok=True)
    installer = folder / "forge-installer.jar"
    installer.write_bytes(download(INSTALLER))
    if hashlib.sha1(installer.read_bytes()).hexdigest() != download(INSTALLER + ".sha1").decode().split()[0]:
        raise ValueError("Forge installer checksum mismatch.")
    (folder / "launcher_profiles.json").write_text('{"profiles":{}}', encoding="utf-8")

    manifest = json.loads(download(MANIFEST))
    entry = next(item for item in manifest["versions"] if item["id"] == "1.20.1")
    raw = download(entry["url"])
    if hashlib.sha1(raw).hexdigest() != entry["sha1"]:
        raise ValueError("Minecraft version manifest checksum mismatch.")
    vanilla = folder / "versions/1.20.1"
    vanilla.mkdir(parents=True, exist_ok=True)
    (vanilla / "1.20.1.json").write_bytes(raw)
    client = json.loads(raw)["downloads"]["client"]
    jar = download(client["url"])
    if hashlib.sha1(jar).hexdigest() != client["sha1"]:
        raise ValueError("Minecraft client checksum mismatch.")
    (vanilla / "1.20.1.jar").write_bytes(jar)
    libraries = {item["name"]: item["downloads"]["artifact"] for item in json.loads(raw)["libraries"]
                 if "artifact" in item.get("downloads", {})}
    for name in ("com.mojang:brigadier:1.1.8", "com.google.code.gson:gson:2.10"):
        library = libraries[name]
        destination = folder / "libraries" / library["path"]
        destination.parent.mkdir(parents=True, exist_ok=True)
        data = download(library["url"])
        if hashlib.sha1(data).hexdigest() != library["sha1"]:
            raise ValueError(f"{name} checksum mismatch.")
        destination.write_bytes(data)
    logfile = folder / "forge-install.log"
    with logfile.open("wb") as log:
        result = subprocess.run(["java", "-Djava.awt.headless=true", "-jar", installer, "--installClient", folder],
                                stdout=log, stderr=subprocess.STDOUT, cwd=folder)
    if result.returncode:
        print("\n".join(logfile.read_text(encoding="utf-8", errors="replace").splitlines()[-60:]))
        result.check_returncode()
    srg = folder / "libraries/net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar"
    if not srg.is_file():
        raise FileNotFoundError(srg)

if __name__ == "__main__":
    install(Path(sys.argv[1]).resolve())
