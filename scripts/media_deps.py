"""Prepare the pinned Android media runtime for the project's SDK-only build."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import struct
import tempfile
from urllib.request import urlopen
from zipfile import ZIP_DEFLATED, ZipFile

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".tools/media"
MAVEN = "https://repo.maven.apache.org/maven2/"
AAR = "dev/ffmpegkit-maintained/ffmpeg-kit-full/8.1.9/ffmpeg-kit-full-8.1.9.aar"
JAR = "com/arthenica/smart-exception-java/0.2.1/smart-exception-java-0.2.1.jar"
COMMON = JAR.replace("exception-java", "exception-common")
SOURCES = JAR[:-4] + "-sources.jar"
COMMON_SOURCES = COMMON[:-4] + "-sources.jar"
DIGESTS = {
    COMMON_SOURCES: "dd1541b83d88a284fedf2db38d81b27ad43340a8c890b7414d63c81ec6a7e5b8",
    COMMON: "1cad0fb4dfa01755a014331b5ed199281d2c3fab5aca5c9d7abd0b41d0ec3f7b",
    AAR: "40b52770a339af3bf8c02d8a9808c89b5f0e0e56eca39c10dc76c01b90f32306",
    JAR: "5b96aaa5f191dedbef72fb0c38f1a2b01807920afc0d92a75a2acd6e0cc7703c",
    SOURCES: "8275af16bcb006e3547edb18f1eda54875a4d749409290d9d0e97fed013e3be9",
}
ABIS = {"arm64-v8a": 183, "x86_64": 62}
LIBS = ("avcodec", "avdevice", "avfilter", "avformat", "avutil", "c++_shared",
        "ffmpegkit", "ffmpegkit_abidetect", "swresample", "swscale")
NATIVE = {'lib/'+abi+'/lib'+lib+'.so' for abi in ABIS for lib in LIBS}


def digest(path):
    h = hashlib.sha256()
    with path.open("rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def dependency(item):
    CACHE.mkdir(parents=True, exist_ok=True)
    dst = CACHE / Path(item).name
    if dst.is_file() and digest(dst) == DIGESTS[item]:
        return dst
    print("Downloading", dst.name, "from Maven Central", flush=True)
    with tempfile.NamedTemporaryFile(dir=CACHE, delete=False) as f:
        temp = Path(f.name)
    try:
        with urlopen(MAVEN + item, timeout=120) as src, temp.open("wb") as out:
            shutil.copyfileobj(src, out)
        if digest(temp) != DIGESTS[item]:
            raise ValueError("Unexpected checksum for " + dst.name)
        os.replace(temp, dst)
    finally:
        if temp.exists():
            temp.unlink()
    return dst


def verify_elf(data, abi):
    if data[:6] != b"\x7fELF\x02\x01" or struct.unpack_from("<H", data, 18)[0] != ABIS[abi]:
        raise ValueError("Wrong ELF type for " + abi)
    start = struct.unpack_from("<Q", data, 32)[0]
    size, count = struct.unpack_from("<HH", data, 54)
    loads = [start + size*i for i in range(count) if struct.unpack_from("<I", data, start+size*i)[0] == 1]
    if not loads or any(struct.unpack_from("<Q", data, i + 48)[0] < 16384 for i in loads):
        raise ValueError("Native segments must support 16 KiB pages")


def notices(aar):
    lines = [
        "轻转 · 第三方开源组件",
        "FFmpegKit Full 8.1.9 (dev.ffmpegkit-maintained), FFmpeg and external libraries.",
        "FFmpegKit and FFmpeg use the GNU Lesser General Public License v3.0.",
        "Upstream build tools and source references for this Android distribution",
        "https://github.com/ffmpegkit-maintained/ffmpeg/tree/v8.1.9-lts-android",
        "https://ffmpeg.org/",
        "The shared libraries are unmodified. Individual license notices follow.",
        "Native source archives are available alongside the APK at",
        "https://github.com/nacho-shiro/Qingzhuan/releases",
        (ROOT / "docs/FFmpegKit-NOTICES.txt").read_text(encoding="utf8"),
        "Smart Exception Java 0.2.1 (BSD 3-Clause)",
        "https://github.com/tanersener/smart-exception",
    ]
    with ZipFile(dependency(SOURCES)) as src:
        java = src.read("com/arthenica/smartexception/java/Exceptions.java").decode("utf8")
        if "BSD 3-Clause" not in java or "*/" not in java:
            raise ValueError("Missing Smart Exception notice")
        lines.append(java.split("*/", 1)[0] + "*/")
    for name in sorted(aar.namelist()):
        if name.startswith("res/raw/license") and name.endswith(".txt"):
            lines.extend(["\n" + Path(name).name, aar.read(name).decode("utf8", errors="replace")])
    text = "\n".join(lines)
    if "GNU LESSER GENERAL PUBLIC LICENSE" not in text or "GNU GENERAL PUBLIC LICENSE" not in text:
        raise ValueError("Missing library notices")
    return text.encode("utf8")


def prepare(work, base):
    with ZipFile(dependency(AAR)) as aar, ZipFile(base, "a", compression=ZIP_DEFLATED, compresslevel=5) as apk:
        if any(n.startswith("lib/") for n in apk.namelist()):
            raise ValueError("Expected the fresh aapt2 base APK")
        (work / "ffmpeg-kit.jar").write_bytes(aar.read("classes.jar"))
        shutil.copyfile(dependency(JAR), work / "smart-exception.jar")
        shutil.copyfile(dependency(COMMON), work / "smart-exception-common.jar")
        apk.writestr("assets/media-notices.txt", notices(aar))
        for path in sorted(NATIVE):
            blob = aar.read("jni/" + path[4:])
            verify_elf(blob, path.split("/")[1])
            apk.writestr(path, blob)
    print("Media runtime OK (ARM64, x86_64, 16 KiB)")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--work", required=True, type=Path)
    args = parser.parse_args()
    prepare(args.work, args.work / "base.apk")
