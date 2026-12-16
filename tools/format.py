"""Check basic EditorConfig whitespace rules without reflowing source or string literals."""
import argparse
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
SUFFIXES = {
    ".kt", ".kts", ".swift", ".h", ".hpp", ".cpp", ".c", ".cmake", ".sql", ".py",
    ".sh", ".js", ".cjs", ".json", ".yml", ".yaml", ".md", ".xml", ".xcstrings",
}
NAMES = {"Makefile", "CMakeLists.txt", ".editorconfig", ".gitignore", ".gitattributes"}


def sources():
    # Only touch tracked project files. Ignore private repositories and generated SDK files.
    names = subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT).decode().split("\0")
    for name in names:
        path = ROOT / name
        if path.is_symlink() or not path.is_file() or name.startswith("native/licenses/"):
            continue
        if path.suffix in SUFFIXES or path.name in NAMES:
            yield path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="Normalize line endings and trailing whitespace")
    args = parser.parse_args()
    errors = 0
    checked = 0
    for path in sources():
        checked += 1
        original = path.read_bytes()
        relative = path.relative_to(ROOT)
        lines = original.decode("utf-8-sig").replace("\r\n", "\n").split("\n")
        if path.name != "Makefile":
            for index, line in enumerate(lines, 1):
                if line.lstrip(" ").startswith("\t"):
                    print(f"{relative}:{index}: indent with spaces")
                    errors += 1
        normalized = "\n".join(line.rstrip(" \t") for line in lines)
        if normalized and not normalized.endswith("\n"):
            normalized += "\n"
        if normalized.encode() != original:
            if args.write:
                path.write_bytes(normalized.encode())
                print(f"Formatted {relative}")
            else:
                print(f"{relative}: run make format")
                errors += 1
    print(f"Checked {checked} files, {errors} formatting issues")
    return int(errors > 0)


if __name__ == "__main__":
    sys.exit(main())
