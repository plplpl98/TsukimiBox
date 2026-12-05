import os
import sys
from pathlib import Path
from zipfile import BadZipFile, ZipFile

ABIS = ("arm64-v8a", "armeabi-v7a")
_override = os.getenv("TSUKIMIBOX_ABIS")
if _override and _override.strip():
    ABIS = tuple(abi.strip() for abi in _override.replace(",", " ").replace(";", " ").split() if abi.strip())
elif os.getenv("TSUKIMIBOX_ARM_ONLY") != "1":
    ABIS += ("x86_64", "x86")
LIBRARIES = ("libgojni.so", "libsingbox.so")


def verify(paths):
    seen = set()
    for path in paths:
        abi = next((abi for abi in ABIS if f"-{abi}" in path.stem
                    and (path.stem.endswith(f"-{abi}") or f"-{abi}-" in path.stem)), None)
        if abi is None and not path.stem.endswith("-universal"):
            raise ValueError(f"{path}: unknown APK architecture")
        if abi in seen:
            raise ValueError(f"{path}: duplicate APK architecture")
        seen.add(abi)
        with ZipFile(path) as apk:
            for target in (abi,) if abi else ABIS:
                for library in LIBRARIES:
                    entry = f"lib/{target}/{library}"
                    if entry not in apk.namelist() or apk.getinfo(entry).file_size == 0:
                        raise ValueError(f"{path}: missing or empty {entry}")
    missing = set(ABIS) - seen
    if missing:
        raise ValueError(f"Missing APK splits: {', '.join(sorted(missing))}")


if __name__ == "__main__":
    try:
        verify(map(Path, sys.argv[1:]))
    except (BadZipFile, ValueError, OSError) as error:
        sys.exit(str(error))
