#!/usr/bin/env python3
"""Vendor pinned engine sources and apply the documented local patches."""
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

# Keep the original upstream blob hashes as the integrity references.
PATCHED_TEST = 'test/TransitionLogicTest.kt'
TEST_CLOCK_BEFORE = "    val engine = NumericRollEngine()\n    reset(engine, \"\\$1\")\n    target(engine, \"€1\", direction = 1, rasterId = 2)\n    advance(engine)\n\n    val samples = engine.samples().filter { it.key == \"P0\" }".encode('utf-8')
TEST_CLOCK_AFTER = "    var clock = 0L\n    val engine = NumericRollEngine().apply { clockNanos = { clock } }\n    reset(engine, \"\\$1\")\n    target(engine, \"€1\", direction = 1, rasterId = 2)\n\n    // Format changes intentionally delay the wave by 70 ms, plus the per-column\n    // phase delay. A simulated frame must advance both the clock and physics.\n    repeat(6) {\n      clock += 10_000_000L\n      advance(engine)\n    }\n    assertFalse(engine.samples().any { it.key == \"P0\" && it.ch == \"€\" })\n    repeat(10) {\n      clock += 10_000_000L\n      advance(engine)\n    }\n\n    val samples = engine.samples().filter { it.key == \"P0\" }".encode('utf-8')

PATCHES = {
    PATCHED_TEST: [(TEST_CLOCK_BEFORE, TEST_CLOCK_AFTER)],
    'main/NumericTextTimeline.kt': [
        (
            b'    blurLengthPx: Float,\n  ) {\n    lineHeightPx = max(1f, lineHeight)\n'
            b'    maxBlurLengthPx = max(0f, blurLengthPx)\n    durationScale',
            b'    blurLengthPx: Float,\n    immediate: Boolean = false,\n  ) {\n'
            b'    lineHeightPx = max(1f, lineHeight)\n'
            b'    maxBlurLengthPx = max(0f, blurLengthPx)\n    durationScale',
        ),
        (
            b'      val requestedDueNanos =\n'
            b'        eventNanos + formatOnsetNanos + digitLeadNanos + affixDelayNanos + waveDelayNanos',
            b'      val requestedDueNanos =\n'
            b'        if (immediate) eventNanos\n'
            b'        else eventNanos + formatOnsetNanos + digitLeadNanos + affixDelayNanos + waveDelayNanos',
        ),
    ],
}


def adapt(key, data):
    for before, after in PATCHES.get(key, ()):
        if data.count(before) != 1:
            raise SystemExit(f'Unexpected upstream bytes in {key}; review the local patch')
        data = data.replace(before, after, 1)
    return data

def matches(key, data, expected):
    for before, after in reversed(PATCHES.get(key, ())):
        if data.count(after) != 1:
            return False
        data = data.replace(after, before, 1)
    return digest(data) == expected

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
        # Git on Windows may check out text files with CRLF line endings.
        local = dest.read_bytes().replace(b'\r\n', b'\n') if dest.exists() else None
        if local is not None and matches(key, local, expected):
            print(f'OK {key}')
            continue
        if args.check:
            raise SystemExit(f'Missing or modified: {key}')
        if local is not None and digest(local) == expected:
            data = local
        elif args.clone:
            data = subprocess.check_output(['git', '-C', str(args.clone), 'show', f'{COMMIT}:{path}'])
        else:
            req = urllib.request.Request(BASE + path, headers={'User-Agent': 'compose-numeric-text-source-sync'})
            with urllib.request.urlopen(req, timeout=30) as response:
                data = response.read()
        if digest(data) != expected:
            raise SystemExit(f'Upstream integrity check failed: {key}')
        pending.append((dest, adapt(key, data)))
    for dest, data in pending:
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(data)
        print(f'Vendored {dest.relative_to(ROOT)}')

if __name__ == '__main__':
    main()
