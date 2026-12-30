"""Bundle verified upstream sources separately from the application and its APK."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import tempfile
import time
from urllib.request import urlopen
from zipfile import ZipFile, ZipInfo

from media_deps import AAR, COMMON_SOURCES, ROOT, SOURCES, dependency, digest, notices

INDEX = ROOT / "scripts/media-sources.json"


def records():
    items = json.loads(INDEX.read_text(encoding="utf8"))
    if len({entry["filename"] for entry in items}) != len(items):
        raise ValueError("Duplicate source archive")
    for entry in items:
        if not (re.fullmatch(r"[\w.-]+\.tar\.gz", entry["filename"]) and
                re.fullmatch(r"https://codeload\.github\.com/[\w./-]+", entry["archive"]) and
                re.fullmatch("[0-9a-f]{64}", entry["sha256"]) and entry["bytes"] > 0):
            raise ValueError("Unexpected source manifest entry")
    return items


def verified(path, entry):
    return path.is_file() and path.stat().st_size == entry["bytes"] and digest(path) == entry["sha256"]


def obtain(entry, cache):
    dest = cache / entry["filename"]
    if verified(dest, entry):
        return dest
    if dest.exists():
        raise ValueError("Cached archive failed verification: " + dest.name)
    print("Downloading", dest.name, flush=True)
    for attempt in range(4):
        with tempfile.NamedTemporaryFile(dir=cache, delete=False) as tmp:
            path = Path(tmp.name)
        try:
            with urlopen(entry["archive"], timeout=150) as response, path.open("wb") as out:
                shutil.copyfileobj(response, out)
            if not verified(path, entry):
                raise ValueError("Unexpected archive checksum: " + dest.name)
            os.replace(path, dest)
            return dest
        except OSError:
            if attempt == 3:
                raise
            time.sleep(2 ** attempt)
        finally:
            path.unlink(missing_ok=True)


def package(cache, output):
    cache.mkdir(exist_ok=True, parents=True)
    output.parent.mkdir(exist_ok=True, parents=True)
    items = records()
    archives = [obtain(entry, cache) for entry in items]
    archives += [dependency(SOURCES), dependency(COMMON_SOURCES)]
    with ZipFile(dependency(AAR)) as aar:
        entries = {
            "README.md": (ROOT / "docs/media-runtime.md").read_bytes(),
            "media-sources.json": INDEX.read_bytes(),
            "media_deps.py": (ROOT / "scripts/media_deps.py").read_bytes(),
            "media-notices.txt": notices(aar),
        }
    for path in archives:
        entries["sources/" + path.name] = path
    checks = []
    with tempfile.NamedTemporaryFile(dir=output.parent, delete=False) as tmp:
        path = Path(tmp.name)
    try:
        with ZipFile(path, "w") as bundle:
            for name, source in sorted(entries.items()):
                data = source if isinstance(source, bytes) else source.read_bytes()
                checks.append(hashlib.sha256(data).hexdigest() + "  " + name + "\n")
                bundle.writestr(ZipInfo(name), data)
            bundle.writestr(ZipInfo("SHA256SUMS.txt"), "".join(checks).encode("ascii"))
        with ZipFile(path) as bundle:
            if bundle.testzip() or set(bundle.namelist()) != set(entries) | {"SHA256SUMS.txt"}:
                raise ValueError("Bad media source archive")
            for entry in items:
                if hashlib.sha256(bundle.read("sources/" + entry["filename"])).hexdigest() != entry["sha256"]:
                    raise ValueError("Archive mismatch: " + entry["filename"])
        os.replace(path, output)
    finally:
        path.unlink(missing_ok=True)
    print("Verified", len(archives), "source archives in", output.name)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--cache", type=Path, default=ROOT / ".tools/media-sources")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    package(args.cache.resolve(), args.output.resolve())
