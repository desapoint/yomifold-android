"""Verify beta ordering, stable promotion and version codes."""
import datetime
import runpy
import unittest
from pathlib import Path

format_release = runpy.run_path(Path(__file__).with_name("android-release.py"))["format_release"]


class AndroidReleaseTest(unittest.TestCase):
    def test_beta_sequence_and_order(self):
        morning = datetime.datetime(2026, 12, 4, 9, tzinfo=datetime.timezone.utc)
        evening = morning + datetime.timedelta(hours=9)
        next_day = morning + datetime.timedelta(days=1)
        first = format_release("0.1.0-beta", [morning], False)
        second = format_release("0.1.0-beta", [evening, morning], False)
        third = format_release("0.1.0-beta", [next_day, evening, morning], False)
        self.assertEqual([first["tag"], second["tag"], third["tag"]],
                         ["v0.1.0-beta.2026120401", "v0.1.0-beta.2026120402", "v0.1.0-beta.2026120501"])
        self.assertLess(3, first["version_code"])
        self.assertLess(second["version_code"], third["version_code"])
        self.assertLess(int(third["version"].rsplit(".", 1)[1]), 2**31)

    def test_stable_version_bump(self):
        merge = datetime.datetime(2026, 12, 4, tzinfo=datetime.timezone.utc)
        stable = format_release("0.1.0", [merge], True)
        self.assertEqual(stable["tag"], "v0.1.0")
        self.assertEqual(stable["prerelease"], "false")
        next_beta = format_release("0.1.0", [merge, merge], False)
        self.assertEqual(next_beta["tag"], "v0.1.1-beta.2026120402")
        self.assertLess(stable["version_code"], next_beta["version_code"])


if __name__ == "__main__":
    unittest.main()
