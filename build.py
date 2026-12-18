"""Compile the three loader adapters and package one entry JAR."""
import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import subprocess
import tempfile
from urllib.request import urlopen
from zipfile import ZIP_DEFLATED, ZipFile

HERE = Path(__file__).resolve().parent
FABRIC_MAVEN = "https://maven.fabricmc.net/"
NEOFORGE_MAVEN = "https://maven.neoforged.net/releases/"
ADAPTER_LIBRARIES = (
    (FABRIC_MAVEN, "net/fabricmc/fabric-loader/0.18.4/fabric-loader-0.18.4.jar",
     "ea300b841949a290641db8c137e3da205462a089a7472d8f1657179fd23bcf4a"),
    (FABRIC_MAVEN, "net/fabricmc/sponge-mixin/0.17.0+mixin.0.8.7/sponge-mixin-0.17.0+mixin.0.8.7.jar",
     "e7889fcd185e4199052dcbcf0fe2128581cbf8630aea7feb37429667b1ba49a9"),
    (NEOFORGE_MAVEN, "net/neoforged/fancymodloader/loader/9.0.16/loader-9.0.16.jar",
     "50005884a892e141dc8f0dbcc035749ca68817fad7705503437b2b0a19da9d39"),
    (NEOFORGE_MAVEN, "net/neoforged/fancymodloader/securejarhandler/9.0.16/securejarhandler-9.0.16.jar",
     "e88860c41919c30410bdd0e37c3da615f81e3450d8c3693442e64006648b900f"),
    (NEOFORGE_MAVEN, "net/neoforged/mergetool/2.0.0/mergetool-2.0.0-api.jar",
     "0260881294d8b218afe3d673f084d3745a55c28b35205d07d5e62d7f22202a00"),
)


def adapter_libraries(root, fetch):
    for repository, name, expected in ADAPTER_LIBRARIES:
        file = root / name
        if file.is_file():
            data = file.read_bytes()
        elif fetch:
            with urlopen(repository + name, timeout=30) as response:
                data = response.read()
        else:
            raise FileNotFoundError(file)
        if sha256(data).hexdigest() != expected:
            raise ValueError(f"Unexpected SHA-256 for {file}")
        if not file.is_file():
            file.parent.mkdir(parents=True, exist_ok=True)
            with tempfile.TemporaryDirectory(dir=file.parent) as scratch:
                temporary = Path(scratch) / file.name
                temporary.write_bytes(data)
                temporary.replace(file)
        yield file


def build(args):
    forge = "1.20.1-47.4.10"
    names = [
        f"net/minecraftforge/fmlloader/{forge}/fmlloader-{forge}.jar",
        "net/minecraftforge/forgespi/7.0.1/forgespi-7.0.1.jar",
        "net/minecraftforge/mergetool/1.1.5/mergetool-1.1.5-api.jar",
        "cpw/mods/securejarhandler/2.1.10/securejarhandler-2.1.10.jar",
        "org/apache/maven/maven-artifact/3.8.5/maven-artifact-3.8.5.jar",
    ]
    libraries = [args.libraries / name for name in names]
    for file in libraries:
        if not file.is_file():
            raise FileNotFoundError(file)
    libraries += list(adapter_libraries(args.libraries, args.fetch_adapter_libraries))
    key = args.public_key.read_bytes()
    version = (HERE / "VERSION").read_text(encoding="ascii").strip()
    if not key.startswith(bytes.fromhex("302a300506032b6570032100")) or len(key) != 44:
        raise ValueError("Expected an Ed25519 public key in X.509 DER format.")
    output = (args.output or Path("build") / f"vmct-i18n-{version}.jar").resolve()
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as scratch:
        classes = Path(scratch) / "classes"
        classes.mkdir()
        source = HERE / "src/main"
        subprocess.run([
            args.java_home / "bin" / ("javac.exe" if os.name == "nt" else "javac"),
            "--release", "17", "-encoding", "UTF-8", "-proc:none",
            "-cp", os.pathsep.join(map(str, libraries)), "-d", classes,
            *sorted((source / "java").rglob("*.java")),
        ], check=True)
        staging = Path(scratch) / output.name
        with ZipFile(staging, "w", ZIP_DEFLATED) as jar:
            jar.writestr("META-INF/MANIFEST.MF",
                         "Manifest-Version: 1.0\r\nAutomatic-Module-Name: top.vmct.i18n\r\n"
                         f"Implementation-Title: VMCT Localization Patches\r\nImplementation-Vendor: Maxing\r\n"
                         f"Implementation-Version: {version}\r\n\r\n")
            jar.writestr("vmct-catalog-public.der", key)
            jar.writestr("vmct-entry-version.txt", version + "\n")
            jar.writestr("LICENSE", (HERE / "LICENSE").read_bytes())
            for directory in [classes, source / "resources"]:
                for file in sorted(directory.rglob("*")):
                    if not file.is_file():
                        continue
                    name = file.relative_to(directory).as_posix()
                    data = file.read_bytes()
                    if name == "fabric.mod.json":
                        metadata = json.loads(data)
                        metadata["version"] = version
                        data = (json.dumps(metadata, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
                    jar.writestr(name, data)
        staging.replace(output)
    print(output)

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--libraries", required=True, type=Path)
    parser.add_argument("--java-home", required=True, type=Path)
    parser.add_argument("--fetch-adapter-libraries", action="store_true")
    parser.add_argument("--public-key", type=Path, default=HERE / "catalog-public.der")
    parser.add_argument("--output", type=Path, default=None)
    build(parser.parse_args())
