"""Run XCUITest on one booted simulator. Optionally check Duo split colors with Pillow."""
import argparse
from datetime import datetime
import json
import os
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]


def verify_image(path, dark):
    from PIL import Image
    with Image.open(path) as source:
        image = source.convert("RGB")
        w, h = image.size
        if w / h < 1.25:
            raise ValueError(f"{path}: use a side-by-side Duo layout")

        def panel(lo, hi):
            # Compare broad neutral fills, ignoring text, accent marks and
            # the selected row. Avoid hardcoding a particular iOS RGB palette.
            pane = image.crop((int(w * lo), int(h * 0.135), int(w * hi), int(h * 0.93)))
            counts = pane.getcolors(pane.width * pane.height)
            neutral = sorted(((count, color) for count, color in counts
                              if count > pane.width * pane.height * .04 and max(color) - min(color) < 12),
                             reverse=True)
            if len(neutral) < 2:
                raise ValueError(f"{path}: missing grouped rows or wrong simulator display")
            fills = sorted(entry[1] for entry in neutral[:2])
            # The lower gutter is free of cards and has the canvas color.
            bottom = image.crop((int(w * lo), int(h * .96), int(w * hi), int(h * .99)))
            canvas = max(bottom.getcolors(bottom.width * bottom.height))[1]
            if canvas != fills[0] or (sum(canvas) < 384) != dark:
                raise ValueError(f"{path}: wrong canvas {canvas}, fills {fills}")
            return fills

        left, right = panel(.025, .448), panel(.552, .884)
        if left != right:
            raise AssertionError(f"{path}: mismatched sidebar/detail fills {left} vs {right}")
        print(f"{path.name}: matching canvas {left[0]} and rows {left[1]}")


def run(args, output):
    subprocess.run(["xcodegen", "generate"], cwd=ROOT / "ios", check=True)
    listing = json.loads(subprocess.check_output(["xcrun", "simctl", "list", "devices", "booted", "-j"]))
    active = [d["udid"] for devices in listing["devices"].values() for d in devices if d["state"] == "Booted"]
    if args.device not in active:
        if not args.device and len(active) == 1:
            args.device = active[0]
        else:
            raise SystemExit("Choose an already booted simulator with --device.")
    output.mkdir(parents=True, exist_ok=False)
    command = [
        "xcodebuild", "-project", "ios/Kotolia.xcodeproj", "-scheme", "Kotolia",
        "-destination", f"platform=iOS Simulator,id={args.device}", "-configuration", "Debug",
        "-derivedDataPath", "native/build/xcode", "-resultBundlePath", str(output / "tests.xcresult"),
        "-jobs", "3", "-parallel-testing-enabled", "NO", "KOTOLIA_APP_IDENTIFIER=com.siulyn.kotolia.viewing",
    ]
    if args.settings_only:
        for case in ("testTopLevelModels", "testSubtitlesShortcut"):
            command.append("-only-testing:KotoliaUITests/ViewingFlowTests/" + case)
    command.append("test")
    # On a Duo, XCTest captures the idle cover display. Capture the active
    # inner panel at the same checkpoint via its explicit display number.
    with subprocess.Popen(command, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True) as process:
        for line in process.stdout:
            print(line, end="")
            match = re.search(r"Added attachment named '([a-z0-9-]{1,60})'", line)
            if match:
                capture = ["xcrun", "simctl", "io", args.device, "screenshot"]
                if args.display:
                    capture.append("--display=" + args.display)
                subprocess.run(capture + [str(output / (match.group(1) + ".png"))], check=True, timeout=15)
        if process.wait():
            raise SystemExit(process.returncode)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--device", default=os.environ.get("SIMULATOR_UDID"))
    parser.add_argument("--display", help="simctl display ID, e.g. 3 on Duo's inner screen")
    parser.add_argument("--settings-only", action="store_true")
    parser.add_argument("--verify-palette", action="store_true",
                        help="Compare split-pane colors on the inner screen in light and dark mode")
    args = parser.parse_args()
    output = ROOT / "native/build/viewing" / datetime.now().strftime("%Y%m%d-%H%M%S-%f")
    run(args, output)
    if args.verify_palette:
        for name, dark in (("settings", False), ("models", False), ("subtitle-settings-ja", True),
                           ("shortcut-ja", True)):
            verify_image(output / f"{name}.png", dark)


if __name__ == "__main__":
    main()
