"""Generate the existing artifacts/online schema from AGP's actual APK metadata."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil

assert os.environ['GITHUB_REPOSITORY'] == 'johnnie-code/Mobile-Harness', 'Wrong release repository'
output = Path('app/build/outputs/apk/online/debug')
metadata = json.loads((output / 'output-metadata.json').read_text())
assert metadata['applicationId'] == 'com.jarves.mh'
assert len(metadata['elements']) == 1
element = metadata['elements'][0]
version = element['versionName']
assert re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+', version), 'Unsafe version tag'
assert isinstance(element['versionCode'], int) and element['versionCode'] > 0
source = output / element['outputFile']
release = Path('release')
release.mkdir(exist_ok=True)
apk = release / 'mobile-harness-online.apk'
shutil.copyfile(source, apk)
manifest = {
    'versionName': version,
    'versionCode': element['versionCode'],
    'notes': 'A new Kage update is ready. Android will ask you to confirm installation.',
    'artifacts': {'online': {
        'url': f'https://github.com/johnnie-code/Mobile-Harness/releases/download/v{version}/{apk.name}',
        'sizeBytes': apk.stat().st_size,
        'sha256': hashlib.file_digest(apk.open('rb'), 'sha256').hexdigest(),
        'minSdk': 28,
    }},
}
(release / 'mobile-harness-update.json').write_text(json.dumps(manifest, indent=2) + '\n')
