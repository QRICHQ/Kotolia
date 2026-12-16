"""Opt-in two-voice benchmark using synthetic speech and locally pinned weights.

No network requests or app library changes.
"""
from array import array
import argparse
import hashlib
import json
import math
from pathlib import Path
import random
import statistics
import subprocess
import sys
import tempfile
import unicodedata


BUILD = Path(__file__).resolve().parents[1] / "build"
SAMPLES = 79872
RATE = 16000
TEXT = {
    "a": ["Good morning. What time does the next train leave?", "Where should we meet at the station?",
          "Wait, I left my blue bag on the bus!", "I found my bag. Thank you for your help."],
    "b": ["早上好，下一班火车九点半出发。", "我们在车站的南门见面吧。",
          "快看，公交车还在门口！", "太好了，我们现在去坐火车吧。"],
    "j": ["おはようございます。次の電車は九時半です。", "駅の南口で会いましょう。",
          "赤い傘を持ってきてください。", "それでは、また明日。"],
    "k": ["おはよう。次の電車は何時ですか。", "どこで待ち合わせますか。",
          "青いかばんを探しています。", "ありがとうございます。助かりました。"],
}


def synthesize(folder, keys=TEXT):
    """Create a fresh local comparison set on macOS. Never overwrite an earlier set."""
    folder.mkdir()
    listing = subprocess.check_output(["say", "-v", "?"], text=True)
    for key, name, locale, rate in [("a", "Eddy", "en_US", 150), ("b", "Tingting", "zh_CN", 175),
                                    ("j", "Kyoko", "ja_JP", 150), ("k", "Eddy", "ja_JP", 150)]:
        if key not in keys:
            continue
        match = next((line.split(locale)[0].strip() for line in listing.splitlines()
                      if locale in line and line.startswith(name)), None)
        if not match:
            raise ValueError(f"Missing local system voice {name} ({locale})")
        for line, text in enumerate(TEXT[key], 1):
            subprocess.run(["say", "-v", match, "-r", str(rate), "-o", folder / f"{key}{line}.aiff", text],
                           check=True)


def waveform(path):
    buf = subprocess.check_output(["ffmpeg", "-v", "error", "-threads", "1", "-i", path,
                                   "-ac", "1", "-ar", str(RATE), "-f", "f32le", "-"])
    samples = array("f", buf)
    peak = max(map(abs, samples), default=0)
    if not peak:
        raise ValueError(f"Empty speech in {path.name}. Check the installed voices and system speech access.")
    if len(samples) + 7200 > SAMPLES:
        raise ValueError(f"Clip must fit in the 4.542s target region: {path.name}")
    return array("f", (v * (.30 / peak) for v in samples))


def encode(path, audio):
    subprocess.run(["ffmpeg", "-v", "error", "-f", "f32le", "-ar", str(RATE), "-ac", "1",
                    "-i", "-", "-c:a", "aac", "-threads", "1", "-movflags", "+faststart", path],
                   input=audio.tobytes(), check=True)


def background(mix):
    """Reproducible chords and noise at 10 dB SNR, with no third voice."""
    rng = random.Random(732)
    bed = []
    for i in range(len(mix)):
        t = i / RATE
        hz = (220, 174.61, 196, 164.81)[int(t * 2) % 4]
        chord = sum(math.sin(2 * math.pi * hz * ratio * t) for ratio in (1, 1.5, 2))
        bed.append(chord * math.sin(math.pi * (t * 2 % 1)) + rng.uniform(-.5, .5))
    scale = math.sqrt(sum(x*x for x in mix) / (10 * sum(x*x for x in bed)))
    return array("f", (x * scale for x in bed))


