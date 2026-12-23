import unittest
from pathlib import Path
from unittest.mock import patch, call

import ec2

SHA = "a" * 40
RUN = "123"
ORIGINAL = "".join(f"    image: rikkei-{s}:old\n" for s in ec2.SERVICES) + "    image: redis:7-alpine\n"


class GateTests(unittest.TestCase):
    @patch("ec2.github")
    def test_only_current_push_with_all_required_checks_can_deploy(self, github):
        run = dict(event="push", head_branch="test", head_sha=SHA, head_repository={"full_name": ec2.REPO},
                   path=".github/workflows/ci.yml", status="in_progress", run_attempt=1)
        jobs = [dict(name=name, conclusion="success", status="completed") for name in ec2.REQUIRED]
        jobs.append(dict(name="Deploy production", conclusion=None, status="in_progress"))
        github.side_effect = [run, {"jobs": jobs}]
        ec2.authorize(SHA, RUN, 1)
        for mismatch in (dict(event="pull_request"), dict(run_attempt=2), dict(head_branch="main"), dict(head_sha="b" * 40),
                         dict(head_repository={"full_name": "fork/project"}), dict(status="completed"),
                         dict(path="other.yml")):
            with self.subTest(mismatch=mismatch), self.assertRaises(PermissionError):
                github.side_effect = [run | mismatch]
                ec2.authorize(SHA, RUN, 1)
        for missing in range(len(jobs)):
            with self.subTest(missing=missing), self.assertRaises(PermissionError):
                github.side_effect = [run, {"jobs": jobs[:missing] + jobs[missing + 1:]}]
                ec2.authorize(SHA, RUN, 1)

    @patch("ec2.output", return_value="b" * 40 + "\trefs/heads/test")
    def test_stale_run_rejected(self, _):
        with self.assertRaises(RuntimeError):
            ec2.check_head(SHA)


class ImageTests(unittest.TestCase):
    @patch("ec2.build")
    @patch("ec2.tag_for")
    def test_only_changed_lms_is_replaced(self, tag, build):
        tag.side_effect = lambda src, service: "rikkei-mock:new" if service == "mock" else f"rikkei-{service}:old"
        updated, services = ec2.plan(ORIGINAL, Path("."))
        self.assertEqual(services, ["mock"])
        self.assertEqual(updated, ORIGINAL.replace("rikkei-mock:old", "rikkei-mock:new"))
        build.assert_called_once_with(Path("."), "mock", "rikkei-mock:new")
        self.assertEqual(ec2.plan(updated, Path(".")), (updated, []))

    def test_first_rollout_adds_persistent_storage_only_to_mock(self):
        base = "  mock:\n    build: !reset null\n    image: rikkei-mock:v1\n    environment:\n      OTHER: keep\n"
        config = ec2.configure_lms(base)
        self.assertIn("LMS_STATE_FILE: /campus/enrollments.json", config)
        self.assertIn("OTHER: keep", config)
        self.assertIn(":/campus", config)
        with self.assertRaises(RuntimeError):
            ec2.configure_lms(ORIGINAL)

    @patch("ec2.output")
    def test_smoke_checks_public_and_private_routes(self, output):
        output.side_effect = ["200"] * 4 + ["401", "403"]
        ec2.smoke()
        output.side_effect = ["200"] * 10
        with patch("ec2.time.sleep"), self.assertRaises(RuntimeError):
            ec2.smoke()


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        self.root = self.enter_patch("ROOT")
        self.override = self.enter_patch("OVERRIDE")
        self.override.read_text.return_value = ORIGINAL + "LMS_STATE_FILE:"
        self.enter_patch("configure_lms").return_value = "new"
        self.assets = self.enter_patch("verify_assets")
        self.enter_patch("plan").return_value = ("new", ["web"])
        self.backup = self.enter_patch("backup")
        self.enter_patch("authorize")
        self.head = self.enter_patch("check_head")
        self.replace = self.enter_patch("replace_override")
        self.rollout = self.enter_patch("rollout")
        self.smoke = self.enter_patch("smoke")

    def enter_patch(self, name):
        patcher = patch.object(ec2, name)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def test_backup_or_new_commit_stops_before_update(self):
        for step in (self.backup, self.head):
            with self.subTest(step=step), self.assertRaises(RuntimeError):
                step.side_effect = RuntimeError("stop")
                ec2.release(SHA, RUN, 1, Path("."))
            step.side_effect = None
            self.replace.assert_not_called()
            self.rollout.assert_not_called()

    def test_failed_smoke_restores_images_and_fails_job(self):
        self.smoke.side_effect = [RuntimeError("smoke failed"), None]
        with self.assertRaisesRegex(RuntimeError, "smoke failed"):
            ec2.release(SHA, RUN, 1, Path("."))
        self.assertEqual(self.replace.call_args_list, [call("new"), call(ORIGINAL + "LMS_STATE_FILE:")])
        self.assertEqual(self.rollout.call_args_list, [call(["web"]), call(["web"])])
        self.assertEqual(self.smoke.call_count, 2)

    def test_wrong_lms_html_rolls_back_even_when_http_is_200(self):
        self.assets.side_effect = RuntimeError("asset mismatch")
        with self.assertRaisesRegex(RuntimeError, "asset mismatch"):
            ec2.release(SHA, RUN, 1, Path("."))
        self.assertEqual(self.rollout.call_count, 2)


class PollingTests(unittest.TestCase):
    @patch("ec2.STATUS")
    @patch("ec2.authorize")
    @patch("ec2.output", return_value=SHA)
    @patch("ec2.github", return_value={"workflow_runs": [{"head_sha": SHA, "id": 123, "run_attempt": 2}]})
    def test_only_new_attempt_can_retry_and_ci_must_be_ready(self, github, output, authorize, status):
        status.read_text.return_value = f"failed {SHA} 123 2"
        self.assertIsNone(ec2.pending())
        authorize.assert_not_called()
        status.read_text.return_value = f"failed {SHA} 123 1"
        authorize.side_effect = PermissionError
        self.assertIsNone(ec2.pending())
        authorize.side_effect = None
        self.assertEqual(ec2.pending(), (SHA, RUN, 2))
        output.return_value = "b" * 40
        self.assertIsNone(ec2.pending())
