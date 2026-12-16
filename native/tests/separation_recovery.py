"""Check that a damaged separator never poisons playback or manual caches.

Pass an AAC/MP4 fixture with two known overlapping speakers. Only the fresh
temporary directory receives the simulated damaged file and database.
"""
import argparse
import json
import shutil
from pathlib import Path
import subprocess
import tempfile


BUILD = Path(__file__).resolve().parents[1] / "build"


def check(options, root, mode):
    installation = options.models.resolve(strict=True)
    catalog = json.loads((BUILD.parent / "resources/MODELS_MANIFEST.json").read_text())
    defaults = catalog["defaults"]
    separator = defaults["separationId"]
    weights = next(m for m in catalog["models"] if m["id"] == separator)
    revision = weights["revision"]
    for name in (defaults["defaultVadId"], "sensevoice-small-int8", defaults["diarizationId"]):
        (root / "models" / name).symlink_to(installation / name, target_is_directory=True)
    model = root / "models" / separator / revision / weights["artifacts"][0]["requiredFiles"][0]
    model.parent.mkdir(parents=True)
    reference = (installation / separator / revision / model.name).resolve(strict=True)
    media = root / "media" / "fixture.mp4"
    media.parent.mkdir()
    subprocess.run(["ffmpeg", "-v", "error", "-i", options.sample, "-map", "0:a:0", "-c:a", "copy",
                    "-movflags", "+faststart", media], check=True)

    def call(op, *, fail=False, **params):
        command = [options.cli, root] + ([media] if op == "listen" else [])
        data = subprocess.check_output(command, input=json.dumps(dict(op=op, **params)), text=True,
                                       timeout=180)
        result = json.loads(data)
        assert ("error" in result) == fail, (op, result.get("errorCode"))
        return result

    if mode == "listen":
        key = call("add", url="https://example.invalid/synthetic.mp4", title="Test")["id"]
    else:
        key = call("add", path="media/fixture.mp4", title="Test")["id"]
    args = dict(id=key, model="sensevoice-small-int8", language="auto", speakers=True, separate=True)
    if mode != "asr":
        args.update(vodKey="overlap", session="fixture", anchor=0, windowCount=1, format="mp4")
    if mode == "watch":
        args["windowEnd"] = 30000

    def active(track):
        return [r for r in track["rows"] if r["start"] <= options.at < r["end"] and r["overlap"]]

    call(mode, fail=True, **args)
    assert not call("studio", id=key)["runs"], "Missing model selected an empty run"
    # Same byte count passes installation checks. The real ONNX loader
    # must fail and the subtitle layer must still retain its mixed output.
    with model.open("xb") as file:
        file.truncate(reference.stat().st_size)
    error = call(mode, fail=True, **args)
    if mode != "asr":
        assert error["errorCode"] == "separation_failed"
    failed = call("studio", id=key)
    assert len(active(failed)) == 1, "Missing mixed recovery cue"
    # Exercise the same hash verification and staging that both clients use.
    incoming = root / "incoming" / weights["artifacts"][0]["artifactId"]
    incoming.parent.mkdir(exist_ok=True)
    model.rename(incoming)
    assert call("install", id=separator, fail=True)["errorCode"] == "model_verification_failed"
    assert not model.exists()
    shutil.copyfile(reference, incoming)
    call("install", id=separator)
    assert model.is_file() and not incoming.exists()
    response = call(mode, **args)
    if mode != "asr":
        assert not response["cached"]
    restored = call("studio", id=key)
    assert restored["run"] != failed["run"]
    assert len(active(restored)) == 2 and len({r["speaker"] for r in active(restored)}) == 2
    if mode == "asr":
        assert call(mode, **args)["run"] == restored["run"]
    else:
        # The recovery cache should remain usable even after model removal.
        call("removeModel", id=separator)
        assert not model.exists()
        assert call(mode, **args)["cached"]
    retained = call("studio", id=key, run=failed["run"])
    assert retained["rows"] == failed["rows"], "Repair replaced the user's saved mixed version"
    print(f"{mode} mixed fallback, full retry and cache preservation passed", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("models", type=Path)
    parser.add_argument("sample", type=Path)
    parser.add_argument("--at", required=True, type=int, help="Known overlap time inside the first 30 s (ms)")
    parser.add_argument("--cli", type=Path, default=BUILD / "host/core/kotolia_cli")
    modes = ["watch", "listen", "asr"]
    parser.add_argument("--modes", nargs="+", choices=modes, default=modes)
    options = parser.parse_args()
    for mode in options.modes:
        with tempfile.TemporaryDirectory(dir=BUILD) as directory:
            root = Path(directory)
            (root / "models").mkdir()
            check(options, root, mode)
