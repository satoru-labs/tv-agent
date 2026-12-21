#!/usr/bin/env python3
"""Stage a key in private app storage over stdin. Never place it on an adb command line."""
import getpass
import os
import re
import subprocess
import sys

if len(sys.argv) != 2:
    raise SystemExit("Usage: scripts/zhipu.py ADB_SERIAL")
serial = sys.argv[1]
adb = ["adb", "-s", serial, "shell", "-T"]
pkg = "labs.satoru.tvagent"
if serial.startswith("emulator-") and subprocess.check_output(adb + ["getprop ro.kernel.qemu"]).strip() == b"1":
    pkg += ".lab"
elif subprocess.check_output(adb + ["getprop ro.boot.product.hardware.sku"]).strip() != b"KD-55X80L":
    raise SystemExit("Select the BRAVIA or an isolated emulator")
key = os.getenv("ZHIPU_API_KEY") or getpass.getpass("Zhipu key (hidden): ")
if not re.fullmatch(r"[A-Za-z0-9_-]{12,100}\.[A-Za-z0-9_-]{8,100}", key):
    raise SystemExit("Invalid key format")
cmd = ("umask 077 && mkdir -p files && cat > files/zhipu.tmp && chmod 600 files/zhipu.tmp "
       "&& mv files/zhipu.tmp files/zhipu.pending")
subprocess.run(adb + [f"run-as {pkg} sh -c '{cmd}'"], input=key.encode("ascii"), check=True)
print("Staged for Android Keystore import on service connection or next model call.")
