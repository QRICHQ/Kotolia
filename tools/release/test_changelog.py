import unittest

from changelog import extract


class ReleaseNotesTests(unittest.TestCase):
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
