from pathlib import Path
import tempfile
import unittest

from changelog import extract
from version import validate


class ReleaseNotesTests(unittest.TestCase):
    def test_prerelease_tag_matches_clients_and_notes(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "android/app").mkdir(parents=True)
            (root / "ios").mkdir()
            (root / "android/app/build.gradle.kts").write_text("    versionCode = 4")
            (root / "ios/project.yml").write_text('  MARKETING_VERSION: "0.2.0"\n  CURRENT_PROJECT_VERSION: 4')
            for suffix in ("-alpha.1", "-beta.2", "-rc.10", ""):
                version = "0.2.0" + suffix
                (root / "VERSION.txt").write_text(version)
                self.assertEqual(validate(root, "v" + version), (version, "4"))
                self.assertEqual(extract(f"## [{version}]\nNotes", "v" + version), "Notes")
                if suffix:
                    with self.assertRaises(SystemExit):
                        validate(root, "v0.2.0")
            for bad in ("0.2.0-rc.01", "0.2.0-", "0.2.0-a..b", "0.2.0-rc/1", "00.2.0"):
                with self.assertRaises(ValueError):
                    extract(f"## [{bad}]\nNotes", "v" + bad)

    def test_exact_section_preserves_markdown(self):
        body = "### 新增\n\n- 字幕翻译\n- 日本語\n\n### Fixed\n\nKeep **bold** text."
        text = (
            "# Changelog\n\n## [Unreleased]\n\nPending\n\n"
            "## [0.1.10] - 2026-12-17\n\nNewer\n\n"
            f"## [0.1.1] - 2026-12-16\n\n{body}\n\n"
            "## [0.1.0]\n\nOlder\n"
        )
        self.assertEqual(extract(text, "v0.1.1"), body)
        self.assertEqual(extract(text, "v0.1.0"), "Older")

    def test_examples_are_not_release_boundaries(self):
        for marker in ("```", "~~~~"):
            body = f"{marker}md\n## [1.0.0]\n## Example\n{marker}\n\nMore text"
            self.assertEqual(extract(f"## [1.0.0]\n{body}\n", "v1.0.0"), body)

    def test_refuse_invalid_sections_and_tags(self):
        for text, tag in [
            ("## [Unreleased]\nPending", "v1.0.0"),
            ("## [1.0.0]\nFirst\n## [1.0.0] - 2026-01-01\nSecond", "v1.0.0"),
            ("## [1.0.0]\n  \n## [0.9.0]\nOlder", "v1.0.0"),
            ("## [1.0.0]\n```\n## [0.9.0]", "v1.0.0"),
            ("## [Unreleased]\nPending", "vUnreleased"),
            ("## [1.0.0]\nRelease", "v1.0.0-beta"),
        ]:
            with self.subTest(tag=tag, text=text), self.assertRaises(ValueError):
                extract(text, tag)


if __name__ == "__main__":
    unittest.main()
