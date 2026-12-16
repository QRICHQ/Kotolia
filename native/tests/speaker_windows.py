"""Exercise manual resume and out-of-order playback with real local voice models.

Pass two clean, distinct 2-4 second mono utterances. Use --seconds 7200 to
exercise an actual two-hour AAC stream with a sparse middle section. Inputs
and weights stay local. The test only terminates its own isolated CLI worker.
Use --private-voices to exercise the backup-excluded storage contract.
"""
import argparse
import json
import sqlite3
import subprocess
import tempfile
import time
from pathlib import Path


def fixture(path, clips, seconds):
    def mono(clip):
        return subprocess.check_output([
            "ffmpeg", "-v", "error", "-i", clip, "-t", "4.2", "-ac", "1", "-ar", "16000",
            "-f", "s16le", "-",
        ])

    source = [mono(clip) for clip in clips]
    # Reverse the order after the first window. Keep a long silence before
    # the last exchange, then introduce the original voices again.
    schedule = [(2, 0), (9, 1), (16, 0), (23, 1), (32, 1), (39, 0), (46, 1), (53, 0),
                (seconds - 11, 0), (seconds - 5, 1)]
    raw = path.with_suffix(".pcm")
    with raw.open("wb") as f:
        f.truncate(seconds * 32000)
        for at, speaker in schedule:
            f.seek(at * 32000)
            f.write(source[speaker])
    subprocess.run([
        "ffmpeg", "-v", "error", "-f", "s16le", "-ar", "16000", "-ac", "1", "-i", raw,
        "-c:a", "aac", "-threads", "1", "-movflags", "+faststart", path,
    ], check=True)
    return schedule


def run(args, root):
    (root / "models").symlink_to(args.models.resolve(strict=True), target_is_directory=True)
    if args.private_voices:
        (root / "voices").mkdir()
    (root / "media").mkdir()
    schedule = fixture(root / "media" / "speech.mp4", [args.first, args.second], args.seconds)
    command = [args.cli, root]

    def call(op, **opts):
        request = json.dumps({"op": op, "privateVoicesReady": args.private_voices, **opts})
        value = json.loads(subprocess.check_output(command, input=request, text=True, timeout=600))
        assert "error" not in value, value
        return value

    def read(sql, *values, voices=False):
        path = (root / "kotolia.sqlite").as_uri() + "?mode=ro"
        with sqlite3.connect(path, uri=True) as con:
            if voices and args.private_voices:
                private = (root / "voices/voiceprints.sqlite").as_uri() + "?mode=ro"
                con.execute("ATTACH DATABASE ? AS voices", (private,))
            return con.execute(sql, values).fetchall()

    def saved(run):
        table = "voices.private_voiceprints" if args.private_voices else "main.native_voiceprints"
        return read(f"SELECT v.ordinal,v.samples,v.weight FROM {table} v "
                    "JOIN main.speakers s ON s.id=v.speaker_id WHERE s.run_id=? ORDER BY v.ordinal",
                    run, voices=True)

    def verify(track):
        labels = {}
        for at, speaker in schedule:
            found = {r["speaker"] for r in track["rows"] if at * 1000 - 500 < r["start"] < at * 1000 + 4000}
            assert len(found) == 1 and "" not in found, (at, found)
            label = found.pop()
            assert labels.setdefault(speaker, label) == label, (at, label, labels)
        assert len(set(labels.values())) == 2
        cues = [(r["start"], r["end"], r["text"]) for r in track["rows"]]
        assert len(cues) == len(set(cues)), "Repeated source cues"
        assert len(saved(track["run"])) == 2

    key = call("add", path="media/speech.mp4", title="Window test")
    opts = dict(id=key["id"], model="sensevoice-small-int8", speakers=True, language="auto")
    with subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True) as proc:
        proc.stdin.write(json.dumps(dict(op="asr", privateVoicesReady=args.private_voices, **opts)) + "\n")
        proc.stdin.flush()
        deadline = time.monotonic() + 180
        while time.monotonic() < deadline:
            checkpoint = read("SELECT id,processed_until_ms FROM transcription_runs "
                              "WHERE status='partial' AND processed_until_ms>0")
            if checkpoint:
                proc.terminate()
                proc.wait(timeout=10)
                break
            assert proc.poll() is None, "Worker exited before a checkpoint"
            time.sleep(0.02)
        else:
            proc.kill()
            raise AssertionError("Missing first checkpoint")

    run, checkpoint = checkpoint[0]
    assert 28000 < checkpoint < 32000
    before = read("SELECT id FROM transcript_utterances WHERE run_id=? ORDER BY id", run)
    assert before and len(saved(run)) == 2
    track = call("asr", **opts)
    assert track["run"] == run and track["runs"][0]["status"] == "done"
    assert before == [(r["id"],) for r in track["rows"][:len(before)]]
    verify(track)
    after = saved(run)
    assert call("asr", **opts)["run"] == run and saved(run) == after
    print(f"Manual {args.seconds}s: resumed at {checkpoint}ms, late speakers preserved", flush=True)

    count = (args.seconds + 29) // 30
    watch = dict(**opts, vodKey="window-fixture", windowCount=count, session="window-test")
    # Long silent intervals are already covered by the manual run.
    for index in dict.fromkeys([count - 1, 1, 0, (args.seconds - 11) // 30]):
        window = dict(anchor=index * 30000, windowEnd=min(args.seconds * 1000, (index + 1) * 30000))
        assert not call("watch", **watch, **window)["cached"]
        viewed = call("studio", **key)
        records = saved(viewed["run"])
        assert call("watch", **watch, **window)["cached"] and saved(viewed["run"]) == records
    assert viewed["run"] != run
    verify(viewed)
    assert saved(run) == after, "Voice crossed run boundary"
    print("Playback: reverse seek order, cache hits and voice isolation passed", flush=True)
    if args.private_voices:
        assert not read("SELECT name FROM sqlite_master WHERE name LIKE '%speaker_vec_%' "
                        "OR name LIKE '%voiceprints%' OR name='native_embedding_spaces'")
        assert not read("SELECT id FROM transcription_runs WHERE engine_config_json LIKE '%privateVoicesReady%'")
        assert call("asr", privateVoicesReady=False, **opts)["run"] == run, "Storage changed a cache key"
        call("clearVoiceprints")
        assert not saved(run) and not saved(viewed["run"])
        for source in (track, viewed):
            assert call("studio", run=source["run"], **key)["rows"] == source["rows"]
        print("Private voices: backup isolation, unchanged cache keys and clear passed", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("models", type=Path)
    parser.add_argument("first", type=Path)
    parser.add_argument("second", type=Path)
    parser.add_argument("--seconds", type=int, default=75)
    parser.add_argument("--private-voices", action="store_true", help="Use a dedicated local voice database")
    parser.add_argument("--cli", type=Path, default=Path(__file__).resolve().parents[1] / "build/host/core/kotolia_cli")
    options = parser.parse_args()
    if options.seconds < 72:
        parser.error("--seconds must be at least 72")
    with tempfile.TemporaryDirectory() as directory:
        run(options, Path(directory))
