"""Offline checks for publishing and signing setup. No credentials or network calls."""
import hashlib
import io
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import configure_release_signing as signing
import publish_release as release


class ReleaseTests(unittest.TestCase):
    def test_environment_requires_only_main_and_no_tags(self):
        def api(*args):
            endpoint = args[1]
            if endpoint.endswith("deployment-branch-policies"):
                return json.dumps({"total_count": 1, "branch_policies": [rule]})
            if endpoint.endswith("/release"):
                return '{"deployment_branch_policy":{"custom_branch_policies":true}}'
            return '{"total_count":1,"environments":[{"name":"release"}]}'

        with patch.object(signing, "gh", side_effect=api):
            for rule in ({"type": "branch", "name": "*"}, {"type": "tag", "name": "main"}):
                with self.assertRaises(SystemExit):
                    signing.prepare_environment()
            rule = {"type": "branch", "name": "main"}
            signing.prepare_environment()

    def test_remote_state_peels_annotated_tags(self):
        refs = "sha\trefs/heads/main\ntag\trefs/tags/v1.0.4\nsha\trefs/tags/v1.0.4^{}\n"
        with patch.object(release, "run", return_value=refs):
            self.assertEqual(("sha", "sha"), release.remote_state(["git"], "v1.0.4"))

    def test_rejects_non_manual_run_or_different_revision(self):
        env = {"GITHUB_ACTIONS": "true", "GITHUB_REPOSITORY": "LuuSir/Pocket-Favorites",
               "GITHUB_EVENT_NAME": "workflow_dispatch", "GITHUB_REF": "refs/heads/main",
               "GITHUB_SHA": "sha", "RELEASE_TAG": "v1.0.4"}
        with patch.dict(os.environ, env, clear=True):
            self.assertTrue(release.actions_release("sha", "v1.0.4"))
            for field in env.keys() - {"GITHUB_ACTIONS"}:
                with self.subTest(field=field), patch.dict(os.environ, {field: "changed"}):
                    with self.assertRaises(RuntimeError):
                        release.actions_release("sha", "v1.0.4")

    def simulate_release(self, failure=None):
        sent = []
        def respond(request, timeout):
            sent.append((request.method, request.full_url))
            if request.method == "GET":
                body = [{"tag_name": "v1.0.4", "draft": False}] if failure == "published" else []
            elif request.full_url.endswith("/git/refs"):
                body = {}
            elif request.full_url.endswith("/releases"):
                self.assertTrue(json.loads(request.data)["draft"])
                body = {"id": 1, "upload_url": "https://uploads.github.com/assets{?name}"}
            elif request.method == "PATCH":
                body = {"draft": False, "html_url": "verified"}
            else:
                digest = "invalid" if failure == "digest" else hashlib.sha256(request.data).hexdigest()
                body = {"size": len(request.data), "digest": "sha256:" + digest}
            return io.BytesIO(json.dumps(body).encode())

        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "fixture"
            path.write_text("test")
            argv = ["publish_release.py", "--tag", "v1.0.4", "--apk", str(path),
                    "--build-tools", directory, "--notes", str(path)]
            states = [("sha", None), ("new" if failure == "moved" else "sha", "sha")]
            with patch("sys.argv", argv), patch.object(release, "verify_apk", return_value={"sha256": hashlib.sha256(b"test").hexdigest()}), \
                    patch.object(release, "run", return_value="sha"), patch.object(release, "actions_release", return_value=True), \
                    patch.object(release, "remote_state", side_effect=states), patch.dict(os.environ, {"GH_TOKEN": "fixture"}), \
                    patch("urllib.request.urlopen", side_effect=respond), patch("builtins.print"):
                if failure:
                    with self.assertRaises(RuntimeError):
                        release.main()
                else:
                    release.main()
        return [method for method, _ in sent]

    def test_only_publish_after_both_uploads_are_verified_and_refs_still_match(self):
        self.assertEqual(["GET", "POST", "POST", "POST", "POST", "PATCH"], self.simulate_release())
        self.assertEqual(["GET"], self.simulate_release("published"))
        self.assertNotIn("PATCH", self.simulate_release("digest"))
        self.assertNotIn("PATCH", self.simulate_release("moved"))
