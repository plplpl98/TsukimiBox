import os
import sys
from pathlib import Path
from zipfile import BadZipFile, ZipFile

ROOT = Path(__file__).resolve().parent.parent
AAR = ROOT / "app" / "libs" / "libcore.aar"
EXECUTABLE_SO = ROOT / "app" / "executableSo"

ABIS = ["arm64-v8a", "armeabi-v7a"]
_override = os.getenv("TSUKIMIBOX_ABIS")
if _override and _override.strip():
    ABIS = [abi.strip() for abi in _override.replace(",", " ").replace(";", " ").split() if abi.strip()]
elif os.getenv("TSUKIMIBOX_ARM_ONLY") != "1":
    ABIS += ["x86_64", "x86"]


def verify():
    if not AAR.is_file():
        raise ValueError(f"{AAR} is missing; run `./run lib core` before packaging")
    with ZipFile(AAR) as aar:
        names = set(aar.namelist())
        for abi in ABIS:
            entry = f"jni/{abi}/libgojni.so"
            if entry not in names or aar.getinfo(entry).file_size == 0:
                raise ValueError(
                    f"{AAR.name} misses {entry}; the gomobile bind did not produce {abi}"
                )
    for abi in ABIS:
        library = EXECUTABLE_SO / abi / "libsingbox.so"
        if not library.is_file() or library.stat().st_size == 0:
            raise ValueError(f"{library} is missing; the sing-box core did not build for {abi}")
        print(f"{abi}: libgojni.so + libsingbox.so present")


if __name__ == "__main__":
    try:
        verify()
    except (BadZipFile, OSError, ValueError) as error:
        sys.exit(str(error))
