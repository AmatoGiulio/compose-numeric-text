"""Run the installed sample's repeatable workload; save raw process/frame metrics.

Example: python tools/benchmark.py --serial emulator-5554 --duration 60 --counts 1 8
The device's actual display rate is recorded. This does not simulate 90/120 Hz.
"""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--package', default='dev.numerictext.sample.benchmark', help='Installed benchmark or debug sample application id')
    parser.add_argument('--duration', type=int, default=60, help='Measurement seconds, 1 through 600 (default: 60)')
    parser.add_argument('--counts', type=int, nargs='+', default=[1, 8], choices=range(1, 33))
    parser.add_argument('--intervals', type=int, nargs='+', default=[0, 8, 16, 33, 80], choices=[0, 8, 16, 33, 80])
    parser.add_argument('--native', action='store_true', help='Stock Material3 comparison')
    parser.add_argument('--structural', action='store_true', help='Repeated format changes instead of fixed-format reversals')
    parser.add_argument('--output', type=Path, default=Path('sample/build/benchmark'))
    args = parser.parse_args()
    if not 1 <= args.duration <= 600:
        parser.error('--duration must be between 1 and 600 seconds')
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT', '')
    adb = shutil.which('adb') or str(Path(sdk) / 'platform-tools' / ('adb.exe' if os.name == 'nt' else 'adb'))

    def run(*command, check=True):
        return subprocess.run([adb, '-s', args.serial, *command], text=True, capture_output=True, check=check)

    package = args.package
    args.output.mkdir(parents=True, exist_ok=True)
    for count in args.counts:
        for interval in args.intervals:
            label = f'{"native" if args.native else "numeric"}-{count}texts-{interval}ms'
            if args.structural:
                label += '-structural'
            run('shell', 'am', 'force-stop', package)
            run('shell', 'am', 'start', '-W', '-n', package + '/dev.numerictext.sample.MainActivity',
                '--el', 'benchmark_interval_ms', str(interval), '--ei', 'benchmark_count', str(count),
                '--el', 'benchmark_duration_ms', str(args.duration * 1000),
                '--ez', 'benchmark_native', str(args.native).lower(),
                '--ez', 'benchmark_structural', str(args.structural).lower())
            deadline = time.monotonic() + args.duration + 45
            while time.monotonic() < deadline:
                result = run('shell', 'cat', '/sdcard/Android/data/' + package + '/files/benchmark.json', check=False)
                if result.returncode == 0:
                    metrics = json.loads(result.stdout)
                    metrics['revision'] = subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip()
                    metrics['working_tree_dirty'] = bool(subprocess.check_output(['git', 'status', '--porcelain'], text=True).strip())
                    (args.output / (label + '.json')).write_text(json.dumps(metrics, indent=2), encoding='utf-8')
                    memory = run('shell', 'dumpsys', 'meminfo', package).stdout
                    (args.output / (label + '-meminfo.txt')).write_text(memory, encoding='utf-8')
                    print(f'{label}: {metrics["frames"]} frames, p95={metrics["frame_total_p95_ms"]}ms, '
                          f'over-deadline={metrics["over_deadline"]}, '
                          f'allocated={metrics["art_delta"].get("art.gc.bytes-allocated", "unavailable")}', flush=True)
                    break
                if run('shell', 'pidof', package, check=False).returncode != 0:
                    raise RuntimeError(f'{label}: sample exited; inspect adb logcat -s AndroidRuntime:E')
                time.sleep(1)
            else:
                raise RuntimeError(f'{label}: no results; check the app for a crash or lost device')


if __name__ == '__main__':
    main()