def fixtures(root, source, lines, modes, noisy=False):
    raw = {f"{key}{i}": waveform(source / f"{key}{i}.aiff") for key in TEXT for i in range(1, 5)}
    digest = hashlib.sha256(b"".join(raw[k].tobytes() for k in sorted(raw))).hexdigest()
    cases = []
    for pair in ("aj", "ab", "kj"):
        for line in lines:
            target = [raw[f"{k}{line}"] for k in pair]
            refs = [raw[f"{k}{line % 4 + 1}"] for k in pair]
            ref_region = array("f", [0]) * (RATE * 12)
            for sample, offset in zip(refs, [RATE // 2, RATE * 6]):
                ref_region[offset:offset + len(sample)] = sample
            for db in [0, -12]:
                dry = []
                for j, (samples, start) in enumerate(zip(target, [1600, 7200])):
                    gain = 1 if j == 0 else 10 ** (db / 20)
                    track = array("f", [0]) * SAMPLES
                    track[start:start + len(samples)] = array("f", (x * gain for x in samples))
                    dry.append(track)
                mixed = array("f", (a + b for a, b in zip(*dry)))
                for mode in modes:
                    if mode == "solo" and db != 0:
                        continue
                    key = f"{mode}-{pair}-{line}-{abs(db)}"
                    path = root / "media" / key
                    if mode == "direct":
                        channels = dry[0] + dry[1]
                        if noisy:
                            channels.extend(background(mixed))
                        path.with_suffix(".f32").write_bytes(channels.tobytes())
                    elif mode == "solo":
                        encode(path.with_suffix(".mp4"), ref_region)
                    else:
                        encode(path.with_suffix(".mp4"), ref_region + mixed if mode == "known" else mixed)
                    cases.append((key, mode, pair, line, db))
    return digest, cases


def clean(text):
    return "".join(ch for ch in unicodedata.normalize("NFKC", text).casefold() if ch.isalnum())


def distance(a, b):
    prev = list(range(len(b) + 1))
    for i, left in enumerate(a):
        row = [i + 1]
        for j, right in enumerate(b):
            row.append(min(row[j] + 1, prev[j + 1] + 1, prev[j] + (left != right)))
        prev = row
    return prev[-1]


def measure(target, mode, result):
    # The scorer never sends a transcript to a logger or the report.
    if mode == "direct":
        hypotheses = list(map(clean, result.get("texts", ["", ""])))
        pair = result["accepted"]
        errors = [distance(a, b) for a, b in zip(target, hypotheses)]
    else:
        rows = [r for r in result["rows"] if mode != "known" or r["start"] >= 11500]
        grouped = {}
        for row in rows:
            who = row.get("speaker", "")
            grouped[who] = grouped.get(who, "") + clean(row["text"])
        pair = any(a["start"] == b["start"] and a["end"] == b["end"]
                   and a.get("speaker") != b.get("speaker")
                   for i, a in enumerate(rows) for b in rows[i + 1:])
        # No gold speaker IDs in a film. An absent speaker pays for every
        # missing character and every unassigned output pays insertions.
        hypotheses = list(grouped.values()) + ["", ""]
        choices = []
        for i, a in enumerate(hypotheses):
            for j, b in enumerate(hypotheses):
                if i == j:
                    continue
                extra = sum(len(h) for k, h in enumerate(hypotheses) if k not in (i, j))
                choices.append((distance(target[0], a) + extra, distance(target[1], b)))
        errors = min(choices, key=sum)
    return {
        "pair": int(pair),
        "errors": sum(errors),
        "chars": sum(map(len, target)),
        "secondErrors": errors[1],
        "secondChars": len(target[1]),
        **{k: v for k, v in result.items() if k not in ("rows", "texts")},
    }


def summary(rows):
    records = [record for _, record in rows]
    def total(key):
        return sum(r.get(key, 0) for r in records)

    # A first-track score also includes insertions left over from other
    # hypotheses. Keep them in the total rather than discarding bad clips.
    counts = {lang: [0, 0] for lang in ("en", "zh", "ja")}
    for pair, record in rows:
        for source, symbol in enumerate(pair):
            lang = {"a": "en", "b": "zh", "j": "ja", "k": "ja"}[symbol]
            for i, field in enumerate(("Errors", "Chars")):
                second = record["second" + field]
                counts[lang][i] += second if source else record[field.lower()] - second
    by_language = {lang: round(100 * e / n, 2) for lang, (e, n) in counts.items() if n}
    scores = [r["improvement"] for r in records if "improvement" in r]
    latency = [r["split"] for r in records if r["split"] > 0]
    return dict(n=len(records), pairs=total("pair"), attempts=total("attempts"),
                anonymousPairs=total("anonymousPair"),
                cer=round(100 * total("errors") / total("chars"), 2),
                cerByLanguage=by_language,
                secondCer=round(100 * total("secondErrors") / total("secondChars"), 2),
                meanImprovement=round(statistics.mean(scores), 2) if scores else None,
                splitSeconds=round(statistics.median(latency), 3) if latency else None)


def read_probe(proc):
    line = proc.stdout.readline()
    if not line:
        raise RuntimeError("Host probe exited early. Check local models and their checksums.")
    return json.loads(line)


def benchmark(args, root):
    if sys.byteorder != "little":
        raise ValueError("The host probe expects little-endian PCM")
    weights = {"conv": args.candidate, "clean": args.clean or "clean", "sepformer": args.sepformer}
    if any(not weights.get(name, name) for name in args.backends):
        raise ValueError("Supply the corresponding pinned ONNX file for each candidate")
    if args.background and args.modes != ["direct"]:
        raise ValueError("Use --modes direct for the background comparison")
    (root / "models").symlink_to(args.models.resolve(strict=True), target_is_directory=True)
    (root / "media").mkdir()
    folder = args.fixtures
    if folder is None:
        folder = root / "voices"
        synthesize(folder)
    fingerprint, cases = fixtures(root, folder, args.lines, args.modes, args.background)
    report = {"fixtureHash": fingerprint, "background": args.background, "loads": {}, "groups": {}, "cases": {}}
    for backend in args.backends:
        for branch in ("direct", "integrated"):
            tests = [c for c in cases if (c[1] == "direct") == (branch == "direct")]
            if not tests or (branch == "direct" and backend == "off") or (
                    branch == "integrated" and backend == "dry"):
                continue
            weight = weights.get(backend, backend)
            command = [args.probe, root, weight, branch]
            with subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True) as proc:
                report["loads"][backend + "-" + branch] = read_probe(proc)["load"]
                groups = {}
                for key, mode, pair, line, db in tests:
                    proc.stdin.write(key + "\n")
                    proc.stdin.flush()
                    result = read_probe(proc)
                    index = (line % 4) if mode == "solo" else line - 1
                    sample = measure([clean(TEXT[k][index]) for k in pair], mode, result)
                    groups.setdefault(f"{backend}-{mode}-{abs(db)}", []).append((pair, sample))
                    report["cases"][backend + "-" + key] = sample
                proc.stdin.close()
                if proc.wait(timeout=30):
                    raise ValueError("Host probe failed")
            for key, records in groups.items():
                report["groups"][key] = summary(records)
                print(key, report["groups"][key], flush=True)
            if args.output:
                args.output.write_text(json.dumps(report, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--models", required=True, type=Path)
    parser.add_argument("--candidate", type=Path)
    parser.add_argument("--clean", type=Path)
    parser.add_argument("--sepformer", type=Path)
    parser.add_argument("--background", action="store_true")
    parser.add_argument("--fixtures", type=Path, help="Directory of a1–4, b1–4, j1–4, k1–4 AIFFs")
    parser.add_argument("--probe", type=Path, default=BUILD / "host/core/two_voice_probe")
    backends = ["dry", "off", "clean"]
    parser.add_argument("--backends", nargs="+", choices=backends + ["conv", "moss", "sepformer"], default=backends)
    parser.add_argument("--modes", nargs="+", choices=["direct", "known", "cold", "solo"],
                        default=["direct", "known", "cold", "solo"])
    parser.add_argument("--lines", nargs="+", type=int, choices=range(1, 5), default=[1, 2, 3, 4])
    parser.add_argument("--output", type=Path)
    options = parser.parse_args()
    with tempfile.TemporaryDirectory(dir=BUILD) as sandbox:
        benchmark(options, Path(sandbox))
