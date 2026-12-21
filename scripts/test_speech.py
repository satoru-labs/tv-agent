"""Offline contract tests for externally supplied ASR profiles."""
import hashlib
import io
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import speech


class SpeechProfiles(unittest.TestCase):
    def example(self, name):
        path = speech.ROOT / "speech/examples" / (name + ".json")
        return speech.validate(json.loads(path.read_text()))

    def test_no_fallback_to_an_example_or_stale_local_profile(self):
        with tempfile.TemporaryDirectory() as tmp, patch.dict(os.environ):
            root = Path(tmp)
            external = root / "external.json"
            external.write_text(json.dumps(self.example("qwen3-asr-0.6b")))
            local = json.dumps(self.example("dolphin-small"))
            with patch.object(speech, "ROOT", root):
                os.environ.pop("TV_ASR_PROFILE", None)
                with self.assertRaises(SystemExit):
                    speech.selected()
                (root / ".local").mkdir()
                (root / ".local/asr.json").write_text(local)
                self.assertEqual(speech.selected()["adapter"], "dolphin-ctc")
                os.environ["TV_ASR_PROFILE"] = str(external)
                self.assertEqual(speech.selected()["adapter"], "qwen3-asr")
                external.unlink()
                with self.assertRaises(SystemExit):
                    speech.selected()

    def test_reject_unsafe_or_incomplete_profiles_before_fetch(self):
        for changes in ({"adapter": "unknown"}, {"source": "http://example.org/"},
                        {"source": "https://user:pass@example.org/"}, {"paddingMs": -1},
                        {"preload": "false"}, {"license": "unknown"}):
            with self.subTest(changes=changes), self.assertRaises(SystemExit):
                speech.validate(dict(self.example("dolphin-small"), **changes))
        for key in ("decoder.onnx", "tokenizer/vocab.json", "LICENSE", "README.md"):
            profile = self.example("qwen3-asr-0.6b")
            del profile["files"][key]
            with self.assertRaises(SystemExit):
                speech.validate(profile)
        profile = self.example("dolphin-small")
        profile["files"]["../model.onnx"] = profile["files"].pop("model.onnx")
        with self.assertRaises(SystemExit):
            speech.validate(profile)

    def test_offline_cache_never_redownloads_or_accepts_corruption(self):
        with tempfile.TemporaryDirectory() as tmp, patch("speech.subprocess.run") as network:
            file = Path(tmp) / "weights"
            with self.assertRaises(SystemExit):
                speech.fetch("https://example.org/model", file, "0" * 64, True)
            file.write_bytes(b"invalid")
            with self.assertRaises(SystemExit):
                speech.fetch("https://example.org/model", file, "0" * 64, False)
            network.assert_not_called()

    def test_interchangeable_ctc_layouts_keep_distinct_adapters(self):
        profile = self.example("zipformer-ctc-small-zh")
        other = self.example("dolphin-small")
        self.assertEqual(profile["adapter"], "zipformer-ctc")
        self.assertEqual(set(profile["files"]), set(other["files"]))
        self.assertNotIn(b"https://", speech.metadata(profile))
        for missing in ("model.onnx", "tokens.txt", "README.md", "LICENSE"):
            files = dict(profile["files"])
            del files[missing]
            with self.subTest(missing=missing), self.assertRaises(SystemExit):
                speech.validate(dict(profile, files=files))
        # Identical filenames and digests alone cannot establish decoder compatibility.
        with zipfile.ZipFile(io.BytesIO(), "w") as archive:
            for name in profile["files"]:
                archive.writestr("assets/speech/" + name, b"")
            wrong = dict(profile, adapter=other["adapter"])
            archive.writestr("assets/speech/profile.json", speech.metadata(wrong))
            with self.assertRaisesRegex(SystemExit, "Wrong ASR profile"):
                speech.inspect(archive, profile)

    def test_release_checks_metadata_nested_files_and_surplus_weights(self):
        profile = self.example("qwen3-asr-0.6b")
        files = {}
        for name, entry in profile["files"].items():
            content = b"---\nlicense: apache-2.0\n---\n" if name == "README.md" else name.encode()
            files[name] = content
            entry["sha256"] = hashlib.sha256(content).hexdigest()
        files["profile.json"] = speech.metadata(profile)
        self.assertNotIn(b"https://", files["profile.json"])

        def inspect(changes):
            with zipfile.ZipFile(io.BytesIO(), "w") as archive:
                for name, content in {**files, **changes}.items():
                    archive.writestr("assets/speech/" + name, content)
                speech.inspect(archive, profile)

        inspect({})
        for name in ("profile.json", "model.onnx", "tokenizer/merges.txt", "LICENSE"):
            with self.subTest(name=name), self.assertRaises(SystemExit):
                inspect({name: b"stale"})


if __name__ == "__main__":
    unittest.main()
