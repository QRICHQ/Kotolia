"""Reject release tags that disagree with either native client."""
from pathlib import Path
import re
import sys

NUMBER = r"(?:0|[1-9][0-9]*)"
IDENTIFIER = rf"(?:{NUMBER}|[0-9]*[A-Za-z-][A-Za-z0-9-]*)"
VERSION = rf"{NUMBER}\.{NUMBER}\.{NUMBER}(?:-{IDENTIFIER}(?:\.{IDENTIFIER})*)?"


def setting(source, pattern):
    values = re.findall(pattern, source, re.MULTILINE)
    if len(values) != 1:
        sys.exit(f"Expected one version setting matching {pattern}")
    return values[0]


def validate(root, tag=None):
    version = (root / "VERSION.txt").read_text().strip()
    if not re.fullmatch(VERSION, version):
        sys.exit("Expected major.minor.patch with an optional SemVer prerelease suffix")
    android = (root / "android/app/build.gradle.kts").read_text()
    ios = (root / "ios/project.yml").read_text()
    build = setting(android, r'^ +versionCode = ([1-9][0-9]*)$')
    if version.split("-", 1)[0] != setting(ios, r'^ +MARKETING_VERSION: "([^"]+)"$') or build != setting(
        ios, r'^ +CURRENT_PROJECT_VERSION: ([1-9][0-9]*)$'
    ):
        sys.exit("Android and iOS version or build numbers differ")
    if tag is not None and tag != "v" + version:
        sys.exit("Release tag does not match the application version")
    return version, build


if __name__ == "__main__":
    print(*validate(Path(__file__).resolve().parents[2], sys.argv[1] if len(sys.argv) > 1 else None))
