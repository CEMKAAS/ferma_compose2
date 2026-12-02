"""Summarize observed samples without treating sampled maxima as true peaks."""
import argparse
import json
import pathlib
import re
import statistics


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('directory', type=pathlib.Path)
    args = parser.parse_args()
    directory = args.directory
    events = []
    outputs = []
    for line in (directory / 'logcat.txt').read_text(encoding='utf-8', errors='replace').splitlines():
        if 'I FermaStage2:' not in line:
            continue
        if 'STAGE2_OUTPUT' in line:
            match = re.search(r'json=(true|false) text=(.*)$', line)
            if match:
                outputs.append({'json': match[1] == 'true', 'text': json.loads(match[2])})
        elif 'STAGE2 environment=' in line:
            event = {'raw': line}
            bracket_fields = dict(re.findall(r'(\w+)=\[([^\]]*)\]', line))
            event.update(bracket_fields)
            flat = re.sub(r'\w+=\[[^\]]*\]', '', line)
            phase = bracket_fields.get('phase', '')
            for key, value in re.findall(r'(\w+)=([^\s\]]+)', flat + ' ' + phase):
                try:
                    event[key] = float(value) if '.' in value else int(value)
                except ValueError:
                    event[key] = value
            events.append(event)
    samples = []
    times = []
    for line in (directory / 'resources.jsonl').read_text(encoding='utf-8').splitlines():
        item = json.loads(line)
        times.append(item['unix'])
        pss = re.search(r'TOTAL PSS:\s*(\d+)', item.get('meminfo', {}).get('stdout', ''))
        rss = re.search(r'VmRSS:\s*(\d+)', item.get('status', {}).get('stdout', ''))
        samples.append({'unix': item['unix'], 'pid': item['pid'],
                        'pssKiB': int(pss[1]) if pss else None,
                        'rssKiB': int(rss[1]) if rss else None})
    intervals = [b-a for a, b in zip(times, times[1:])]
    summary = {'environment': 'x86_64 Emulator',
               'result': json.loads((directory / 'result.json').read_text()),
               'events': events, 'outputs': outputs, 'resourceSampleCount': len(samples),
               'samplesWithPss': sum(x['pssKiB'] is not None for x in samples),
               'sampleIntervalMedianSeconds': statistics.median(intervals) if intervals else None,
               'sampleIntervalMaxSeconds': max(intervals, default=None),
               'maxSampledPssKiB': max((x['pssKiB'] for x in samples if x['pssKiB'] is not None), default=None),
               'maxSampledRssKiB': max((x['rssKiB'] for x in samples if x['rssKiB'] is not None), default=None),
               'caveats': ['Sampled maxima are not proven peaks.', 'No physical smartphone qualification.',
                           'No 16-KiB runtime qualification; page size recorded in environment.json.',
                           'OS page cache uncontrolled; load is independent from generation.']}
    (directory / 'summary.json').write_text(json.dumps(summary, indent=2, ensure_ascii=False), encoding='utf-8')
    print(json.dumps({k: v for k, v in summary.items() if k not in ('events', 'outputs')}, indent=2))


if __name__ == '__main__':
    main()
