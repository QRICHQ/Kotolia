"""Reject release tags that disagree with either native client."""
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[2]
android = (root / "android/app/build.gradle.kts").read_text()
ios = (root / "ios/project.yml").read_text()


def setting(source, pattern):
    values = re.findall(pattern, source, re.MULTILINE)
    if len(values) != 1:
        sys.exit(f"Expected one version setting matching {pattern}")
    return values[0]


version = setting(android, r'^ +versionName = "([^"]+)"$')
build = setting(android, r'^ +versionCode = ([1-9][0-9]*)$')
if not re.fullmatch(r"(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}", version):
    sys.exit("Expected a numeric major.minor.patch version")
if version != setting(ios, r'^ +MARKETING_VERSION: "([^"]+)"$') or build != setting(
    ios, r'^ +CURRENT_PROJECT_VERSION: ([1-9][0-9]*)$'
):
    sys.exit("Android and iOS version or build numbers differ")
if len(sys.argv) > 1 and sys.argv[1] != "v" + version:
    sys.exit("Release tag does not match the application version")
print(version, build)
