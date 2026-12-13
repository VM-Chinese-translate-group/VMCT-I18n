"""Build a localized copy without changing the original Super Early jar."""
import hashlib
import os
from pathlib import Path
import struct
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
PKG = "com/bawnorton/super_early/"
RENDERER = PKG + "StartupScreenRenderer.class"
SHA = "0352bcfe9bc1f907917282203a53f6b6b819d0e6a7129ab159e2213212a74356"


def bitmap(font_path):
    from PIL import Image, ImageDraw, ImageFont
    font = ImageFont.truetype(str(font_path), 18, index=2)
    if font.getname()[0] != "Noto Sans CJK SC":
        raise ValueError("Expected NotoSansCJK-Regular.ttc with SC at index 2")
    chars = set("0123456789")
    for line in (HERE / "zh_cn.properties").read_text(encoding="utf8").splitlines():
        chars.update(line.split("=", 1)[1].replace("%s", "").replace(" ", ""))
    result = bytearray(struct.pack(">H", len(chars)))
    for c in sorted(chars):
        image = Image.new("L", (18, 20))
        ImageDraw.Draw(image).text((0, 16), c, font=font, anchor="ls", fill=255)
        runs = bytearray()
        for y in range(20):
            start = None
            for x in range(19):
                if x < 18 and image.getpixel((x, y)) >= 100:
                    if start is None:
                        start = x
                elif start is not None:
                    runs.extend((y, start, x))
                    start = None
        if not runs:
            raise ValueError(c)
        result.extend(struct.pack(">HH", ord(c), len(runs)))
        result.extend(runs)
    return result


def build(args, directory):
    original = args.super_early.resolve()
    output = directory / "super-early.zip"
    asm = args.libraries / "org/ow2/asm/asm/9.7.1/asm-9.7.1.jar"
    forge = "1.20.1-47.4.10"
    display = args.libraries / f"net/minecraftforge/fmlearlydisplay/{forge}/fmlearlydisplay-{forge}.jar"
    java = args.java_home / "bin"
    suffix = ".exe" if os.name == "nt" else ""
    with ZipFile(original) as src, tempfile.TemporaryDirectory(dir=directory) as work:
        renderer = src.read(RENDERER)
        if hashlib.sha256(renderer).hexdigest() != SHA:
            raise ValueError("Unrecognized Super Early renderer. Expected DeceasedCraft 1.1.0")
        tmp = Path(work)
        language = HERE.parents[1] / "src/main/java/top/vmct/i18n/EarlyLanguage.java"
        # Relocate into the early module to avoid a split package with the locator.
        local = tmp / language.name
        local.write_text(language.read_text().replace("top.vmct.i18n", "com.bawnorton.super_early"))
        subprocess.run([java / ("javac"+suffix), "--release", "17", "-encoding", "UTF-8",
                        "-cp", os.pathsep.join(map(str, [asm, display])), "-d", tmp,
                        HERE / "Patch.java", HERE / "VmctLabels.java", local], check=True)
        target = tmp / RENDERER
        target.write_bytes(renderer)
        subprocess.run([java / ("java"+suffix), "-cp", os.pathsep.join(map(str, [tmp, asm])),
                        "Patch", target], check=True)
        with ZipFile(tmp / output.name, "w", ZIP_DEFLATED) as jar:
            jar.writestr("renderer.sha256", SHA)
            for file in (tmp / PKG).glob("*.class"):
                jar.write(file, PKG + file.name)
            jar.write(HERE / "zh_cn.properties", PKG + "zh_cn.properties")
            jar.write(HERE / "OFL.txt", PKG + "OFL.txt")
            jar.writestr(PKG + "vmct.bin", bitmap(args.font))
        (tmp / output.name).replace(output)
    return output
