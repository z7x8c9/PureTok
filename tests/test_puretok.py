"""Lightweight unit checks for PureTok patcher modules and plugin packager."""

import os
import tempfile
import unittest
import zipfile

from patcher import axml, dexpatch, icon_gen, plugin


ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
APK_PATH = os.path.join(ROOT, "tiktok-48-1-3.apk")


class PureTokTests(unittest.TestCase):
    def test_icon_png_and_recolor(self):
        png = icon_gen.render_icon_png(112)
        self.assertTrue(png.startswith(b"\x89PNG"))
        if os.path.isfile(APK_PATH):
            with zipfile.ZipFile(APK_PATH) as z:
                orig = z.read("res/a/ape.xml")
            recolored = icon_gen.recolor_binary_xml_colors(orig)
            self.assertNotEqual(orig, recolored)
            self.assertEqual(len(orig), len(recolored))

    def test_axml_roundtrip_and_inject(self):
        if not os.path.isfile(APK_PATH):
            self.skipTest("tiktok-48-1-3.apk missing")
        with zipfile.ZipFile(APK_PATH) as z:
            raw = z.read("AndroidManifest.xml")
        doc = axml.AxmlDoc(raw)
        stats = doc.patch_puretok(("com.appsflyer.",), "PureTok")
        self.assertGreaterEqual(stats["labeled"], 2)
        self.assertEqual(stats["injected"], 2)
        out = doc.to_bytes()
        doc2 = axml.AxmlDoc(out)
        self.assertIn("app.puretok.core.PureProvider", doc2.strings)
        self.assertIn("app.puretok.ui.PureSettingsActivity", doc2.strings)
        self.assertIn("android.permission.REQUEST_INSTALL_PACKAGES", doc2.strings)
        self.assertIn("PureTok", doc2.strings)

    def test_smali_call_rewrite(self):
        smali = (
            ".class public Ltest/Demo;\n"
            ".method public test(Landroid/hardware/SensorManager;)V\n"
            "    invoke-virtual {p1, v0}, Landroid/hardware/SensorManager;->getDefaultSensor(I)Landroid/hardware/Sensor;\n"
            "    invoke-static {v0, v1}, Lcom/ss/android/common/applog/AppLog;->onEvent(Landroid/content/Context;Ljava/lang/String;)V\n"
            "    invoke-virtual {v0, v1}, Landroid/content/ClipboardManager;->setPrimaryClip(Landroid/content/ClipData;)V\n"
            "    return-void\n"
            ".end method\n"
        )
        patched, cnt = dexpatch._rewrite_smali_calls(smali)
        self.assertEqual(cnt, 3)
        self.assertIn("Lapp/puretok/core/SensorGuard;->getDefaultSensor", patched)
        self.assertIn("Lapp/puretok/core/TelemetryGuard;->oldAppLogOnEvent2", patched)
        self.assertIn("Lapp/puretok/core/ShareGuard;->onSetPrimaryClip", patched)

    def test_share_package_patch(self):
        smali = (
            ".class public Lcom/ss/android/ugc/aweme/share/improve/pkg/AwemeSharePackage;\n"
            ".method public constructor <init>(LX/0LxD;)V\n"
            "    .registers 2\n"
            "    return-void\n"
            ".end method\n"
        )
        patched, cnt = dexpatch._patch_share_package(smali)
        self.assertEqual(cnt, 1)
        self.assertIn("Lapp/puretok/core/ShareGuard;->onSharePackage", patched)

    def test_plugin_build(self):
        with tempfile.TemporaryDirectory() as tmp:
            out = os.path.join(tmp, "hello.ptp")
            plugin.build_plugin(os.path.join(ROOT, "examples", "hello-puretok"), out_path=out)
            with zipfile.ZipFile(out) as z:
                self.assertEqual(set(z.namelist()), {"manifest.json", "classes.dex"})
                dex = z.read("classes.dex")
                import struct
                class_sz = struct.unpack_from("<I", dex, 96)[0]
                self.assertEqual(class_sz, 2)  # HelloPlugin and HelloPlugin$1 only, no SDK classes


if __name__ == "__main__":
    unittest.main()
