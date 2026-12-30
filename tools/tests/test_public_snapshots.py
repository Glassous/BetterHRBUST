"""Offline regressions for the real public-snapshot generators (no school requests)."""

import importlib.util
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
from urllib.parse import parse_qs, urlsplit
from unittest.mock import patch

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
SHARED = "shared"
ANDROID = "android/app/src/main/assets"
GO = "core/academic"
IOS = "ios/BetterHRBUST/Resources"
KOTLIN = "android/app/src/main/java/com/glassous/betterhrbust/core/util/SchoolCalendarData.kt"


def load_crawler(filename):
    spec = importlib.util.spec_from_file_location(filename.replace("-", "_"), TOOLS / filename)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def put(root, relative, content):
    target = root / relative
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(content)
    return target


class PublicSnapshotTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)

    def assert_copies(self, name, directories):
        canonical = (self.root / SHARED / name).read_bytes()
        for directory in directories:
            with self.subTest(directory=directory):
                copy = self.root / directory / name
                self.assertTrue(copy.is_file(), f"缺少生成副本：{directory}/{name}")
                self.assertEqual(copy.read_bytes(), canonical, f"副本内容漂移：{directory}/{name}")

    def test_resources_crawler_publishes_every_consumer(self):
        resource = load_crawler("crawl-resources.py")

        def fetch(url):
            if url == resource.SOURCE:
                return "".join(
                    f'<div class="subColumnBar"><div class="columnTitle"><span>栏目{i}</span></div>'
                    f'<a href="infoArticleList.do?columnId={i}">列表</a></div>'
                    for i in range(1, 10)
                )
            query = parse_qs(urlsplit(url).query)
            if "columnId" in query:
                i = query["columnId"][0]
                return ('共<b>1</b>条，<b>1</b>/<b>1</b>页'
                        f'<li><a href="infoSingleArticle.do?articleId={i}">合成测试资料{i}</a> 2026-12-01</li>')
            if "articleId" in query:
                return '<a href="downloadTheolFile.do?id=123">测试附件</a>'
            raise AssertionError(f"意外网络请求：{url}")

        with patch.object(resource, "ROOT", self.root), patch.object(resource, "fetch", side_effect=fetch):
            resource.crawl()
        canonical = json.loads((self.root / SHARED / "resources.json").read_text(encoding="utf-8"))
        self.assertEqual(len(canonical["items"]), 9)
        self.assert_copies("resources.json", [ANDROID, GO, IOS])

    def test_teaching_process_repairs_stale_copies_even_when_source_is_unchanged(self):
        teaching = load_crawler("crawl-jincheng.py")
        canonical = {"semesters": [{"id": "fixture"}], "updatedAt": "2026-10-01"}
        name = "teaching-process.json"
        raw = json.dumps(canonical, ensure_ascii=False, indent=2).encode("utf-8") + b"\n"
        shared = put(self.root, Path(SHARED) / name, raw)
        android = put(self.root, Path(ANDROID) / name, json.dumps({**canonical, "updatedAt": "2026-10-02"}).encode())
        put(self.root, Path(GO) / name, b'{"semesters": []}\n')
        with patch.object(teaching, "ROOT", self.root), patch.object(teaching, "TARGET", shared), \
                patch.object(teaching, "ANDROID_TARGET", android, create=True):
            changed = teaching.write_if_changed({**canonical, "updatedAt": "2026-12-01"})
            self.assertTrue(changed, "应报告已修复的跨端副本")
            self.assertEqual(shared.read_bytes(), raw, "源内容未变化时不应改写抓取日期")
            self.assert_copies(name, [ANDROID, GO, IOS])
            self.assertFalse(teaching.write_if_changed({**canonical, "updatedAt": "2026-12-02"}))
            changed_data = {**canonical, "semesters": [{"id": "new-fixture"}], "updatedAt": "2026-12-03"}
            self.assertTrue(teaching.write_if_changed(changed_data))
            self.assert_copies(name, [ANDROID, GO, IOS])
            self.assertEqual(json.loads(shared.read_bytes()), changed_data)

    def test_verify_detects_missing_corrupt_and_stale_copies_without_writing(self):
        from public_snapshots import SNAPSHOT_COPIES, check_snapshots, publish_snapshot
        for name in SNAPSHOT_COPIES:
            publish_snapshot(self.root, name, '{"public":"fixture"}\n')
        self.assertEqual(check_snapshots(self.root), [])
        stale = put(self.root, Path(IOS) / "resources.json", b'{}\n')
        missing = self.root / GO / "teaching-process.json"
        missing.unlink()
        corrupt = put(self.root, Path(SHARED) / "school-calendar.json", b"not json")
        errors = check_snapshots(self.root)
        self.assertEqual(len(errors), 3)
        self.assertTrue(any("ios/BetterHRBUST/Resources/resources.json" in error for error in errors))
        self.assertTrue(any("core/academic/teaching-process.json" in error for error in errors))
        self.assertTrue(any("shared/school-calendar.json" in error for error in errors))
        self.assertEqual(stale.read_bytes(), b'{}\n')
        self.assertFalse(missing.exists())
        self.assertEqual(corrupt.read_bytes(), b"not json")

    @unittest.skipUnless(shutil.which("node"), "Node.js is required for the Kotlin calendar generator")
    def test_calendar_generator_publishes_go_and_ios_and_checks_drift(self):
        name = "school-calendar.json"
        data = {"sourceUrl": "https://fixture.example/calendar", "semesters": [{
            "label": "合成测试学期", "startDate": "2026-09-01", "teachingEndDate": "2026-12-31",
            "periodEndDate": "2027-01-01", "teachingWeeks": 17
        }]}
        canonical = json.dumps(data, ensure_ascii=False, indent=2).encode("utf-8") + b"\n"
        put(self.root, Path(SHARED) / name, canonical)
        put(self.root, KOTLIN, b"")
        put(self.root, Path(GO) / name, b"{}\n")
        put(self.root, Path(IOS) / name, b"{}\n")
        generator = put(self.root, "tools/generate-school-calendar.mjs", (TOOLS / "generate-school-calendar.mjs").read_bytes())
        subprocess.run(["node", str(generator)], check=True, capture_output=True)
        self.assert_copies(name, [GO, IOS])
        self.assertIn("合成测试学期", (self.root / KOTLIN).read_text(encoding="utf-8"))
        subprocess.run(["node", str(generator), "--check"], check=True, capture_output=True)
        put(self.root, Path(IOS) / name, b"{}\n")
        check = subprocess.run(["node", str(generator), "--check"], capture_output=True)
        self.assertNotEqual(check.returncode, 0)
        self.assertIn(b"ios", check.stderr)
        self.assertEqual((self.root / IOS / name).read_bytes(), b"{}\n", "--check 不应修改文件")


if __name__ == "__main__":
    unittest.main()
