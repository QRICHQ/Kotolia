"""Opt-in sustained local ASR and speaker matching on two synthetic voices.

Requires ffmpeg and the a1–4, j1–4 English/Japanese AIFF fixtures used by
two_voice_quality or their local macOS voices. No separation, translation,
downloads or user media.
"""
from array import array
import argparse
from contextlib import closing
import json
import os
from pathlib import Path
import selectors
import sqlite3
import subprocess
import sys
import tempfile
import time

from two_voice_quality import BUILD, RATE, TEXT, clean, distance, synthesize, waveform


SLOT_MS = 5000


def render(folder, path, seconds):
    clips = {}
    for key in ("a", "j"):
        for i in range(4):
            values = waveform(folder / f"{key}{i + 1}.aiff")
            sound = [j for j, x in enumerate(values) if abs(x) >= .01]
            clips[(key, i)] = values, sound[0] // 16, sound[-1] // 16
    schedule = []
    command = ["ffmpeg", "-v", "error", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-",
               "-c:a", "aac", "-threads", "1", "-movflags", "+faststart", path]
    with subprocess.Popen(command, stdin=subprocess.PIPE) as encoder:
        # Stream one slot at a time. Rotating the leading voice every window
        # makes local speaker-index reuse visible even with regular turn-taking.
        for slot in range(seconds // 5):
            window, pos = divmod(slot, 6)
            key = "aj"[(window + pos) % 2]
            line = (pos // 2 + (window if key == "a" else window // 4)) % 4
            values, begin, end = clips[(key, line)]
            offset = 200 + (slot * 37) % 250
            cue = slot * SLOT_MS + offset
            silence = array("f", [0]) * (5 * RATE)
            start = offset * 16
            silence[start:start + len(values)] = values
            encoder.stdin.write(silence.tobytes())
            schedule.append((key, line, cue + begin, cue + end))
        encoder.stdin.write(bytes((seconds % 5) * RATE * 4))
        encoder.stdin.close()
        if encoder.wait():
            raise RuntimeError("Unable to render fixture")
    return schedule


def read_only(root):
    uri = (root / "kotolia.sqlite").resolve().as_uri() + "?mode=ro"
    return closing(sqlite3.connect(uri, uri=True, timeout=5))


def checkpoint(root):
    with read_only(root) as db:
        return db.execute("SELECT processed_until_ms, (SELECT count(*) FROM transcript_utterances), "
                          "(SELECT count(*) FROM speakers) FROM transcription_runs").fetchone()


def recognize(command, root, request):
    """Read stdout incrementally and capture peak RSS from this CLI process only."""
    start = time.monotonic()
    output = bytearray()
    with subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.PIPE) as worker:
        print(f"ASR process {worker.pid}", flush=True)
        worker.stdin.write(json.dumps(request).encode() + b"\n")
        worker.stdin.close()
        with selectors.DefaultSelector() as selector:
            selector.register(worker.stdout, selectors.EVENT_READ)
            while True:
                if selector.select(timeout=30):
                    chunk = os.read(worker.stdout.fileno(), 65536)
                    if not chunk:
                        break
                    output.extend(chunk)
                else:
                    point = checkpoint(root)
                    if point:
                        print(f"Processed {point[0] / 1000:.1f}s, {point[1]} cues, {point[2]} labels", flush=True)
        _, status, usage = os.wait4(worker.pid, 0)
        worker.returncode = os.waitstatus_to_exitcode(status)
        if worker.returncode:
            raise RuntimeError("ASR worker failed")
    elapsed = time.monotonic() - start
    # Darwin reports bytes, Linux uses KiB.
    peak = usage.ru_maxrss / (1024 ** 2 if sys.platform == "darwin" else 1024)
    return json.loads(output), dict(wallSeconds=round(elapsed, 2), peakMiB=round(peak, 1))


def score(schedule, rows, anchor=0, labels=None):
    slots = [[] for _ in schedule]
    outside = 0
    for row in rows:
        index = (row["start"] + row["end"] - 2 * anchor) // (2 * SLOT_MS)
        if 0 <= index < len(slots):
            slots[index].append(row)
        else:
            outside += 1
    misses = duplicates = errors = chars = unknown = switched = split_slots = 0
    lag = []
    if labels is None:
        labels = {}
    for (key, line, start, end), cues in zip(schedule, slots):
        misses += not cues
        # Several utterances have two sentences separated by a natural
        # pause. Count and score their ordered fragments as one scheduled
        # turn, rejecting repeated or overlapping intervals independently.
        if cues:
            split_slots += len(cues) > 1
            lag.append(max(abs(cues[0]["start"] - start), abs(cues[-1]["end"] - end)))
        duplicates += sum(a["end"] > b["start"] or clean(a["text"]) == clean(b["text"])
                          for a, b in zip(cues, cues[1:]))
        expected = clean(TEXT[key][line])
        errors += distance(expected, clean("".join(c["text"] for c in cues)))
        chars += len(expected)
        for cue in cues:
            who = cue.get("speaker")
            if not who:
                unknown += 1
            elif labels.setdefault(key, who) != who:
                switched += 1
    return dict(expectedTurns=len(slots), cues=len(rows), splitTurns=split_slots, missing=misses,
                duplicateSegments=duplicates, outside=outside,
                unknown=unknown, switched=switched, distinct=len(set(labels.values())),
                maxEdgeErrorMs=max(lag, default=None), cer=round(100 * errors / chars, 2))


def seek_checks(command, request, schedule, seconds, manual):
    def call(**params):
        data = subprocess.check_output(command, text=True, input=json.dumps(params), timeout=120)
        result = json.loads(data)
        if "error" in result:
            raise RuntimeError(result.get("errorCode", "Seek failed"))
        return result

    last = seconds // 30 - 1
    # Start from 90 minutes if available and jump back and forth across
    # the hour boundary before revisiting two cached windows.
    order = list(dict.fromkeys(i for i in [min(180, last), 119, 120, 0, last, 1] if i <= last))
    labels, saved = {}, {}
    active = None
    for index in order + [order[0], order[1]]:
        anchor = index * 30000
        args = dict(request, op="watch", anchor=anchor, windowEnd=anchor + 30000,
                    windowCount=(seconds + 29) // 30, vodKey="dense", session="dense-watch")
        cached = call(**args)["cached"]
        assert cached == (index in saved), "Incorrect seek cache state"
        track = call(op="studio", id=args["id"])
        if active is None:
            active = track["run"]
        assert active != manual and track["run"] == active, "Seek switched transcription version"
        rows = [r for r in track["rows"] if anchor <= r["start"] < anchor + 30000]
        ids = [r["id"] for r in rows]
        assert saved.setdefault(index, ids) == ids, "Cache hit replaced source rows"
        metrics = score(schedule[index * 6:index * 6 + 6], rows, anchor, labels)
        assert metrics["missing"] == metrics["outside"] == metrics["duplicateSegments"] == 0, metrics
        assert metrics["unknown"] == metrics["switched"] == 0 and metrics["distinct"] == 2, metrics
    assert len(track["rows"]) == sum(map(len, saved.values())), "Unexpected extra playback rows"
    return dict(anchorsSec=[i * 30 for i in order], cacheHits=2, rows=len(track["rows"]))


def run(args, root):
    (root / "models").symlink_to(args.models.resolve(strict=True), target_is_directory=True)
    (root / "media").mkdir()
    folder = args.fixtures
    if folder is None:
        folder = root / "voices"
        synthesize(folder, keys=("a", "j"))
    schedule = render(folder, root / "media/dense.mp4", args.seconds)
    command = [args.cli, root]
    print(f"Starting {args.seconds}s with {len(schedule)} scheduled turns", flush=True)
    media = json.loads(subprocess.check_output(command, text=True, input=json.dumps(
        dict(op="add", path="media/dense.mp4", title="Synthetic voices"))))
    request = dict(op="asr", id=media["id"], model="sensevoice-small-int8", language="auto",
                   speakers=True, separate=False)
    track, stats = recognize(command, root, request)
    if "error" in track:
        raise RuntimeError(track.get("errorCode", "ASR failed"))
    point = checkpoint(root)
    assert point is not None
    with read_only(root) as db:
        profiles = db.execute("SELECT count(*) FROM native_voiceprints").fetchone()[0]
    stats.update(score(schedule, track["rows"]), duration=args.seconds, throughMs=point[0],
                 labels=point[2], profiles=profiles)
    print(json.dumps(stats, sort_keys=True), flush=True)
    if args.output:
        args.output.write_text(json.dumps(stats, indent=2) + "\n")
    assert track["runs"][0]["status"] == "done"
    assert abs(point[0] - args.seconds * 1000) <= 100, "Incomplete timeline"
    assert point[1] == stats["cues"], "Cue count changed after persistence"
    assert stats["missing"] == stats["duplicateSegments"] == stats["outside"] == 0, "Lost or repeated turns"
    assert stats["switched"] == stats["unknown"] == 0, "Unexpected speaker drift"
    assert point[2] == profiles == stats["distinct"] == 2, "Expected exactly two stable profiles"
    if args.seek:
        stats["playback"] = seek_checks(command, request, schedule, args.seconds, track["run"])
        print(json.dumps(stats["playback"]), flush=True)
        if args.output:
            args.output.write_text(json.dumps(stats, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("models", type=Path)
    parser.add_argument("fixtures", type=Path, nargs="?", help="Existing a1–4 and j1–4 AIFF files")
    parser.add_argument("--seconds", type=int, default=3660)
    parser.add_argument("--cli", type=Path, default=BUILD / "host/core/kotolia_cli")
    parser.add_argument("--output", type=Path, help="Write summary metrics only")
    parser.add_argument("--seek", action="store_true", help="Revisit nonsequential playback windows after timing ASR")
    options = parser.parse_args()
    if options.seconds < 60 or sys.byteorder != "little":
        parser.error("Use a little-endian host and at least 60 seconds of audio")
    with tempfile.TemporaryDirectory(dir=BUILD) as folder:
        run(options, Path(folder))
