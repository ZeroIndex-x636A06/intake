import json
import os
import tempfile
import unittest

import relay as R


class FakeRelay(R.Relay):
    def __init__(self):
        os.environ.update(GITHUB_TOKEN="t", APP_KEY="k", RATE_PER_HOUR="3", DATA_DIR=tempfile.mkdtemp())
        super().__init__()
        self.created = []

    def create_issue(self, title, body):
        self.created.append((title, body))
        return 201


def post(relay, obj, key="k", raw=None, ip="1.1.1.1"):
    return relay.handle_report(key, raw if raw is not None else json.dumps(obj).encode(), ip)


GOOD = {"reportId": "r-1", "title": "It broke", "body": "Hi @octocat see <b>this</b>"}


class RelayTest(unittest.TestCase):
    def test_valid_report_creates_issue(self):
        r = FakeRelay()
        status, body = post(r, GOOD)
        self.assertEqual((status, body["ok"]), (201, True))
        title, text = r.created[0]
        self.assertEqual(title, "[App] It broke")
        self.assertIn("reportId: r-1", text)

    def test_bad_key(self):
        r = FakeRelay()
        self.assertEqual(post(r, GOOD, key="nope")[0], 401)
        self.assertEqual(post(r, GOOD, key=None)[0], 401)
        self.assertEqual(r.created, [])

    def test_oversized(self):
        r = FakeRelay()
        self.assertEqual(post(r, None, raw=b"x" * 20000)[0], 413)

    def test_not_json(self):
        self.assertEqual(post(FakeRelay(), None, raw=b"nope")[0], 400)

    def test_mentions_and_tags_stripped(self):
        r = FakeRelay()
        post(r, GOOD)
        text = r.created[0][1]
        self.assertNotIn("@octocat", text)
        self.assertNotIn("@", text)
        self.assertNotIn("<b>", text)

    def test_duplicate_report_id_not_filed_twice_even_after_restart(self):
        r = FakeRelay()
        post(r, GOOD)
        self.assertEqual(post(r, GOOD)[1].get("duplicate"), True)
        self.assertEqual(len(r.created), 1)
        again = R.Relay()  # same DATA_DIR from the environment: a restart
        again.create_issue = lambda *a: self.fail("duplicate filed after restart")
        self.assertEqual(post(again, GOOD)[0], 201)

    def test_rate_limit(self):
        r = FakeRelay()
        codes = [post(r, dict(GOOD, reportId=f"r-{i}"))[0] for i in range(4)]
        self.assertEqual(codes, [201, 201, 201, 429])

    def test_github_failure_is_retryable_and_not_recorded(self):
        r = FakeRelay()
        r.create_issue = lambda *a: 500
        self.assertEqual(post(r, GOOD)[0], 502)
        self.assertEqual(r.filed, [])


if __name__ == "__main__":
    unittest.main()
