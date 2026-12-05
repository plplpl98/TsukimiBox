import subprocess
import sys
from pathlib import Path

DIGEST_MARKER = "certificate SHA-256 digest:"


def signer_digest(apksigner, apk):
    result = subprocess.run(
        [apksigner, "verify", "--verbose", "--print-certs", str(apk)],
        check=False,
        capture_output=True,
        text=True,
    )
    output = (result.stdout or "") + (result.stderr or "")
    if result.returncode != 0 or "Verifies" not in output:
        raise ValueError(f"{apk}: apksigner verification failed\n{output.strip()}")
    digests = []
    for line in output.splitlines():
        if DIGEST_MARKER not in line:
            continue
        digest = line.split(DIGEST_MARKER, 1)[1].strip().replace(":", "").lower()
        if len(digest) != 64 or any(c not in "0123456789abcdef" for c in digest):
            raise ValueError(f"{apk}: unparsable certificate digest: {line.strip()!r}")
        digests.append(digest)
    if len(digests) != 1:
        raise ValueError(f"{apk}: expected exactly one signer, found {len(digests)}")
    return digests[0]


def normalize(expected):
    digest = expected.replace(":", "").strip().lower()
    if len(digest) != 64 or any(c not in "0123456789abcdef" for c in digest):
        raise ValueError(
            "APK_SIGNING_CERT_SHA256 is not a 64 character SHA-256 fingerprint "
            f"(got {expected!r}); configure the repository variable."
        )
    return digest


if __name__ == "__main__":
    apksigner, expected_fingerprint, *apk_paths = sys.argv[1:]
    try:
        if not apk_paths:
            raise ValueError("no APKs to verify")
        expected = normalize(expected_fingerprint)
        for raw in apk_paths:
            apk = Path(raw)
            digest = signer_digest(apksigner, apk)
            if digest != expected:
                raise ValueError(
                    f"{apk}: signer {digest} does not match the approved certificate {expected}"
                )
            print(f"{apk.name}: signed with {digest[:16]}… (matches approved certificate)")
    except (OSError, ValueError) as error:
        sys.exit(str(error))
