"""Verify the text-only provider contract through the production bridge, offline."""
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import sqlite3
import subprocess
import tempfile

CLI = Path(__file__).resolve().parents[1] / "build/host/core/kotolia_cli"
PROFILE = dict(model="deepseek-flash", deepseek=True, thinking=False,
               endpoint="https://provider.invalid/private-endpoint/chat/completions",
               extra={"temperature": 0.2, "max_tokens": 88})


def exercise(root, process):
    def call(op, error=None, **kwargs):
        process.stdin.write(json.dumps(dict(op=op, **kwargs)) + "\n")
        process.stdin.flush()
        result = json.loads(process.stdout.readline())
        if error:
            assert result.get("errorCode") == error, (op, result)
        else:
            assert "error" not in result, (op, result)
        return result

    call("diagnosticStart", platform="host", os=1, build=2)
    revision = call("cloudProfile", **PROFILE)["revision"]
    assert len(revision) == 64
    for key in ["api_base", "parallel_tool_calls", "x-api-key", "MeSsAgEs", "credentials", "url", "web_search"]:
        issue = call("cloudProfile", error="cloud_options", **(PROFILE | {"extra": {key: "private-option"}}))
        assert issue["errorField"] == key.lower() and "private-" not in str(issue)
    profile = {k: v for k, v in PROFILE.items() if k != "extra"}
    canonical = call("cloudProfile", **profile, extraText=' {"max_tokens":88, "temperature":0.2} ')
    assert canonical == dict(extra=PROFILE["extra"], revision=revision)
    assert call("cloudProfile", **profile, extraText=" \n ")["extra"] == {}
    for raw in ('{"x":1,}', '{x:1}', '[]', 'null', '{"x":NaN}', '{"x":1,"x":3}', '{"x":true}\0',
                '{"x":{"key":"private-header"}}', '{"x":' + '['*64 + ']'*64 + '}'):
        call("cloudProfile", **profile, extraText=raw, error="cloud_options")
    assert call("cloudProfile", **PROFILE, concurrency=8, retries=0)["revision"] == revision
    for setting in (dict(model="test-private-model"), dict(thinking=True), dict(extra={}),
                    dict(endpoint="https://alternate.invalid/text")):
        assert call("cloudProfile", **(PROFILE | setting))["revision"] != revision
    for extra in ([], {"model": "other"}, {"headers": {"Authorization": "private-header"}},
                  {"tools": []}, {"stream": True}, {"mESSages": []}, {"body": {"api_key": "private-header"}},
                  {"temperature": "x" * 8193}, {"n": 4}):
        call("cloudProfile", error="cloud_options", **(PROFILE | dict(extra=extra)))
    for url in ("http://bad", "https://", "https:///bad", "https://user@bad", "https://bad/?key=x",
                "https://bad\n.example", "https://bad#path"):
        call("cloudProfile", error="cloud_profile", **(PROFILE | dict(endpoint=url)))
    request = dict(previous="private-history", text="private-current", style="literal", target="ja",
                   translationPrompt="private-instruction", id="private-id", start=4444,
                   speaker="private-name", authorization="private-header")
    body = call("cloudRequest", **request, **PROFILE)["body"]
    assert body.keys() == {"model", "temperature", "thinking", "max_tokens", "messages"}
    assert body["model"] == "deepseek-flash" and body["thinking"] == {"type": "disabled"}
    assert [x["role"] for x in body["messages"]] == ["system", "user"]
    assert "日语" in body["messages"][0]["content"]
    korean = call("cloudRequest", **(request | {"target": "ko"}), **PROFILE)["body"]
    assert "韩语" in korean["messages"][0]["content"]
    assert korean["messages"][1] == body["messages"][1]
    assert body["messages"][1]["content"].endswith("private-history\n\nprivate-current")
    for secret in ("private-name", "private-header", "private-id", "private-endpoint", "4444"):
        assert secret not in str(body)
    enabled = call("cloudRequest", **request, **(PROFILE | {"thinking": True}))["body"]
    assert enabled["thinking"] == {"type": "enabled"}
    generic = call("cloudRequest", model="custom", **request)["body"]
    assert "thinking" not in generic and "reasoning_effort" not in generic
    call("cloudRequest", error="invalid_prompt", text="x", translationPrompt="." * 1025, **PROFILE)

    def response(content, reason="stop"):
        return {"choices": [{"message": dict(content=content, reasoning_content="private-thinking"),
                             "finish_reason": reason}]}

    for data in ({}, None, [], {"choices": []}, {"error": "private-provider-message"},
                 response("Half", "length"), response("   "), response([]), response("abc\0"),
                 response("<think>unfinished"), response("abc<think>bad"), response("a" * 16385)):
        call("cloudReply", body=data, error="cloud_reply")
    parsed = call("cloudReply", body=response(" <think>private-start</think> \n 译文 \n"))
    assert parsed == {"text": "译文"}

    check_context_cache(call, revision)
    media = call("add", url="https://media.invalid/private-movie", title="private-title")
    sources = [dict(start=i * 1000, end=i * 1000 + 900, text=f"private-line-{i}", lang="en")
               for i in range(12)]
    sources.append(dict(start=16000, end=17000, text="我回来了。", lang="zh"))
    sources.append(dict(start=31000, end=32000, text="After the pause.", lang="en"))
    view = call("save", **media, rows=sources)
    opts = dict(**media, run=view["run"], revision=revision, model="deepseek-flash",
                contextLines=10, foreignOnly=True, translationPrompt="private-instruction")
    first = call("cloudPlan", **opts)
    assert first["required"] == len(first["items"]) == 13 and first["translated"] == 0
    assert first["items"][11]["previous"].splitlines() == [r["text"] for r in sources[1:11]]
    assert first["items"][-1]["previous"] == ""
    assert call("studio", **media)["versions"][0]["cloud"] == 1

    def receipt(plan):
        return {k: plan[k] for k in ("id", "run", "translation", "session")}

    def send(plan, index, text=None, concurrent=False):
        payload = dict(**receipt(plan), cue=plan["items"][index]["cue"],
                       text=text if text is not None else f"private-result-{index}")
        if concurrent:
            raw = json.dumps(dict(op="cloudWrite", **payload)).encode()
            return json.loads(subprocess.check_output([CLI, root], input=raw))["accepted"]
        return call("cloudWrite", **payload)["accepted"]

    # Independent connections complete out of order and race on the same line.
    with ThreadPoolExecutor(max_workers=4) as pool:
        results = list(pool.map(lambda index: send(first, index, concurrent=True), [3, 2, 1, 0, 1]))
    assert sum(results) == 4
    assert not send(first, 0, "overwrite")
    assert not call("cloudWrite", **receipt(first), cue=9999, text="bad")["accepted"]
    partial = call("studio", **media)
    assert partial["translated"] == 4
    assert [r["translation"] for r in partial["rows"][:4]] == [f"private-result-{i}" for i in range(4)]
    assert call("cloudFinish", **receipt(first))["accepted"]
    assert not send(first, 4)
    resumed = call("cloudPlan", **opts)
    assert resumed["translation"] == first["translation"] and len(resumed["items"]) == 9
    selected = dict(**media, run=view["run"], translation=first["translation"])
    cue = partial["rows"][1]["id"]
    line = call("cloudPlan", **(opts | selected), mode="line", cue=cue)
    assert not send(resumed, 0)
    assert not call("cloudWrite", **receipt(line), cue=cue + 1, text="wrong")["accepted"]
    assert send(line, 0, "corrected") and not send(line, 0, "too late")
    assert call("cloudFinish", **receipt(line))["accepted"]
    corrected = call("studio", **media)
    assert corrected["rows"][1]["translation"] == "corrected" and corrected["rows"][1]["canUndo"]
    all_new = call("cloudPlan", **(opts | selected), mode="all")
    assert all_new["translation"] != first["translation"] and all_new["translated"] == 1
    assert call("studio", **selected)["translation"] == selected["translation"]
    assert not send(all_new, 0)
    previous_generation = call("studio", **media)["selectionGeneration"]
    active = call("cloudPlan", **(opts | selected), selectionGeneration=previous_generation)
    after_clear = call("clearCueTranslation", **selected, cue=cue)
    assert after_clear["selectionGeneration"] > previous_generation
    call("cloudPlan", **(opts | selected), selectionGeneration=previous_generation, error="stale_translation")
    assert not send(active, 0)
    assert call("studio", **media)["translationPaused"]
    call("undoCueTranslation", **selected, cue=cue)
    changed = call("cloudPlan", **(opts | selected | dict(contextLines=5)))
    assert changed["translation"] != first["translation"]
    cleared = call("clearTranslation", **(selected | dict(translation=changed["translation"])))
    assert not send(changed, 0) and not cleared["translation"] and cleared["translationPaused"]
    assert call("studio", **media)["playbackAction"] == "none"
    # A single correction from the original-only state cannot adopt or
    # overwrite another version, even when the profile is identical.
    solo = call("cloudPlan", **opts, mode="line", cue=cue)
    assert solo["translation"] not in (first["translation"], all_new["translation"])
    assert not call("studio", **media)["translation"]
    assert send(solo, 0, "only this one")
    assert call("cloudFinish", **receipt(solo))["accepted"]
    individual = call("studio", **media)
    assert individual["translated"] == 1 and individual["rows"][1]["translation"] == "only this one"
    assert call("studio", **selected)["rows"][1]["translation"] == "corrected"

    # A different edit, even a non-destructive one, supersedes outstanding work.
    current = call("cloudPlan", **opts)
    source2 = call("save", **media, rows=sources[:3])
    assert not send(current, 0)
    call("cloudPlan", error="invalid_version", **opts)
    one = opts | dict(run=source2["run"], mode="line", cue=source2["rows"][1]["id"])
    canceled = call("cloudPlan", **one)
    assert not call("studio", **media)["versions"]
    assert call("cloudFinish", **receipt(canceled))["accepted"]
    assert not send(canceled, 0) and not call("studio", **media)["versions"]
    single = call("cloudPlan", **one)
    assert send(single, 0, "first success")
    assert call("cloudFinish", **receipt(single))["accepted"]
    assert call("studio", **media)["versions"][0]["cloud"] == 1
    current = call("cloudPlan", **(opts | dict(run=source2["run"])))
    assert current["translation"] == single["translation"] and len(current["items"]) == 2
    call("delete", **media)
    assert not send(current, 0)
    check_edited_cost(call, root, revision)
    with sqlite3.connect(root / "kotolia.sqlite") as db:
        assert db.execute("SELECT count(*) FROM native_cloud_sessions").fetchone() == (0,)
    log = call("diagnosticExport")["text"]
    assert "core.cloudPlan success" in log and "core.cloudReply failed" in log
    assert "core.cloudWrite success" not in log and "private-" not in log
    raw = (root / "kotolia.sqlite").read_bytes()
    for token in (b"private-header", b"private-endpoint", b"private-instruction", b"private-thinking"):
        assert token not in raw


