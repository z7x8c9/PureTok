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

    def test_fast_dex_rewriter_calls_and_specials(self):
        apktool_jar = toolchain.ensure_apktool_jar()
        with tempfile.TemporaryDirectory() as tmp:
            smali_dir = os.path.join(tmp, "smali")
            os.makedirs(smali_dir)
            fixtures = {
                "Demo.smali": (
                    ".class public Ltest/Demo;\n"
                    ".super Ljava/lang/Object;\n"
                    ".method public test(Landroid/hardware/SensorManager;)V\n"
                    "    .registers 4\n"
                    "    const/4 v0, 0x1\n"
                    "    invoke-virtual {p1, v0}, Landroid/hardware/SensorManager;->getDefaultSensor(I)Landroid/hardware/Sensor;\n"
                    "    invoke-static {v0, v1}, Lcom/ss/android/common/applog/AppLog;->onEvent(Landroid/content/Context;Ljava/lang/String;)V\n"
                    "    invoke-virtual {v0, v1}, Landroid/content/ClipboardManager;->setPrimaryClip(Landroid/content/ClipData;)V\n"
                    "    invoke-virtual {v0}, Ljava/net/URL;->openConnection()Ljava/net/URLConnection;\n"
                    "    return-void\n"
                    ".end method\n"
                ),
                "GoogleAuth.smali": (
                    ".class public Lcom/bytedance/lobby/google/GoogleAuth;\n"
                    ".super Ljava/lang/Object;\n"
                    ".method public final isAvailable()Z\n"
                    "    .registers 2\n"
                    "    const/4 v0, 0x1\n"
                    "    return v0\n"
                    ".end method\n"
                ),
                "PollCell.smali": (
                    ".class public Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/PollCell;\n"
                    ".super Ljava/lang/Object;\n"
                    ".method public B6(Lcom/ss/android/ugc/aweme/comment/model/PollInfo;)I\n"
                    "    .registers 4\n"
                    "    iget-object v0, p1, Lcom/ss/android/ugc/aweme/comment/model/PollInfo;->userPollOption:Ljava/lang/Integer;\n"
                    "    const/4 v0, 0x0\n"
                    "    return v0\n"
                    ".end method\n"
                ),
                "AwemeSharePackage.smali": (
                    ".class public Lcom/ss/android/ugc/aweme/share/improve/pkg/AwemeSharePackage;\n"
                    ".super Ljava/lang/Object;\n"
                    ".method public constructor <init>(Ljava/lang/Object;)V\n"
                    "    .registers 3\n"
                    "    return-void\n"
                    ".end method\n"
                ),
                "SsHttpCall.smali": (
                    ".class public Lcom/bytedance/retrofit2/SsHttpCall;\n"
                    ".super Ljava/lang/Object;\n"
                    ".method public getResponseWithInterceptorChain()LX/0AsR;\n"
                    "    .registers 4\n"
                    "    const/4 v0, 0x0\n"
                    "    return-object v0\n"
                    ".end method\n"
                ),
                "SettingsManager.smali": (
                    ".class public Lcom/bytedance/ies/abmock/SettingsManager;\n"
                    ".super Ljava/lang/Object;\n"
                    ".method public static LIZ(Ljava/lang/String;Z)Z\n"
                    "    .registers 4\n"
                    "    return p1\n"
                    ".end method\n"
                ),
                "Ms4m.smali": (
                    ".class public Lms4/m;\n"
                    ".super Ljava/lang/Object;\n"
                    ".method public LJFF(DILjava/lang/String;Z)D\n"
                    "    .registers 8\n"
                    "    return-wide p1\n"
                    ".end method\n"
                ),
                "Cell1KY1.smali": (
                    ".class public LX/1KY1;\n"
                    ".super Ljava/lang/Object;\n"
                    ".method public static LIZ(LX/0pIb;ZZLX/009E;I)V\n"
                    "    .registers 14\n"
                    "    const v0, 0x7f112cdc\n"
                    "    invoke-static {v0, p3}, LX/01FE;->LIZIZ(ILX/009E;)Ljava/lang/String;\n"
                    "    new-instance v0, Lkotlin/jvm/internal/AwS449S0200000_24_I1;\n"
                    "    const/4 v2, 0x0\n"
                    "    const/16 v3, 0x53\n"
                    "    invoke-direct {v0, p0, v2, v3}, Lkotlin/jvm/internal/AwS449S0200000_24_I1;-><init>(LX/0pIb;Landroid/content/Context;I)V\n"
                    "    new-instance v0, Lkotlin/jvm/internal/AwS1S0121000_37_I1;\n"
                    "    const/16 v9, 0x0\n"
                    "    move-object v4, v0\n"
                    "    move-object v5, p0\n"
                    "    move v6, p1\n"
                    "    move v7, p2\n"
                    "    move v8, p4\n"
                    "    invoke-direct/range {v4 .. v9}, Lkotlin/jvm/internal/AwS1S0121000_37_I1;-><init>(LX/0pIb;ZZII)V\n"
                    "    return-void\n"
                    ".end method\n"
                ),
                "Group1KYH.smali": (
                    ".class public LX/1KYH;\n"
                    ".super Ljava/lang/Object;\n"
                    ".method public static LJIIIZ(LX/1S9o;ZZLX/009E;I)V\n"
                    "    .registers 12\n"
                    "    move v0, p1\n"
                    "    const/4 v1, 0x0\n"
                    "    const/4 v2, 0x0\n"
                    "    move-object v3, p3\n"
                    "    move v4, p4\n"
                    "    const/4 v5, 0x0\n"
                    "    invoke-static/range {v0 .. v5}, LX/1KYO;->LIZIZ(ZZLcom/ss/android/ugc/aweme/setting/ui/rvmpcompose/group/content/cell/ContentPreferenceVM;LX/009E;II)V\n"
                    "    return-void\n"
                    ".end method\n"
                    ".method public static LIZLLL(LX/1S9n;ZZLjava/lang/String;LX/009E;II)V\n"
                    "    .registers 21\n"
                    "    invoke-static/range {p0 .. p5}, LX/1KYO;->LIZIZ(ZZLcom/ss/android/ugc/aweme/setting/ui/rvmpcompose/group/content/cell/ContentPreferenceVM;LX/009E;II)V\n"
                    "    return-void\n"
                    ".end method\n"
                ),
            }
            for fn, src in fixtures.items():
                with open(os.path.join(smali_dir, fn), "w", encoding="utf-8") as f:
                    f.write(src)

            dex_path = os.path.join(tmp, "test.dex")
            subprocess.run(
                ["java", "-cp", apktool_jar, "com.android.tools.smali.smali.Main", "a", "--api", "23", smali_dir, "-o", dex_path],
                check=True,
            )
            with open(dex_path, "rb") as f:
                raw_dex = f.read()

            res = dexpatch.patch_batch_fast([("classes.dex", raw_dex)], 23, None, 2)
            patched_dex, cnt = res["classes.dex"]
            self.assertGreaterEqual(cnt, 13)  # 4 calls + GoogleAuth + PollCell + SharePkg + SsHttpCall + 2 AB + 1KY1 + 2x 1KYH

            out_dex = os.path.join(tmp, "patched.dex")
            out_smali = os.path.join(tmp, "out_smali")
            with open(out_dex, "wb") as f:
                f.write(patched_dex)
            subprocess.run(
                ["java", "-cp", apktool_jar, "com.android.tools.smali.baksmali.Main", "d", "--api", "23", out_dex, "-o", out_smali],
                check=True,
            )

            all_smali = ""
            for dp, _, fns in os.walk(out_smali):
                for fn in fns:
                    if fn.endswith(".smali"):
                        with open(os.path.join(dp, fn), "r", encoding="utf-8") as f:
                            all_smali += f.read() + "\n"

            self.assertIn("Lapp/puretok/core/SensorGuard;->getDefaultSensor", all_smali)
            self.assertIn("Lapp/puretok/core/TelemetryGuard;->oldAppLogOnEvent2", all_smali)
            self.assertIn("Lapp/puretok/core/ShareGuard;->onSetPrimaryClip", all_smali)
            self.assertIn("Lapp/puretok/core/NetGuard;->openConnection(Ljava/net/URL;)Ljava/net/URLConnection;", all_smali)
            self.assertIn("Lapp/puretok/core/NetGuard;->checkRetrofitCall(Ljava/lang/Object;)V", all_smali)
            self.assertIn("Lapp/puretok/core/ShareGuard;->onSharePackage(Ljava/lang/Object;)V", all_smali)
            self.assertIn("Lapp/puretok/core/FlagsGuard;->pollOptionPeek(", all_smali)
            self.assertIn("Lapp/puretok/core/FlagsGuard;->checkBool(Ljava/lang/String;)Ljava/lang/Boolean;", all_smali)
            self.assertIn("Lapp/puretok/core/FlagsGuard;->checkDouble(Ljava/lang/String;)Ljava/lang/Double;", all_smali)
            self.assertIn(".method public static puretok(LX/0pIb;ZZLX/009E;I)V", all_smali)
            self.assertIn("Lapp/puretok/core/PureSettingsRow;->title()Ljava/lang/String;", all_smali)
            self.assertIn("Lapp/puretok/core/PureSettingsRow;->onClick(Landroid/content/Context;)Ljava/lang/Object;", all_smali)
            self.assertIn("Lapp/puretok/core/PureSettingsRow;->again(Ljava/lang/Object;ZZI)Ljava/lang/Object;", all_smali)
            self.assertIn("Lapp/puretok/core/PureSettingsRow;->draw(ZZLjava/lang/Object;Ljava/lang/Object;)Z", all_smali)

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
                    "      \"https://log-va.tiktokv.com/service/2/device_register/\",\n"
                    "      \"https://log-va.tiktokv.com/service/2/device_update/\",\n"
                    "      \"https://log-va.tiktokv.com/service/2/dsign/\",\n"
                    "      \"https://log-va.tiktokv.com/service/2/app_alert_check/\",\n"
                    "      \"https://api16-normal-c-useast1a.tiktokv.com/aweme/v1/feed/\",\n"
                    "      \"https://api16-normal-c-useast1a.tiktokv.com/comment/list/\",\n"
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

    def test_flagsguard_hq_upload(self):
        with tempfile.TemporaryDirectory() as tmp:
            android_jar = toolchain.find_android_jar()
            cls_dir = os.path.join(tmp, "cls")
            os.makedirs(cls_dir, exist_ok=True)
            poll_dir = os.path.join(tmp, "com", "ss", "android", "ugc", "aweme", "comment", "model")
            os.makedirs(poll_dir, exist_ok=True)
            with open(os.path.join(poll_dir, "PollInfo.java"), "w", encoding="utf-8") as f:
                f.write("package com.ss.android.ugc.aweme.comment.model; public class PollInfo { public Integer userPollOption; }\n")
            plug_dir = os.path.join(tmp, "app", "puretok", "core")
            os.makedirs(plug_dir, exist_ok=True)
            with open(os.path.join(plug_dir, "PluginManager.java"), "w", encoding="utf-8") as f:
                f.write("package app.puretok.core; public class PluginManager { public static Object dispatchExperiment(String k, Object c) { return null; } }\n")
            probe = os.path.join(tmp, "FlagsProbe.java")
            with open(probe, "w", encoding="utf-8") as f:
                f.write(
                    "import app.puretok.core.FlagsGuard;\n"
                    "public class FlagsProbe {\n"
                    "  public static void main(String[] a) {\n"
                    "    if (!Boolean.FALSE.equals(FlagsGuard.checkBool(\"enable_creative_byte_bench\"))) throw new AssertionError(\"bytebench\");\n"
                    "    if (!Boolean.TRUE.equals(FlagsGuard.checkBool(\"enable_high_quality_video\"))) throw new AssertionError(\"hd btn\");\n"
                    "    if (!Boolean.TRUE.equals(FlagsGuard.checkBool(\"enable_default_open_hd_video_switch\"))) throw new AssertionError(\"hd default\");\n"
                    "    if (FlagsGuard.checkInt(\"upload_video_size_index\") != 4) throw new AssertionError(\"upload idx\");\n"
                    "    if (FlagsGuard.checkInt(\"compile_video_size_index\") != 7) throw new AssertionError(\"compile idx\");\n"
                    "    if (FlagsGuard.checkInt(\"bitrate_of_recode_threshold\") != 50000000) throw new AssertionError(\"recode\");\n"
                    "    if (Float.compare(FlagsGuard.checkFloat(\"synthetic_video_bitrate\"), 5.0f) != 0) throw new AssertionError(\"bitrate\");\n"
                    "    if (FlagsGuard.checkLong(\"synthetic_video_maxrate\") != 35000000L) throw new AssertionError(\"maxrate\");\n"
                    "  }\n"
                    "}\n"
                )
            subprocess.run(
                [
                    "javac", "-cp", android_jar, "-d", cls_dir,
                    os.path.join(poll_dir, "PollInfo.java"),
                    os.path.join(plug_dir, "PluginManager.java"),
                    os.path.join(ROOT, "runtime", "java", "app", "puretok", "core", "FlagsGuard.java"),
                    os.path.join(ROOT, "runtime", "java", "app", "puretok", "core", "PureConfig.java"),
                    os.path.join(ROOT, "runtime", "java", "app", "puretok", "core", "Diary.java"),
                    probe,
                ],
                check=True,
            )
            subprocess.run(["java", "-cp", f"{cls_dir}{os.pathsep}{android_jar}", "FlagsProbe"], check=True)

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
