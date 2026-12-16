"""Compare mixed and separated offline subtitles for a known two-voice overlap."""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
import tempfile


cli = Path(__file__).resolve().parents[1] / 'build/host/core/kotolia_cli'


def check(models, sample, at):
    with tempfile.TemporaryDirectory() as sandbox:
        root = Path(sandbox)
        (root / 'models').symlink_to(models.resolve(strict=True), target_is_directory=True)
        (root / 'media').mkdir()
        shutil.copyfile(sample, root / 'media/sample.mp4')

        def call(op, **args):
            raw = subprocess.check_output([cli, root], input=json.dumps(dict(op=op, **args)).encode())
            data = json.loads(raw)
            assert 'error' not in data, data
            return data

        key = call('add', path='media/sample.mp4', title=sample.name)['id']
        args = dict(id=key, language='auto', model='sensevoice-small-int8')
        mixed = call('asr', speakers=True, **args)
        split = call('asr', overlapOnly=True, pipeline=True, **args)
        assert mixed['run'] != split['run']
        assert call('asr', overlapOnly=True, **args)['run'] == split['run']

        def active(track):
            return [r for r in track['rows'] if r['start'] <= at < r['end'] and r['overlap']]

        def solo(track):
            return [(r['start'], r['end'], r['text']) for r in track['rows'] if not r['overlap']]

        assert solo(mixed) == solo(split)
        assert len(active(mixed)) == 1, mixed['rows']
        pair = active(split)
        assert len(pair) == 2, split['rows']
        assert all(not r['speaker'] for r in split['rows'])
        for field in ('id', 'text'):
            assert all(row[field] for row in pair) and pair[0][field] != pair[1][field], pair
        if sample.stem in ('Station-EN-ZH', 'Station-EN-JA'):
            expected = {'<|en|>', '<|' + sample.stem[-2:].lower() + '|>'}
            assert {row['lang'] for row in pair} == expected, pair
        for field in ('start', 'end'):
            assert pair[0][field] == pair[1][field] == active(mixed)[0][field]
        translated = call('translate', id=key, run=split['run'], model='hy-mt3-1.8b-q4_k_m')
        assert [r['id'] for r in active(translated)] == [r['id'] for r in pair]
        assert all(r['translation'] for r in active(translated))
        print(sample.name, [(r['speaker'], r['text'], r['translation']) for r in active(translated)], flush=True)


def check_playback(models, sample, at):
    """Feed an actual file as a single VOD window starting 30 seconds into a stream."""
    with tempfile.TemporaryDirectory() as sandbox:
        root = Path(sandbox)
        (root / 'models').symlink_to(models.resolve(strict=True), target_is_directory=True)
        fragment = root / 'fragment.mp4'
        subprocess.run(['ffmpeg', '-v', 'error', '-i', sample, '-map', '0:a:0', '-c:a', 'copy',
                        '-movflags', '+faststart', fragment], check=True)

        def call(op, **args):
            cmd = [cli, root] + ([fragment] if op == 'listen' else [])
            result = json.loads(subprocess.check_output(cmd, input=json.dumps(dict(op=op, **args)).encode(),
                                                        timeout=180))
            assert 'error' not in result, result
            return result

        key = call('add', title='Test', url='https://example.org/two-speakers.mp4')['id']
        args = dict(id=key, model='sensevoice-small-int8', session='fixture', format='mp4',
                    language='auto', vodKey='paired-vod', anchor=30000, windowCount=2)
        assert not call('listen', overlapOnly=True, **args)['cached']
        split = call('studio', id=key)
        pair = [r for r in split['rows'] if r['start'] <= at + 30000 < r['end']]
        assert len(pair) == 2 and len({r['id'] for r in pair}) == 2, pair
        assert all(r['overlap'] for r in pair)
        assert all(not r['speaker'] for r in split['rows'])
        assert call('voiceprintUsage')['vectorBytes'] == 0
        assert call('listen', overlapOnly=True, **args)['cached']
        assert not call('listen', speakers=True, separate=False, **args)['cached']
        mixed = call('studio', id=key)
        assert mixed['run'] != split['run']
        assert len([r for r in mixed['rows'] if r['start'] <= at + 30000 < r['end']]) == 1
        assert call('listen', overlapOnly=True, **args)['cached']
        restored = call('studio', id=key)
        assert restored['run'] == split['run'] and restored['rows'] == split['rows']
        print(sample.name, 'VOD timestamps, anonymous pair and cache isolation passed', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('models', type=Path, help='Directory containing installed model subdirectories')
    parser.add_argument('samples', type=Path, nargs='+')
    parser.add_argument('--at', type=int, required=True, help='Known overlap time in milliseconds')
    parser.add_argument('--playback', action='store_true', help='Check VOD window offsets and cache isolation')
    options = parser.parse_args()
    for video in options.samples:
        (check_playback if options.playback else check)(options.models, video, options.at)
