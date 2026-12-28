"""Parser controls only. None of these documents is a transport execution receipt."""
import unittest
from verify import ADDED, suite


class ResultsTest(unittest.TestCase):
    def setUp(self):
        self.cls = "pathway.websocket.DisconnectFailureTest"
        self.methods = sorted(name for owner, name in ADDED if owner == self.cls)
        self.rows = [f'<testcase classname="{self.cls}" name="{name}"></testcase>' for name in self.methods]

    def check_rows(self, rows):
        data = (f'<testsuite name="{self.cls}" tests="3" skipped="0" failures="0" errors="0">'
                + "".join(rows) + "</testsuite>").encode()
        suite(data, "test", self.cls, set(self.methods))

    def test_exact(self):
        self.check_rows(self.rows)

    def test_nonpassing_with_false_zero_counts(self):
        for tag in ("skipped", "failure", "error", "flakyFailure"):
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                self.check_rows([self.rows[0].replace("</testcase>", f"<{tag}/></testcase>"), *self.rows[1:]])

    def test_replaced_missing_duplicate_and_extra(self):
        for rows in (self.rows[:-1], self.rows + self.rows[:1], self.rows[:2] + self.rows[:1],
                     [self.rows[0].replace(self.cls, "other.Class"), *self.rows[1:]],
                     [self.rows[0].replace(self.methods[0], "anotherMethod"), *self.rows[1:]]):
            with self.subTest(rows=rows), self.assertRaises(ValueError):
                self.check_rows(rows)


if __name__ == "__main__":
    unittest.main()