def check_edited_cost(call, root, revision):
    media = call("add", url="https://media.invalid/long", title="Long fixture")
    lines = [dict(start=i*1000, end=i*1000+900, text=f"Travel north. Line {i}", lang="en")
             for i in range(1000)]
    lines[1].update(start=0, end=900)
    source = call("save", **media, rows=lines)
    opts = dict(**media, model="deepseek-flash", revision=revision, target="zh-CN",
                foreignOnly=True, contextLines=10, mode="continue")
    first = call("cloudPlan", **opts, run=source["run"])
    assert len(first["items"]) == 1000
    # Populate the cache in one transaction. Network dispatch and idempotent
    # writes are exercised separately above.
    with sqlite3.connect(root / "kotolia.sqlite") as db:
        db.execute("INSERT INTO translated_utterances(translation_run_id,utterance_id,translated_text) "
                   "SELECT ?,id,'向北走。' FROM transcript_utterances WHERE run_id=?",
                   (first["translation"], source["run"]))
    selected = dict(**media, run=source["run"], translation=first["translation"])
    call("cloudFinish", **selected, session=first["session"])
    rows = call("studio", **media)["rows"]
    rows[500]["text"] = "Walk south instead."
    rows[52]["translation"] = "一直往北走。"
    rows.append(rows.pop(0))
    # Global target changed while a previously translated version was displayed.
    edited = call("save", **selected, rows=rows, target="ja")
    assert edited["versions"][0]["target_lang"] == "zh-CN" and edited["translated"] == 0
    assert edited["versions"][0]["cloud"] == 1 and edited["versions"][0]["status"] == "partial"
    assert edited["rows"][0]["text"] == lines[0]["text"]
    assert edited["rows"][52]["edited"] and not edited["rows"][53]["edited"]
    assert not edited["rows"][500]["translation"] and not edited["rows"][500]["lang"]
    current = opts | dict(run=edited["run"], translation=edited["translation"])
    pending = call("cloudPlan", **current)
    assert pending["translation"] == edited["translation"]
    assert len(pending["items"]) == 1 and pending["items"][0]["text"] == "Walk south instead."
    assert pending["translated"] == 999 and pending["required"] == 1000
    changed = call("cloudPlan", **(current | dict(revision="f"*64)))
    assert changed["translation"] != edited["translation"] and len(changed["items"]) == 1
    retry = call("cloudPlan", **(current | dict(mode="all")))
    assert len(retry["items"]) == 999 and retry["translated"] == 1
    all_lines = call("cloudPlan", **(current | dict(mode="all", preserveEdits=False)))
    assert len(all_lines["items"]) == 1000
    call("save", **selected, rows=[edited["rows"][0]], error="invalid_cue")
    call("save", **selected, rows=[rows[10], rows[10]], error="invalid_cue")
    assert len(call("studio", **media)["runs"]) == 2
    # A deleted active cut falls back to the previous one. Legacy stale
    # selections and libraries without a progress row must heal on open.
    previous = call("deleteRun", **media, run=edited["run"])
    assert previous["run"] == source["run"]
    for action in ("", "UPDATE native_progress SET selected='gone',translated='gone'",
                   "DELETE FROM native_progress"):
        if action:
            with sqlite3.connect(root / "kotolia.sqlite") as db:
                db.execute(action)
            assert call("studio", **media)["translation"] == first["translation"]
        plan = call("cloudPlan", **(opts | selected))
        assert plan["translation"] == first["translation"] and not plan["items"]
        call("cloudFinish", **{k: plan[k] for k in ("id", "run", "translation", "session")})
    empty = call("deleteRun", **media, run=source["run"])
    assert not empty["run"] and not empty["translation"]
    with sqlite3.connect(root / "kotolia.sqlite") as db:
        assert db.execute("SELECT selected,translated FROM native_progress WHERE media_id=?",
                          (media["id"],)).fetchone() == ("", "")
    call("delete", **media)


