"""Verify the application data in the source archive (no network, standard library only)."""
from hashlib import sha256
from pathlib import Path
import json

root = Path(__file__).resolve().parent
models = json.loads((root / 'MODEL_SOURCES.json').read_text(encoding='utf-8'))
base = root / 'app/src/main/assets'
for item in models:
    filename = base / item['asset']
    h = sha256()
    with filename.open('rb') as f:
        for block in iter(lambda: f.read(1024 * 1024), b''):
            h.update(block)
    if filename.stat().st_size != item['size'] or h.hexdigest() != item['sha256']:
        raise SystemExit('Model check failed: ' + item['asset'])
print(f'{len(models)} assets verified.')
