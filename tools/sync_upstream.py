#!/usr/bin/env python3
"""Vendor the unchanged engine, formatter and tests from the pinned original source."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import urllib.request

COMMIT = '292550abd90170b88fdc760471bce254ce777d20'
ROOT = Path(__file__).resolve().parents[1]
BASE = 'https://raw.githubusercontent.com/AmatoGiulio/react-native-numeric-text/' + COMMIT + '/'
FILES = {
    'main/TransitionLogic.kt': '42e82e9a17124f348d3c260e30010a2067e0dbad',
    'main/NumericTextTimeline.kt': 'a361c4964132a412352a07bfe2abeb139a2d8452',
    'main/NumericTextFormatter.kt': '0c16d7a4cd4ef07af147457d58c88a566ccbcabe',
    'test/TransitionLogicTest.kt': '1365499e7a6ce9502ab5b594397b9b69f24249b8',
    'test/BackwardsFrameTimeTest.kt': '56685929bc8b0e59678c02c73f04b123f5f1d091',
}

def digest(data):
    return hashlib.sha1(f'blob {len(data)}\0'.encode() + data).hexdigest()

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--from', dest='clone', type=Path, help='Use a local clone instead of the network')
    parser.add_argument('--check', action='store_true', help='Verify already vendored files only')
    args = parser.parse_args()
    pending = []
    for key, expected in FILES.items():
        scope, name = key.split('/')
        path = f'android/src/{scope}/java/com/numerictext/{name}'
        dest = ROOT / f'numeric-text/src/{scope}/kotlin/com/numerictext/{name}'
        if dest.exists() and digest(dest.read_bytes()) == expected:
            print(f'OK {key}')
            continue
        if args.check:
            raise SystemExit(f'Missing or modified: {key}')
        if args.clone:
            data = subprocess.check_output(['git', '-C', str(args.clone), 'show', f'{COMMIT}:{path}'])
        else:
            req = urllib.request.Request(BASE + path, headers={'User-Agent': 'compose-numeric-text-source-sync'})
            with urllib.request.urlopen(req, timeout=30) as response:
                data = response.read()
        if digest(data) != expected:
            raise SystemExit(f'Upstream integrity check failed: {key}')
        pending.append((dest, data))
    for dest, data in pending:
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(data)
        print(f'Vendored {dest.relative_to(ROOT)}')

if __name__ == '__main__':
    main()
