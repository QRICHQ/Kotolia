"""Print the release body for one exact vX.Y.Z tag from CHANGELOG.md."""
from pathlib import Path
import re
import sys

CHANGELOG = Path(__file__).resolve().parents[2] / "CHANGELOG.md"
VERSION = r"(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}"


def extract(text, tag):
    if not re.fullmatch("v" + VERSION, tag):
        raise ValueError("Expected a tag in the form vX.Y.Z")
    heading = re.compile(r"##[ \t]+\[" + re.escape(tag[1:]) + r"\](?:\s+-\s+\d{4}-\d{2}-\d{2})?")
    lines = text.splitlines()
    start = end = None
    fence = ""
    for index, line in enumerate(lines):
        # A Markdown example can itself contain headings.
        if fence:
            if re.fullmatch(r" {0,3}" + fence + r"[ \t]*", line):
                fence = ""
            continue
        marker = re.match(r" {0,3}(`{3,}|~{3,})", line)
        if marker:
            fence = marker[1] + "+"
            continue
        if not re.match(r" {0,3}##(?:[ \t]|$)", line):
            continue
        if start is not None and end is None:
            end = index
        if heading.fullmatch(line.strip()):
            if start is not None:
                raise ValueError(f"Duplicate CHANGELOG.md section for {tag}")
            start = index + 1
    if fence:
        raise ValueError("Unclosed code fence in CHANGELOG.md")
    if start is None:
        raise ValueError(f"Missing CHANGELOG.md section for {tag}")
    body = "\n".join(lines[start:end]).strip("\n")
    if not body.strip():
        raise ValueError(f"Empty CHANGELOG.md section for {tag}")
    return body


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("Usage: python3 tools/release/changelog.py vX.Y.Z")
    try:
        print(extract(CHANGELOG.read_text(encoding="utf-8"), sys.argv[1]))
    except ValueError as error:
        sys.exit(str(error))
