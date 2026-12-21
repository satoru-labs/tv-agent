"""Resolve one external ASR profile for Gradle, prefetch and release inspection."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from urllib.parse import urljoin, urlsplit

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".local/asr-cache"
STAGE = ROOT / "app/build/generated/asr/speech"
LAYOUTS = {
    "zipformer-ctc": {"model.onnx", "tokens.txt"},
    "dolphin-ctc": {"model.onnx", "tokens.txt"},
    "qwen3-asr": {"conv_frontend.onnx", "encoder.onnx", "decoder.onnx",
                  "tokenizer/merges.txt", "tokenizer/vocab.json", "tokenizer/tokenizer_config.json"},
}


def require(ok, message):
    if not ok:
        raise SystemExit(message)


def sha256(stream):
    digest = hashlib.sha256()
    for chunk in iter(lambda: stream.read(1024 * 1024), b""):
        digest.update(chunk)
    return digest.hexdigest()


def check_url(url):
    parts = urlsplit(url)
    require(parts.scheme == "https" and parts.hostname and parts.username is None
            and not parts.query and not parts.fragment and not any(c.isspace() for c in url),
            "ASR sources must be HTTPS URLs without credentials, query strings or fragments")


def validate(profile):
    require(isinstance(profile, dict) and set(profile) ==
            {"name", "adapter", "license", "paddingMs", "preload", "source", "files"}, "Invalid ASR profile fields")
    adapter = profile["adapter"]
    require(isinstance(adapter, str) and adapter in LAYOUTS, "Unsupported ASR adapter")
    require(isinstance(profile["name"], str) and profile["name"].strip() and
            profile["name"].isprintable(), "Invalid ASR name")
    require(isinstance(profile["preload"], bool), "ASR preload must be a boolean")
    require(type(profile["paddingMs"]) is int and 0 <= profile["paddingMs"] <= 1000,
            "ASR paddingMs must be an integer between 0 and 1000")
    require(profile["license"] == "Apache-2.0", "Review the speech model license")
    source = profile["source"]
    require(isinstance(source, str) and source.endswith("/"), "Expected an ASR source directory URL")
    check_url(source)
    files = profile["files"]
    require(isinstance(files, dict) and set(files) == LAYOUTS[adapter] | {"README.md", "LICENSE"},
            "Unexpected or missing ASR files for " + adapter)
    for name, entry in files.items():
        require(isinstance(entry, dict) and set(entry) == {"path", "sha256"} and
                isinstance(entry["path"], str) and entry["path"] and
                isinstance(entry["sha256"], str) and re.fullmatch("[0-9a-f]{64}", entry["sha256"]),
                "Invalid ASR source or digest for " + name)
        check_url(urljoin(source, entry["path"]))
    return profile


def selected():
    selection = os.environ.get("TV_ASR_PROFILE", ".local/asr.json")
    path = ROOT / selection
    require(path.is_file(), "Choose an ASR profile via TV_ASR_PROFILE or .local/asr.json. See docs/speech.md")
    try:
        return validate(json.loads(path.read_text(encoding="utf-8")))
    except (ValueError, OSError) as error:
        raise SystemExit(f"Cannot read ASR profile: {error}") from error


def metadata(profile):
    # Keep build URLs and local paths out of the APK.
    public = {k: profile[k] for k in ("name", "adapter", "paddingMs", "license", "preload")}
    return (json.dumps(public, ensure_ascii=False, sort_keys=True) + "\n").encode()


def fetch(url, target, digest, offline):
    def verify(file):
        with file.open("rb") as stream:
            require(sha256(stream) == digest, f"Unexpected SHA-256 for {target}. Remove it and fetch again.")

    if target.is_file():
        verify(target)
        return
    require(not offline, f"Missing offline input {target}. Run ./scripts/fetch-models.sh online.")
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
        part = Path(tmp) / "download"
        subprocess.run(["curl", "-q", "-fsSL", "--proto", "=https", "--proto-redir", "=https",
                        "--retry", "3", "--connect-timeout", "15", "-o", part, url], check=True)
        verify(part)
        part.replace(target)


def prepare(profile, offline=False):
    digest, library = (ROOT / "gradle/speech.sha256").read_text().split()
    aar = ROOT / library
    version = aar.stem.removeprefix("sherpa-onnx-")
    fetch(f"https://github.com/k2-fsa/sherpa-onnx/releases/download/v{version}/{aar.name}", aar, digest, offline)
    for name, entry in profile["files"].items():
        print(f"Checking {profile['name']} / {name}", flush=True)
        digest = entry["sha256"]
        fetch(urljoin(profile["source"], entry["path"]), CACHE / digest, digest, offline)
    card = CACHE / profile["files"]["README.md"]["sha256"]
    require(b"license: apache-2.0" in card.read_bytes().splitlines(), "Review the speech model card")

    # Replace the complete generated directory so switches cannot retain an old tokenizer or model.
    STAGE.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=STAGE.parent) as tmp:
        folder = Path(tmp) / "speech"
        for name, entry in profile["files"].items():
            dest = folder / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            src = CACHE / entry["sha256"]
            try:
                os.link(src, dest)
            except OSError:
                shutil.copyfile(src, dest)
        (folder / "profile.json").write_bytes(metadata(profile))
        if STAGE.exists():
            shutil.rmtree(STAGE)
        folder.rename(STAGE)


def inspect(package, profile):
    # A release must match the selected inputs, without trusting the generated files on disk.
    prefix = "assets/speech/"
    expected = {prefix + name for name in profile["files"]} | {prefix + "profile.json"}
    actual = [name for name in package.namelist() if name.startswith(prefix) or name.endswith(".onnx")]
    require(sorted(actual) == sorted(expected), "Unexpected or missing speech assets")
    require(package.read(prefix + "profile.json") == metadata(profile), "Wrong ASR profile in APK")
    for name, entry in profile["files"].items():
        with package.open(prefix + name) as stream:
            require(sha256(stream) == entry["sha256"], f"Unexpected ASR file: {name}")
    require(b"license: apache-2.0" in package.read(prefix + "README.md").splitlines(),
            "Review the speech model card")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    prepare(selected(), args.offline)
