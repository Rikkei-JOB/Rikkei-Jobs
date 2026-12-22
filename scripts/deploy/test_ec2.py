import unittest
from pathlib import Path
from unittest.mock import patch, call

import ec2

SHA = "a" * 40
RUN = "123"
ORIGINAL = "".join(f"    image: rikkei-{s}:old\n" for s in ec2.SERVICES) + "    image: redis:7-alpine\n"


class GateTests(unittest.TestCase):
    def test_ssh_rejects_shell_and_invalid_commits(self):
        self.assertEqual(ec2.command(f"deploy {SHA} {RUN}"), (SHA, RUN))
        for cmd in ("", "bash", "deploy test 123", f"deploy {SHA} 123; id", f"deploy {SHA} 123\n"):
            with self.subTest(cmd=cmd), self.assertRaises(ValueError):
                ec2.command(cmd)

    @patch("ec2.github")
    def test_only_current_push_with_all_required_checks_can_deploy(self, github):
        run = dict(event="push", head_branch="test", head_sha=SHA, head_repository={"full_name": ec2.REPO},
                   path=".github/workflows/ci.yml", status="in_progress")
        jobs = [dict(name=name, conclusion="success", status="completed") for name in ec2.REQUIRED]
        jobs.append(dict(name="Deploy production", conclusion=None, status="in_progress"))
        github.side_effect = [run, {"jobs": jobs}]
        ec2.authorize(SHA, RUN)
        for mismatch in (dict(event="pull_request"), dict(head_branch="main"), dict(head_sha="b" * 40),
                         dict(head_repository={"full_name": "fork/project"}), dict(status="completed"),
                         dict(path="other.yml")):
            with self.subTest(mismatch=mismatch), self.assertRaises(PermissionError):
                github.side_effect = [run | mismatch]
                ec2.authorize(SHA, RUN)
        for missing in range(len(jobs)):
            with self.subTest(missing=missing), self.assertRaises(PermissionError):
                github.side_effect = [run, {"jobs": jobs[:missing] + jobs[missing + 1:]}]
                ec2.authorize(SHA, RUN)

    @patch("ec2.output", return_value="b" * 40 + "\trefs/heads/test")
    def test_stale_run_rejected(self, _):
        with self.assertRaises(RuntimeError):
            ec2.check_head(SHA)


class ImageTests(unittest.TestCase):
    @patch("ec2.build")
    @patch("ec2.output")
    def test_only_changed_images_are_replaced(self, output, build):
        output.side_effect = ["old\nnew" if s == "web" else "same\nsame" for s in ec2.SERVICES]
        updated, services = ec2.plan(ORIGINAL, Path("."), SHA)
        self.assertEqual(services, ["web"])
        self.assertEqual(updated, ORIGINAL.replace("rikkei-web:old", f"rikkei-web:git-{SHA}"))
        self.assertEqual(build.call_count, len(ec2.SERVICES))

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
        self.override.read_text.return_value = ORIGINAL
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
                ec2.release(SHA, RUN, Path("."))
            step.side_effect = None
            self.replace.assert_not_called()
            self.rollout.assert_not_called()

    def test_failed_smoke_restores_images_and_fails_job(self):
        self.smoke.side_effect = [RuntimeError("smoke failed"), None]
        with self.assertRaisesRegex(RuntimeError, "smoke failed"):
            ec2.release(SHA, RUN, Path("."))
        self.assertEqual(self.replace.call_args_list, [call("new"), call(ORIGINAL)])
        self.assertEqual(self.rollout.call_args_list, [call(["web"]), call(["web"])])
        self.assertEqual(self.smoke.call_count, 2)
