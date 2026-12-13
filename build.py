"""Compile the Forge dependency locator and package its i18n resources."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile

HERE = Path(__file__).resolve().parent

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
        extra = ""
        if args.super_early:
            from patches.super_early import build_patch
            patch = build_patch.build(args, Path(scratch))
            extra = "Main-Class: top.vmct.i18n.EarlyInstaller\r\n"
        with ZipFile(staging, "w", ZIP_DEFLATED) as jar:
            jar.writestr("META-INF/MANIFEST.MF",
                         "Manifest-Version: 1.0\r\nAutomatic-Module-Name: top.vmct.i18n\r\n"
                         f"{extra}Implementation-Title: VMCT Localization Patches\r\nImplementation-Vendor: Maxing\r\n"
                         f"Implementation-Version: {version}\r\n\r\n")
            if args.super_early:
                jar.write(patch, patch.name)
                patch.replace(output.parent / patch.name)
            jar.writestr("vmct-catalog-public.der", key)
            jar.writestr("LICENSE", (HERE / "LICENSE").read_bytes())
            for directory in [classes, source / "resources"]:
                for file in sorted(directory.rglob("*")):
                    if file.is_file():
                        jar.writestr(file.relative_to(directory).as_posix(), file.read_bytes())
        staging.replace(output)
    print(output)
    if args.super_early:
        target = output.parent / (args.super_early.stem + "-vmct.jar")
        with tempfile.TemporaryDirectory(dir=output.parent) as work:
            staged = Path(work) / target.name
            subprocess.run([args.java_home / "bin" / ("java.exe" if os.name == "nt" else "java"),
                            "-jar", output, args.super_early, staged], check=True)
            staged.replace(target)
        print(target)

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--libraries", required=True, type=Path)
    parser.add_argument("--java-home", required=True, type=Path)
    parser.add_argument("--public-key", type=Path, default=HERE / "catalog-public.der")
    parser.add_argument("--output", type=Path, default=None)
    parser.add_argument("--super-early", type=Path)
    parser.add_argument("--font", type=Path, default=Path("/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"))
    build(parser.parse_args())
