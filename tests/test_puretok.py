"""Lightweight unit checks for PureTok patcher modules and plugin packager."""

import os
import subprocess
import tempfile
import unittest
import zipfile

from patcher import axml, dexpatch, icon_gen, plugin, toolchain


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
            "    invoke-virtual {v0}, Ljava/net/URL;->openConnection()Ljava/net/URLConnection;\n"
            "    return-void\n"
            ".end method\n"
        )
        patched, cnt = dexpatch._rewrite_smali_calls(smali)
        self.assertEqual(cnt, 4)
        self.assertIn("Lapp/puretok/core/SensorGuard;->getDefaultSensor", patched)
        self.assertIn("Lapp/puretok/core/TelemetryGuard;->oldAppLogOnEvent2", patched)
        self.assertIn("Lapp/puretok/core/ShareGuard;->onSetPrimaryClip", patched)
        self.assertIn("Lapp/puretok/core/NetGuard;->openConnection(Ljava/net/URL;)Ljava/net/URLConnection;", patched)

    def test_ss_http_call_patch(self):
        smali = (
            ".class public Lcom/bytedance/retrofit2/SsHttpCall;\n"
            ".method public getResponseWithInterceptorChain()LX/0AsR;\n"
            "    .registers 10\n"
            "    return-object v0\n"
            ".end method\n"
        )
        patched, cnt = dexpatch._patch_ss_http_call(smali)
        self.assertEqual(cnt, 1)
        self.assertIn("Lapp/puretok/core/NetGuard;->checkRetrofitCall(Ljava/lang/Object;)V", patched)

    def test_netguard_url_matching(self):
        with tempfile.TemporaryDirectory() as tmp:
            android_jar = toolchain.find_android_jar()
            cls_dir = os.path.join(tmp, "cls")
            os.makedirs(cls_dir, exist_ok=True)
            probe = os.path.join(tmp, "Probe.java")
            with open(probe, "w", encoding="utf-8") as f:
                f.write(
                    "import app.puretok.core.NetGuard;\n"
                    "public class Probe {\n"
                    "  public static void main(String[] a) {\n"
                    "    String[] blk = {\n"
                    "      \"https://log-va.tiktokv.com/service/2/app_log/\",\n"
                    "      \"https://mon-sg.byteoversea.com/monitor/collect/batch/\",\n"
                    "      \"https://mcs.tiktok.com/v1/list\",\n"
                    "      \"https://analytics.tiktok.com/api/v2\",\n"
                    "      \"https://app-measurement.com/a\",\n"
                    "      \"https://o123.ingest.sentry.io/api/1/store/\",\n"
                    "      \"https://api16-normal.tiktokv.com/service/2/app_log/\"\n"
                    "    };\n"
                    "    String[] ok = {\n"
                    "      \"https://api16-normal-c-useast1a.tiktokv.com/aweme/v1/feed/\",\n"
                    "      \"https://mssdk16-normal.tiktokv.com/get_token\",\n"
                    "      \"https://login.tiktok.com/passport/user/login/\",\n"
                    "      \"https://v16m.tiktokcdn.com/video.mp4\",\n"
                    "      \"https://api.github.com/repos/z7x8c9/PureTok/releases/latest\"\n"
                    "    };\n"
                    "    for (String u : blk) if (!NetGuard.isBlockedUrl(u)) throw new AssertionError(\"missed: \" + u);\n"
                    "    for (String u : ok) if (NetGuard.isBlockedUrl(u)) throw new AssertionError(\"false positive: \" + u);\n"
                    "  }\n"
                    "}\n"
                )
            subprocess.run(
                [
                    "javac", "-cp", android_jar, "-d", cls_dir,
                    os.path.join(ROOT, "runtime", "java", "app", "puretok", "core", "NetGuard.java"),
                    os.path.join(ROOT, "runtime", "java", "app", "puretok", "core", "PureConfig.java"),
                    os.path.join(ROOT, "runtime", "java", "app", "puretok", "core", "Diary.java"),
                    probe,
                ],
                check=True,
            )
            subprocess.run(["java", "-cp", f"{cls_dir}{os.pathsep}{android_jar}", "Probe"], check=True)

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
