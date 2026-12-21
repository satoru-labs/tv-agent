#!/usr/bin/env python3
"""Audit an unsigned release. Sign locally only when a keystore and alias are given."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile

import speech
from speech import require, sha256

ROOT = Path(__file__).resolve().parents[1]
APK = ROOT / "app/build/outputs/apk/release/app-release-unsigned.apk"
SDK = Path(os.environ.get("ANDROID_HOME") or Path.home() / "Library/Android/sdk")
TOOLS = SDK / "build-tools/36.0.0"


def inspect(apk):
    require(apk.is_file(), "Build :app:assembleRelease first")
    require((TOOLS / "aapt").is_file(), "Set ANDROID_HOME and install build-tools;36.0.0")
    info = subprocess.check_output([TOOLS / "aapt", "dump", "badging", apk], text=True)
    version = re.search(r"^package: name='labs\.satoru\.tvagent' versionCode='\d+' versionName='([\w.-]+)'", info)
    require(version and "application-debuggable" not in info and "application-testOnly" not in info,
            "Expected a non-debuggable TV Agent release")
    permissions = set(re.findall(r"^uses-permission: name='([^']+)'", info, re.M))
    require(permissions == {"android.permission.INTERNET", "android.permission.RECORD_AUDIO"}, "Review the APK permissions")
    subprocess.run([TOOLS / "zipalign", "-c", "-P", "16", "4", apk], check=True)
    with zipfile.ZipFile(apk) as package:
        names = set(package.namelist())
        required = [ROOT / "LICENSE", ROOT / "THIRD_PARTY_NOTICES.md"]
        required += [ROOT / "licenses" / filename for filename in (
            "kotlin-NOTICE.txt", "onnxruntime-LICENSE.txt", "onnxruntime-ThirdPartyNotices.txt",
            "sherpa-onnx-dependencies.txt", "zxing-LICENSE.txt", "zxing-NOTICE.txt"
        )]
        for path in required:
            entry = "assets/legal/" + path.relative_to(ROOT).as_posix()
            require(entry in names and package.read(entry) == path.read_bytes(), f"Missing or stale {entry}")
        for filename in ("index.html", "app.js", "gcm.js", "LICENSE-noble.txt"):
            path = ROOT / "app/src/main/assets/pair" / filename
            require(package.read("assets/pair/" + path.name) == path.read_bytes(), f"Stale {path.name}")
        speech.inspect(package, speech.selected())
        native = {f"lib/{abi}/lib{lib}.so" for abi in ("arm64-v8a", "armeabi-v7a")
                  for lib in ("sherpa-onnx-jni", "onnxruntime")}
        require({n for n in names if n.startswith("lib/")} == native, "Review native libraries")
        require(not any(n.endswith((".pcm", ".wav", ".pending", ".keystore", ".jks")) for n in names),
                "Local-only file in release")
        for name in names:
            if name.endswith(".dex"):
                dex = package.read(name)
                require(not any(marker in dex for marker in (b"/LabActivity;", b"/LabDictationService;",
                                                             b"/VoiceSmoke;", b"/test/atlas/")),
                        "Test code in release")
    print("Release contents verified", version[1])
    return version[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--keystore", type=Path)
    parser.add_argument("--alias")
    parser.add_argument("--out", type=Path, default=ROOT / "dist")
    args = parser.parse_args()
    if bool(args.keystore) != bool(args.alias):
        parser.error("Provide both --keystore and --alias, or neither for a check only")
    version = inspect(APK)
    if not args.keystore:
        return
    require(args.keystore.is_file(), "Keystore not found")
    target = args.out / ("tv-agent-" + version)
    require(not target.exists(), f"Refusing to overwrite {target}")
    args.out.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=args.out) as tmp:
        staging = Path(tmp) / target.name
        staging.mkdir()
        signed = staging / (target.name + ".apk")
        sign = [TOOLS / "apksigner", "sign", "--ks", args.keystore, "--ks-key-alias", args.alias,
                "--v4-signing-enabled", "false", "--out", signed]
        for option, name in [("--ks-pass", "TV_AGENT_STORE_PASSWORD"), ("--key-pass", "TV_AGENT_KEY_PASSWORD")]:
            if name in os.environ:
                sign.extend([option, "env:" + name])
        subprocess.run([*sign, APK], check=True)
        report = subprocess.check_output([TOOLS / "apksigner", "verify", "--verbose", "--print-certs", signed],
                                         text=True)
        require("CN=Android Debug" not in report, "Use a dedicated release certificate")
        inspect(signed)
        (staging / "certificate.txt").write_text(report)
        with signed.open("rb") as stream:
            (staging / "SHA256SUMS").write_text(f"{sha256(stream)}  {signed.name}\n")
        staging.rename(target)
    print("Verified local output", target)


if __name__ == "__main__":
    main()
