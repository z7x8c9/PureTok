"""Cross-platform Android SDK & apktool-cli toolchain resolver for local Windows and GitHub Actions."""

from __future__ import annotations

import os
import shutil
import subprocess
import urllib.request
from typing import Optional

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
APKTOOL_URL = "https://repo1.maven.org/maven2/org/apktool/apktool-cli/3.0.3/apktool-cli-3.0.3.jar"
APKTOOL_JAR = os.path.join(ROOT, "tools", "apktool-cli.jar")


def find_sdk_root() -> str:
    candidates = [
        os.environ.get("ANDROID_HOME"),
        os.environ.get("ANDROID_SDK_ROOT"),
        r"C:\Android\sdk",
        os.path.join(os.path.expanduser("~"), "AppData", "Local", "Android", "Sdk"),
        "/usr/local/lib/android/sdk",
        os.path.join(os.path.expanduser("~"), "Android", "Sdk"),
    ]
    for path in candidates:
        if path and os.path.isdir(path):
            return path
    raise RuntimeError("Android SDK not found. Set ANDROID_HOME or ANDROID_SDK_ROOT.")


def _latest_subdir(parent: str) -> str:
    if not os.path.isdir(parent):
        raise RuntimeError(f"Directory missing in Android SDK: {parent}")
    entries = sorted(
        (d for d in os.listdir(parent) if os.path.isdir(os.path.join(parent, d))),
        reverse=True,
    )
    if not entries:
        raise RuntimeError(f"No versions found under {parent}")
    return os.path.join(parent, entries[0])


def find_android_jar() -> str:
    sdk = find_sdk_root()
    platforms = os.path.join(sdk, "platforms")
    for ver in ("android-35", "android-34", "android-36", "android-33"):
        p = os.path.join(platforms, ver, "android.jar")
        if os.path.isfile(p):
            return p
    latest = _latest_subdir(platforms)
    jar = os.path.join(latest, "android.jar")
    if not os.path.isfile(jar):
        raise RuntimeError(f"android.jar not found under {platforms}")
    return jar


def find_build_tool(name: str) -> str:
    sdk = find_sdk_root()
    bt_dir = _latest_subdir(os.path.join(sdk, "build-tools"))
    exts = (".bat", ".exe", "") if os.name == "nt" else ("",)
    for ext in exts:
        p = os.path.join(bt_dir, name + ext)
        if os.path.isfile(p):
            return p
    found = shutil.which(name)
    if found:
        return found
    raise RuntimeError(f"Build tool '{name}' not found under {bt_dir}")


def ensure_apktool_jar() -> str:
    if os.path.isfile(APKTOOL_JAR):
        return APKTOOL_JAR
    os.makedirs(os.path.dirname(APKTOOL_JAR), exist_ok=True)
    tmp = APKTOOL_JAR + ".part"
    print(f"==> Fetching apktool-cli-3.0.3.jar into {APKTOOL_JAR}", flush=True)
    with urllib.request.urlopen(APKTOOL_URL) as resp, open(tmp, "wb") as out:
        shutil.copyfileobj(resp, out)
    os.replace(tmp, APKTOOL_JAR)
    return APKTOOL_JAR


def ensure_debug_keystore(path: Optional[str] = None) -> str:
    ks = path or os.path.join(os.path.expanduser("~"), ".android", "debug.keystore")
    if os.path.isfile(ks):
        return ks
    os.makedirs(os.path.dirname(os.path.abspath(ks)), exist_ok=True)
    subprocess.run(
        [
            "keytool", "-genkeypair", "-v",
            "-keystore", ks,
            "-storepass", "android",
            "-alias", "androiddebugkey",
            "-keypass", "android",
            "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
            "-dname", "CN=PureTok Debug,O=PureTok,C=US",
        ],
        check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
    )
    return ks
