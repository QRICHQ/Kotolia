"""Exercise editing, per-cue retry and explicit original-only selection through the C API."""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile

CLI = Path(__file__).resolve().parents[1] / "build/host/core/kotolia_cli"


def exercise(root, models=None):
    if models:
        (root / "models").symlink_to(models.resolve(strict=True), target_is_directory=True)

    def call(op, error=None, **kwargs):
        data = subprocess.check_output([CLI, root], input=json.dumps(dict(op=op, **kwargs)).encode())
        result = json.loads(data)
        if error:
            assert result.get("errorCode") == error, result
        else:
            assert "error" not in result, (op, result)
        return result

    media = call("add", url="https://example.invalid/action", title="Fixture")
    source = [
        dict(start=0, end=900, speaker="A", text="Wait.", translation="等一下。", overlap=1),
        dict(start=0, end=900, speaker="B", text="Hello!", translation="你好！", overlap=1),
        dict(start=2000, end=2900, text="大丈夫", lang="ja", translation="没事。"),
        dict(start=3000, end=3900, text="无需翻译。", lang="zh"),
    ]
    view = call("save", rows=source, **media)
    selected = dict(**media, run=view["run"], translation=view["translation"])
    assert view["required"] == view["translated"] == 3
    assert all(r["edited"] == 1 for r in view["rows"][:3])
    cue = view["rows"][1]["id"]
    call("clearCueTranslation", **selected, cue=cue + 500, error="invalid_cue")
    partial = call("clearCueTranslation", **selected, cue=cue)
    assert partial["translated"] == 2 and partial["required"] == 3
    assert partial["rows"][0]["translation"] == "等一下。"
    assert partial["rows"][1]["canUndo"] and not partial["rows"][1]["translation"]
    assert call("studio", **media)["playbackAction"] == "none"
    other = view["rows"][2]["id"]
    call("clearCueTranslation", **selected, cue=other)
    assert call("undoCueTranslation", **selected, cue=other)["translationPaused"]
    restored = call("undoCueTranslation", **selected, cue=cue)
    assert restored["rows"] == view["rows"] and not restored["translationPaused"]
    opts = dict(**selected, model="hy-mt3-1.8b-q4_k_m", target="zh-CN", foreignOnly=True)
    call("translate", **opts, mode="line", cue=cue+500, error="invalid_cue")
    if models:
        retried = call("translate", **opts, mode="line", cue=cue)
        assert retried["rows"][1]["translation"]
        assert retried["rows"][0] == view["rows"][0]
        if not retried["unchanged"]:
            assert call("undoCueTranslation", **selected, cue=cue)["rows"] == view["rows"]
        full = call("translate", **opts, mode="all", preserveEdits=False)
        assert all(not r["edited"] for r in full["rows"]) and full["translated"] == 3
        assert full["translation"] != view["translation"]
    # Preserving the three hand edits requires no inference or installed weights.
    first = call("translate", **opts, mode="all")
    fresh = call("translate", **opts, mode="all")
    assert first["translation"] != fresh["translation"] != view["translation"]
    assert fresh["rows"][1]["translation"] == "你好！"
    assert call("translate", **opts)["translation"] == fresh["translation"]
    cleared = call("clearTranslation", **{**selected, "translation": fresh["translation"]})
    assert cleared["versions"] and not cleared["translation"] and cleared["translationPaused"]
    assert all(not row["translation"] for row in cleared["rows"])
    assert call("studio", **media)["playbackAction"] == "none"
    assert "等一下" not in call("export", **media, mode="bilingual")["content"]
    again = call("studio", **selected)
    assert not again["translationPaused"] and again["rows"] == view["rows"]
    assert "等一下" in call("export", **selected, mode="bilingual")["content"]
    other = call("save", **media, rows=source)
    call("clearTranslation", **media, run=other["run"], translation=first["translation"], error="invalid_version")
    print("Per-cue undo, edit preservation, full retry, explicit clear and version isolation passed")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--models", type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as directory:
        exercise(Path(directory), args.models)
