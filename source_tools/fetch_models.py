"""Fetch and verify the 22 unmodified upstream engine/model assets.

Used by the public GitHub Actions release workflow and by contributors who
clone a source-only checkout. Network is needed only for this step.
"""
import base64
import hashlib
import io
import json
import sys
import urllib.request
from pathlib import Path

import zstandard

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app" / "src" / "main" / "assets"
MANIFEST = ROOT / "MODEL_SOURCES.json"


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def download(url: str) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": "MangaDrift-Model-Fetch/1.0"})
    with urllib.request.urlopen(request, timeout=180) as response:
        data = response.read(150 * 1024 * 1024 + 1)
        if len(data) > 150 * 1024 * 1024:
            raise ValueError("upstream response is unexpectedly large")
        return data


def main() -> int:
    items = json.loads(MANIFEST.read_text(encoding="utf-8"))
    for item in items:
        target = ASSETS / item["asset"]
        target.parent.mkdir(parents=True, exist_ok=True)
        # bergamot.js is already tracked in Git; keeping it here also avoids
        # unauthenticated GitHub API rate limits on shared hosted runners.
        if target.exists():
            existing = target.read_bytes()
            if len(existing) == item["size"] and digest(existing) == item["sha256"]:
                print(f"already verified {item['asset']}")
                continue
        data = download(item["url"])

        if item.get("encoding") == "GitHub blob base64":
            encoded = "".join(json.loads(data)["content"].split())
            data = base64.b64decode(encoded, validate=True)
        elif item.get("compression") == "zstd":
            expected_download = item.get("downloadSha256")
            if expected_download and digest(data) != expected_download:
                raise ValueError(f"download hash mismatch: {item['asset']}")
            with zstandard.ZstdDecompressor().stream_reader(io.BytesIO(data)) as reader:
                data = reader.read(item["size"] + 1)

        if len(data) != item["size"] or digest(data) != item["sha256"]:
            raise ValueError(f"asset hash/size mismatch: {item['asset']}")
        target.write_bytes(data)
        print(f"verified {item['asset']} ({len(data):,} bytes)")
    print(f"{len(items)} upstream assets fetched and verified.")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:
        print(f"Model fetch failed: {exc}", file=sys.stderr)
        raise SystemExit(1)
