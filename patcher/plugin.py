"""PureTok DEX plugin packager (.ptp): compiles Java against PureTok SDK and bundles manifest.json + classes.dex."""

from __future__ import annotations

import argparse
import json
import os
import subprocess
import tempfile
import zipfile
from typing import List, Optional

from . import toolchain

SDK_SRC = os.path.join(toolchain.ROOT, "sdk", "src")


def _collect_ext(folder: str, ext: str) -> List[str]:
    out: List[str] = []
    for dp, _, fns in os.walk(folder):
        for fn in fns:
            if fn.endswith(ext):
                out.append(os.path.join(dp, fn))
    return sorted(out)


def build_plugin(plugin_dir: str, out_path: Optional[str] = None, min_api: int = 23) -> str:
    manifest_path = os.path.join(plugin_dir, "manifest.json")
    java_dir = os.path.join(plugin_dir, "java")
    if not os.path.isfile(manifest_path):
        raise FileNotFoundError(f"Missing manifest.json in {plugin_dir}")
    if not os.path.isdir(java_dir):
        raise FileNotFoundError(f"Missing java/ folder in {plugin_dir}")

    with open(manifest_path, "r", encoding="utf-8") as f:
        manifest = json.load(f)
    for req in ("id", "name", "version", "author", "entry"):
        if not manifest.get(req):
            raise ValueError(f"manifest.json missing required field: {req}")

    java_files = _collect_ext(java_dir, ".java")
    if not java_files:
        raise RuntimeError(f"No .java files found under {java_dir}")

    with tempfile.TemporaryDirectory(prefix="puretok-plug-") as tmp:
        sdk_cls = os.path.join(tmp, "sdk_cls")
        plug_cls = os.path.join(tmp, "plug_cls")
        dex_out = os.path.join(tmp, "dex")
        os.makedirs(sdk_cls)
        os.makedirs(plug_cls)
        os.makedirs(dex_out)

        android_jar = toolchain.find_android_jar()
        d8_bin = toolchain.find_build_tool("d8")

        # Compile SDK separately so SDK classes are NOT bundled into plugin classes.dex
        sdk_files = _collect_ext(SDK_SRC, ".java")
        subprocess.run(
            ["javac", "-nowarn", "-source", "8", "-target", "8", "-cp", android_jar, "-d", sdk_cls] + sdk_files,
            check=True,
        )
        subprocess.run(
            ["javac", "-nowarn", "-source", "8", "-target", "8",
             "-cp", android_jar + os.pathsep + sdk_cls, "-d", plug_cls] + java_files,
            check=True,
        )
        cls_files = _collect_ext(plug_cls, ".class")
        subprocess.run(
            [d8_bin, "--min-api", str(min_api), "--lib", android_jar, "--classpath", sdk_cls,
             "--output", dex_out] + cls_files,
            check=True, stdout=subprocess.DEVNULL,
        )
        dex_path = os.path.join(dex_out, "classes.dex")

        if out_path is None:
            out_path = os.path.join(plugin_dir, f"{manifest['id']}.ptp")
        os.makedirs(os.path.dirname(os.path.abspath(out_path)), exist_ok=True)
        with zipfile.ZipFile(out_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
            zf.write(manifest_path, "manifest.json")
            zf.write(dex_path, "classes.dex")
            icon_path = os.path.join(plugin_dir, "icon.png")
            if os.path.isfile(icon_path):
                zf.write(icon_path, "icon.png")
    print(f"Built PureTok plugin -> {out_path}")
    return out_path


def main(argv: Optional[List[str]] = None) -> None:
    p = argparse.ArgumentParser(description="Package a PureTok DEX plugin (.ptp)")
    p.add_argument("dir", help="Plugin directory containing manifest.json and java/")
    p.add_argument("-o", "--out", help="Output .ptp path")
    args = p.parse_args(argv)
    build_plugin(args.dir, args.out)


if __name__ == "__main__":
    main()