def check_context_cache(call, revision):
    from os.path import commonprefix
    media = call("add", url="https://media.invalid/cache", title="cache")
    rows = [dict(start=i * 1000, end=i * 1000 + 900, text=f"{i:02d} This is a full sentence.", lang="en")
            for i in range(32)]
    rows.append(dict(start=50000, end=51000, text="After the cut.", lang="en"))
    view = call("save", **media, rows=rows)

    def windows(lines, grouped):
        plan = call("cloudPlan", **media, run=view["run"], model=PROFILE["model"],
                    contextLines=lines, deepseek=grouped, revision=revision)
        history = [item["previous"] for item in plan["items"]]
        assert len(history) == len(rows) and history[-1] == ""
        for i, previous in enumerate(history[:-1]):
            if previous.startswith("最近：\n"):
                recent, _, earlier = previous[4:].partition("\n更早：\n")
                actual = earlier.splitlines() + recent.splitlines()
            else:
                actual = previous.splitlines()
            assert actual == [r["text"] for r in rows[max(0, i-lines):i]]
            assert len(previous.encode()) <= 1800
        call("cloudFinish", **{k: plan[k] for k in ("id", "run", "translation", "session")})
        return history

    plain = windows(10, False)
    grouped = windows(10, True)
    assert windows(10, True) == grouped
    assert windows(5, True) == windows(5, False)
    assert not any(windows(0, True))
    windows(20, True)
    def common_bytes(values):
        return len(commonprefix(values[12:18]).encode())
    assert common_bytes(grouped) > common_bytes(plain) + 100
    print(f"Six consecutive requests, common history bytes {common_bytes(plain)} -> {common_bytes(grouped)}")
    call("delete", **media)


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as folder:
        with subprocess.Popen([CLI, folder], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                              text=True, encoding="utf-8") as runner:
            try:
                exercise(Path(folder), runner)
            finally:
                runner.stdin.close()
                runner.wait(timeout=5)
    print("Cloud message privacy, concurrent writes, version reuse, cancellation and stale replies passed")
