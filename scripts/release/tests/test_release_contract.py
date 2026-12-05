from __future__ import annotations

import base64
from datetime import datetime, timezone
import json
from pathlib import Path
import sys
import tempfile
import unittest
import subprocess


RELEASE_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(RELEASE_DIR))

from release_contract import ReleaseContractError, parse_release_tag, validate_release_bundle
from validate_release_source import validate_git_source


def bundle(**overrides: object) -> str:
    payload: dict[str, object] = {
        "schemaVersion": 1,
        "bundleType": "newshub-app-release",
        "keyStoreBase64": base64.b64encode(b"test-keystore").decode("ascii"),
        "storePassword": "store-pass",
        "keyAlias": "release",
        "keyPassword": "key-pass",
        "certificateSha256": "ab" * 32,
    }
    payload.update(overrides)
    return json.dumps(payload)


class ReleaseContractTest(unittest.TestCase):
    def test_cloud_build_detached_checkout_verifies_annotated_remote_tag(self) -> None:
        expected = "a" * 40
        tag_object = "b" * 40
        calls: list[list[str]] = []

        def run(command: list[str], **_kwargs: object) -> subprocess.CompletedProcess[str]:
            calls.append(command)
            if command[1:3] == ["rev-parse", "HEAD"]:
                output = expected + "\n"
            elif command[1:4] == ["remote", "get-url", "origin"]:
                output = "https://github.com/komicaviewer/NewsHub.git\n"
            else:
                output = (
                    f"{tag_object}\trefs/tags/v0.0.12\n"
                    f"{expected}\trefs/tags/v0.0.12^{{}}\n"
                )
            return subprocess.CompletedProcess(command, 0, stdout=output, stderr="")

        validate_git_source(Path("/workspace"), "v0.0.12", expected, run=run)
        self.assertIn("ls-remote", calls[-1])
        self.assertNotIn("rev-list", [item for command in calls for item in command])

    def test_remote_tag_must_match_event_commit_and_reviewed_origin(self) -> None:
        expected = "a" * 40

        def runner(origin: str, remote_sha: str):
            def run(command: list[str], **_kwargs: object) -> subprocess.CompletedProcess[str]:
                if command[1:3] == ["rev-parse", "HEAD"]:
                    output = expected + "\n"
                elif command[1:4] == ["remote", "get-url", "origin"]:
                    output = origin + "\n"
                else:
                    output = f"{remote_sha}\trefs/tags/v0.0.12\n"
                return subprocess.CompletedProcess(command, 0, stdout=output, stderr="")
            return run

        with self.assertRaisesRegex(ReleaseContractError, "reviewed NewsHub repository"):
            validate_git_source(
                Path("/workspace"), "v0.0.12", expected,
                run=runner("https://github.com/attacker/NewsHub", expected),
            )
        with self.assertRaisesRegex(ReleaseContractError, "does not resolve"):
            validate_git_source(
                Path("/workspace"), "v0.0.12", expected,
                run=runner("https://github.com/komicaviewer/NewsHub", "c" * 40),
            )

    def test_semver_maps_to_android_version(self) -> None:
        version = parse_release_tag("v2.34.56")
        self.assertEqual("2.34.56", version.version_name)
        self.assertEqual(2_034_056, version.version_code)

    def test_noncanonical_or_out_of_range_tag_is_rejected(self) -> None:
        for tag in ("0.0.12", "v0.00.12", "v0.0.0", "v0.1000.1", "v2101.0.0"):
            with self.subTest(tag=tag), self.assertRaises(ReleaseContractError):
                parse_release_tag(tag)

    def test_release_bundle_is_exact_and_decodes_keystore(self) -> None:
        credentials, key_store = validate_release_bundle(bundle())
        self.assertEqual(b"test-keystore", key_store)
        self.assertEqual("ab" * 32, credentials["certificateSha256"])

    def test_release_bundle_rejects_unknown_and_duplicate_keys(self) -> None:
        with self.assertRaises(ReleaseContractError):
            validate_release_bundle(bundle(extra="forbidden"))
        raw = bundle().replace('"schemaVersion": 1', '"schemaVersion": 1, "schemaVersion": 1')
        with self.assertRaises(ReleaseContractError):
            validate_release_bundle(raw)

    def test_cloud_build_contract_is_bounded_and_version_pinned(self) -> None:
        workflow = (RELEASE_DIR.parents[1] / "cloudbuild" / "release.yaml").read_text()
        self.assertIn("timeout: 1200s", workflow)
        self.assertIn("queueTtl: 300s", workflow)
        self.assertIn("machineType: E2_STANDARD_2", workflow)
        self.assertLess(
            workflow.index("validate-release-source"),
            workflow.index("materialize-version-pinned-signing-bundle"),
        )
        self.assertIn("certificate-and-digest", workflow)
        self.assertIn("_NEWSHUB_APP_SIGNING_CERT_SHA256", workflow)
        self.assertNotIn("/versions/latest", workflow)
        self.assertNotIn("retry", workflow.lower())


if __name__ == "__main__":
    unittest.main()
