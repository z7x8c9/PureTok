"""Bytecode-level DEX scanner & smali rewriter for PureTok (TikTok 48.1.3)."""

from __future__ import annotations

import hashlib
import os
import re
import shutil
import struct
import subprocess
import tempfile
from typing import Dict, List, Optional, Set, Tuple

from . import toolchain

# Exact 35c / 3rc call-site rewrites:
# (owner, method_name, orig_descriptor, is_static_orig, target_class, target_method, target_descriptor)
REWRITES: List[Tuple[str, str, str, bool, str, str, str]] = [
    # ---- SensorManager -> SensorGuard (accelerometer / gyro / mag / step telemetry & battery) ----
    ("Landroid/hardware/SensorManager;", "getDefaultSensor", "(I)Landroid/hardware/Sensor;", False,
     "Lapp/puretok/core/SensorGuard;", "getDefaultSensor", "(Landroid/hardware/SensorManager;I)Landroid/hardware/Sensor;"),
    ("Landroid/hardware/SensorManager;", "getDefaultSensor", "(IZ)Landroid/hardware/Sensor;", False,
     "Lapp/puretok/core/SensorGuard;", "getDefaultSensor", "(Landroid/hardware/SensorManager;IZ)Landroid/hardware/Sensor;"),
    ("Landroid/hardware/SensorManager;", "getSensorList", "(I)Ljava/util/List;", False,
     "Lapp/puretok/core/SensorGuard;", "getSensorList", "(Landroid/hardware/SensorManager;I)Ljava/util/List;"),
    ("Landroid/hardware/SensorManager;", "registerListener", "(Landroid/hardware/SensorEventListener;Landroid/hardware/Sensor;I)Z", False,
     "Lapp/puretok/core/SensorGuard;", "registerListener", "(Landroid/hardware/SensorManager;Landroid/hardware/SensorEventListener;Landroid/hardware/Sensor;I)Z"),
    ("Landroid/hardware/SensorManager;", "registerListener", "(Landroid/hardware/SensorEventListener;Landroid/hardware/Sensor;ILandroid/os/Handler;)Z", False,
     "Lapp/puretok/core/SensorGuard;", "registerListener", "(Landroid/hardware/SensorManager;Landroid/hardware/SensorEventListener;Landroid/hardware/Sensor;ILandroid/os/Handler;)Z"),
    ("Landroid/hardware/SensorManager;", "registerListener", "(Landroid/hardware/SensorEventListener;Landroid/hardware/Sensor;II)Z", False,
     "Lapp/puretok/core/SensorGuard;", "registerListener", "(Landroid/hardware/SensorManager;Landroid/hardware/SensorEventListener;Landroid/hardware/Sensor;II)Z"),
    ("Landroid/hardware/SensorManager;", "registerListener", "(Landroid/hardware/SensorEventListener;Landroid/hardware/Sensor;IILandroid/os/Handler;)Z", False,
     "Lapp/puretok/core/SensorGuard;", "registerListener", "(Landroid/hardware/SensorManager;Landroid/hardware/SensorEventListener;Landroid/hardware/Sensor;IILandroid/os/Handler;)Z"),

    # ---- TelephonyManager / SubscriptionManager -> RegionGuard ----
    ("Landroid/telephony/TelephonyManager;", "getSimCountryIso", "()Ljava/lang/String;", False,
     "Lapp/puretok/core/RegionGuard;", "getSimCountryIso", "(Landroid/telephony/TelephonyManager;)Ljava/lang/String;"),
    ("Landroid/telephony/TelephonyManager;", "getNetworkCountryIso", "()Ljava/lang/String;", False,
     "Lapp/puretok/core/RegionGuard;", "getNetworkCountryIso", "(Landroid/telephony/TelephonyManager;)Ljava/lang/String;"),
    ("Landroid/telephony/TelephonyManager;", "getSimOperator", "()Ljava/lang/String;", False,
     "Lapp/puretok/core/RegionGuard;", "getSimOperator", "(Landroid/telephony/TelephonyManager;)Ljava/lang/String;"),
    ("Landroid/telephony/TelephonyManager;", "getNetworkOperator", "()Ljava/lang/String;", False,
     "Lapp/puretok/core/RegionGuard;", "getNetworkOperator", "(Landroid/telephony/TelephonyManager;)Ljava/lang/String;"),
    ("Landroid/telephony/TelephonyManager;", "getSimOperatorName", "()Ljava/lang/String;", False,
     "Lapp/puretok/core/RegionGuard;", "getSimOperatorName", "(Landroid/telephony/TelephonyManager;)Ljava/lang/String;"),
    ("Landroid/telephony/TelephonyManager;", "getNetworkOperatorName", "()Ljava/lang/String;", False,
     "Lapp/puretok/core/RegionGuard;", "getNetworkOperatorName", "(Landroid/telephony/TelephonyManager;)Ljava/lang/String;"),
    ("Landroid/telephony/TelephonyManager;", "getSimState", "()I", False,
     "Lapp/puretok/core/RegionGuard;", "getSimState", "(Landroid/telephony/TelephonyManager;)I"),
    ("Landroid/telephony/TelephonyManager;", "getSimState", "(I)I", False,
     "Lapp/puretok/core/RegionGuard;", "getSimState", "(Landroid/telephony/TelephonyManager;I)I"),
    ("Landroid/telephony/TelephonyManager;", "hasIccCard", "()Z", False,
     "Lapp/puretok/core/RegionGuard;", "hasIccCard", "(Landroid/telephony/TelephonyManager;)Z"),
    ("Landroid/telephony/TelephonyManager;", "isNetworkRoaming", "()Z", False,
     "Lapp/puretok/core/RegionGuard;", "isNetworkRoaming", "(Landroid/telephony/TelephonyManager;)Z"),
    ("Landroid/telephony/TelephonyManager;", "getPhoneCount", "()I", False,
     "Lapp/puretok/core/RegionGuard;", "getPhoneCount", "(Landroid/telephony/TelephonyManager;)I"),
    ("Landroid/telephony/TelephonyManager;", "getActiveModemCount", "()I", False,
     "Lapp/puretok/core/RegionGuard;", "getActiveModemCount", "(Landroid/telephony/TelephonyManager;)I"),
    ("Landroid/telephony/TelephonyManager;", "getPhoneType", "()I", False,
     "Lapp/puretok/core/RegionGuard;", "getPhoneType", "(Landroid/telephony/TelephonyManager;)I"),
    ("Landroid/telephony/SubscriptionManager;", "getActiveSubscriptionInfoCount", "()I", False,
     "Lapp/puretok/core/RegionGuard;", "getActiveSubscriptionInfoCount", "(Landroid/telephony/SubscriptionManager;)I"),
    ("Landroid/telephony/SubscriptionManager;", "getDefaultDataSubscriptionId", "()I", True,
     "Lapp/puretok/core/RegionGuard;", "getDefaultDataSubscriptionId", "()I"),

    # ---- Telemetry SDKs -> TelemetryGuard ----
    ("Lcom/ss/android/common/applog/AppLog;", "onEvent", "(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJZLorg/json/JSONObject;)V", True,
     "Lapp/puretok/core/TelemetryGuard;", "oldAppLogOnEvent", "(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJZLorg/json/JSONObject;)V"),
    ("Lcom/ss/android/common/applog/AppLog;", "onEvent", "(Landroid/content/Context;Ljava/lang/String;)V", True,
     "Lapp/puretok/core/TelemetryGuard;", "oldAppLogOnEvent2", "(Landroid/content/Context;Ljava/lang/String;)V"),
    ("Lcom/ss/android/common/applog/AppLog;", "flush", "()V", True,
     "Lapp/puretok/core/TelemetryGuard;", "oldAppLogFlush", "()V"),
    ("Lcom/ss/android/common/applog/AppLog;", "activeUser", "(Landroid/content/Context;)V", True,
     "Lapp/puretok/core/TelemetryGuard;", "oldAppLogActiveUser", "(Landroid/content/Context;)V"),

    ("Lcom/bytedance/applog/AppLog;", "onEventV3", "(Ljava/lang/String;)V", True,
     "Lapp/puretok/core/TelemetryGuard;", "bdAppLogOnEventV3", "(Ljava/lang/String;)V"),
    ("Lcom/bytedance/applog/AppLog;", "onEventV3", "(Ljava/lang/String;Lorg/json/JSONObject;)V", True,
     "Lapp/puretok/core/TelemetryGuard;", "bdAppLogOnEventV3", "(Ljava/lang/String;Lorg/json/JSONObject;)V"),
    ("Lcom/bytedance/applog/AppLog;", "onEventV3", "(Ljava/lang/String;Landroid/os/Bundle;)V", True,
     "Lapp/puretok/core/TelemetryGuard;", "bdAppLogOnEventV3", "(Ljava/lang/String;Landroid/os/Bundle;)V"),
    ("Lcom/bytedance/applog/AppLog;", "onEvent", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJLorg/json/JSONObject;)V", True,
     "Lapp/puretok/core/TelemetryGuard;", "bdAppLogOnEvent", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJLorg/json/JSONObject;)V"),
    ("Lcom/bytedance/applog/AppLog;", "flush", "()V", True,
     "Lapp/puretok/core/TelemetryGuard;", "bdAppLogFlush", "()V"),
    ("Lcom/bytedance/applog/AppLog;", "flushAsync", "()V", True,
     "Lapp/puretok/core/TelemetryGuard;", "bdAppLogFlushAsync", "()V"),

    ("Lcom/appsflyer/AppsFlyerLib;", "init", "(Ljava/lang/String;Lcom/appsflyer/AppsFlyerConversionListener;Landroid/content/Context;)Lcom/appsflyer/AppsFlyerLib;", False,
     "Lapp/puretok/core/TelemetryGuard;", "afInit", "(Lcom/appsflyer/AppsFlyerLib;Ljava/lang/String;Lcom/appsflyer/AppsFlyerConversionListener;Landroid/content/Context;)Lcom/appsflyer/AppsFlyerLib;"),
    ("Lcom/appsflyer/AppsFlyerLib;", "logEvent", "(Landroid/content/Context;Ljava/lang/String;Ljava/util/Map;)V", False,
     "Lapp/puretok/core/TelemetryGuard;", "afLogEvent", "(Lcom/appsflyer/AppsFlyerLib;Landroid/content/Context;Ljava/lang/String;Ljava/util/Map;)V"),
    ("Lcom/appsflyer/AppsFlyerLib;", "logEvent", "(Landroid/content/Context;Ljava/lang/String;Ljava/util/Map;Lcom/appsflyer/attribution/AppsFlyerRequestListener;)V", False,
     "Lapp/puretok/core/TelemetryGuard;", "afLogEvent", "(Lcom/appsflyer/AppsFlyerLib;Landroid/content/Context;Ljava/lang/String;Ljava/util/Map;Lcom/appsflyer/attribution/AppsFlyerRequestListener;)V"),
    ("Lcom/appsflyer/AppsFlyerLib;", "logSession", "(Landroid/content/Context;)V", False,
     "Lapp/puretok/core/TelemetryGuard;", "afLogSession", "(Lcom/appsflyer/AppsFlyerLib;Landroid/content/Context;)V"),
    ("Lcom/appsflyer/AppsFlyerLib;", "logLocation", "(Landroid/content/Context;DD)V", False,
     "Lapp/puretok/core/TelemetryGuard;", "afLogLocation", "(Lcom/appsflyer/AppsFlyerLib;Landroid/content/Context;DD)V"),

    ("Lcom/bytedance/framwork/core/sdkmonitor/SDKMonitorUtils;", "monitorInternalEventToAllAid", "(Lorg/json/JSONObject;)V", True,
     "Lapp/puretok/core/TelemetryGuard;", "sdkMonitorInternal", "(Lorg/json/JSONObject;)V"),

    # ---- PowerManager.WakeLock & JobScheduler -> PowerGuard ----
    ("Landroid/os/PowerManager$WakeLock;", "acquire", "()V", False,
     "Lapp/puretok/core/PowerGuard;", "acquireWakeLock", "(Landroid/os/PowerManager$WakeLock;)V"),
    ("Landroid/os/PowerManager$WakeLock;", "acquire", "(J)V", False,
     "Lapp/puretok/core/PowerGuard;", "acquireWakeLock", "(Landroid/os/PowerManager$WakeLock;J)V"),
    ("Landroid/app/job/JobScheduler;", "schedule", "(Landroid/app/job/JobInfo;)I", False,
     "Lapp/puretok/core/PowerGuard;", "scheduleJob", "(Landroid/app/job/JobScheduler;Landroid/app/job/JobInfo;)I"),

    # ---- Feed & Download -> FeedGuard ----
    ("Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;", "getAwemeList", "()Ljava/util/List;", False,
     "Lapp/puretok/core/FeedGuard;", "filterAwemeList", "(Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;)Ljava/util/List;"),
    ("Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;", "getItems", "()Ljava/util/List;", False,
     "Lapp/puretok/core/FeedGuard;", "filterGetItems", "(Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;)Ljava/util/List;"),
    ("Lcom/ss/android/ugc/aweme/feed/model/Video;", "getDownloadAddr", "()Lcom/ss/android/ugc/aweme/base/model/UrlModel;", False,
     "Lapp/puretok/core/FeedGuard;", "downloadAddr", "(Lcom/ss/android/ugc/aweme/feed/model/Video;)Lcom/ss/android/ugc/aweme/base/model/UrlModel;"),

    # ---- Clipboard clean links -> ShareGuard ----
    ("Landroid/content/ClipboardManager;", "setPrimaryClip", "(Landroid/content/ClipData;)V", False,
     "Lapp/puretok/core/ShareGuard;", "onSetPrimaryClip", "(Landroid/content/ClipboardManager;Landroid/content/ClipData;)V"),

    # ---- Network telemetry domains -> NetGuard ----
    ("Ljava/net/URL;", "openConnection", "()Ljava/net/URLConnection;", False,
     "Lapp/puretok/core/NetGuard;", "openConnection", "(Ljava/net/URL;)Ljava/net/URLConnection;"),
    ("Ljava/net/URL;", "openConnection", "(Ljava/net/Proxy;)Ljava/net/URLConnection;", False,
     "Lapp/puretok/core/NetGuard;", "openConnection", "(Ljava/net/URL;Ljava/net/Proxy;)Ljava/net/URLConnection;"),
]

# Skip rewriting inside SDKs' own classes to prevent recursion
SKIP_SELF_CLASSES = {
    "Lcom/ss/android/common/applog/AppLog;",
    "Lcom/bytedance/applog/AppLog;",
    "Lcom/appsflyer/AppsFlyerLib;",
    "Lcom/bytedance/framwork/core/sdkmonitor/SDKMonitorUtils;",
    "Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;",
    "Lcom/ss/android/ugc/aweme/feed/model/Video;",
}

SPECIAL_CLASSES = {
    "Lcom/bytedance/ies/abmock/SettingsManager;",
    "Lms4/m;",
    "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/PollCell;",
    "Lcom/ss/android/ugc/aweme/share/improve/pkg/AwemeSharePackage;",
    "Lcom/bytedance/lobby/google/GoogleAuth;",
    "Lcom/bytedance/retrofit2/SsHttpCall;",
}

# Build fast lookup map: full_orig_ref -> (is_static_orig, replacement_ref)
_REWRITE_MAP: Dict[str, Tuple[bool, str]] = {
    f"{ow}->{mn}{desc}": (is_st, f"{tc}->{tm}{td}")
    for ow, mn, desc, is_st, tc, tm, td in REWRITES
}
_OWNERS: Set[str] = {r[0] for r in REWRITES}


def _read_uleb128(buf: bytes, pos: int) -> Tuple[int, int]:
    res, shift = 0, 0
    while True:
        b = buf[pos]
        pos += 1
        res |= (b & 0x7F) << shift
        if not (b & 0x80):
            return res, pos
        shift += 7


def dex_api_level(dex_bytes: bytes) -> int:
    ver = dex_bytes[4:7].decode("ascii", errors="ignore")
    return {"035": 23, "037": 24, "038": 26, "039": 28, "040": 30, "041": 35}.get(ver, 23)


def next_dex_name(names: Set[str]) -> str:
    n = 2
    while f"classes{n}.dex" in names:
        n += 1
    return f"classes{n}.dex"


def verify_runtime_targets(injected_dex: bytes) -> None:
    """Ensure every target method referenced by REWRITES & FlagsGuard exists in our compiled DEX."""
    str_sz, str_off, type_sz, type_off, proto_sz, proto_off, _, _, meth_sz, meth_off, class_sz, class_off = struct.unpack_from("<12I", injected_dex, 56)

    def get_str(i: int) -> str:
        off = struct.unpack_from("<I", injected_dex, str_off + i * 4)[0]
        _, p = _read_uleb128(injected_dex, off)
        return injected_dex[p:injected_dex.find(b"\x00", p)].decode("utf-8", errors="replace")

    def get_type(i: int) -> str:
        return get_str(struct.unpack_from("<I", injected_dex, type_off + i * 4)[0])

    def get_proto(i: int) -> str:
        _, ret_ti, params_off = struct.unpack_from("<3I", injected_dex, proto_off + i * 12)
        ret = get_type(ret_ti)
        params = ""
        if params_off:
            cnt = struct.unpack_from("<I", injected_dex, params_off)[0]
            params = "".join(get_type(t) for t in struct.unpack_from(f"<{cnt}H", injected_dex, params_off + 4))
        return f"({params}){ret}"

    defined: Set[str] = set()
    for ci in range(class_sz):
        cls_ti, _, _, _, _, _, cdata_off, _ = struct.unpack_from("<8I", injected_dex, class_off + ci * 32)
        if not cdata_off:
            continue
        p = cdata_off
        sf, p = _read_uleb128(injected_dex, p)
        if_, p = _read_uleb128(injected_dex, p)
        dm, p = _read_uleb128(injected_dex, p)
        vm, p = _read_uleb128(injected_dex, p)
        for _ in range(sf + if_):
            _, p = _read_uleb128(injected_dex, p)
            _, p = _read_uleb128(injected_dex, p)
        m_idx = 0
        for idx in range(dm + vm):
            if idx == dm:
                m_idx = 0
            diff, p = _read_uleb128(injected_dex, p)
            m_idx += diff
            _, p = _read_uleb128(injected_dex, p)
            _, p = _read_uleb128(injected_dex, p)
            _, pi, ni = struct.unpack_from("<HHI", injected_dex, meth_off + m_idx * 8)
            defined.add(f"{get_type(cls_ti)}->{get_str(ni)}{get_proto(pi)}")

    needed = {r[1] for r in _REWRITE_MAP.values()} | {
        "Lapp/puretok/core/FlagsGuard;->checkBool(Ljava/lang/String;)Ljava/lang/Boolean;",
        "Lapp/puretok/core/FlagsGuard;->checkInt(Ljava/lang/String;)Ljava/lang/Integer;",
        "Lapp/puretok/core/FlagsGuard;->checkLong(Ljava/lang/String;)Ljava/lang/Long;",
        "Lapp/puretok/core/FlagsGuard;->checkFloat(Ljava/lang/String;)Ljava/lang/Float;",
        "Lapp/puretok/core/FlagsGuard;->checkDouble(Ljava/lang/String;)Ljava/lang/Double;",
        "Lapp/puretok/core/FlagsGuard;->checkString(Ljava/lang/String;)Ljava/lang/String;",
        "Lapp/puretok/core/FlagsGuard;->checkObject(Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Object;",
        "Lapp/puretok/core/FlagsGuard;->pollOptionPeek(Lcom/ss/android/ugc/aweme/comment/model/PollInfo;)Ljava/lang/Integer;",
        "Lapp/puretok/core/ShareGuard;->onSharePackage(Ljava/lang/Object;)V",
        "Lapp/puretok/core/NetGuard;->checkRetrofitCall(Ljava/lang/Object;)V",
    }
    missing = sorted(needed - defined)
    if missing:
        raise RuntimeError("Missing runtime target methods:\n  " + "\n  ".join(missing))


def dex_needs_patch(dex_bytes: bytes) -> Tuple[bool, Set[str]]:
    """Fast binary check of method_ids & class_defs to skip untouched DEX files."""
    if not any(o.encode("utf-8") in dex_bytes for o in (_OWNERS | SPECIAL_CLASSES)):
        return False, set()
    str_sz, str_off, type_sz, type_off, proto_sz, proto_off, _, _, meth_sz, meth_off, class_sz, class_off = struct.unpack_from("<12I", dex_bytes, 56)

    def get_str(i: int) -> str:
        off = struct.unpack_from("<I", dex_bytes, str_off + i * 4)[0]
        _, p = _read_uleb128(dex_bytes, off)
        return dex_bytes[p:dex_bytes.find(b"\x00", p)].decode("utf-8", errors="replace")

    def get_type(i: int) -> str:
        return get_str(struct.unpack_from("<I", dex_bytes, type_off + i * 4)[0])

    def get_proto(i: int) -> str:
        _, ret_ti, params_off = struct.unpack_from("<3I", dex_bytes, proto_off + i * 12)
        ret = get_type(ret_ti)
        params = ""
        if params_off:
            cnt = struct.unpack_from("<I", dex_bytes, params_off)[0]
            params = "".join(get_type(t) for t in struct.unpack_from(f"<{cnt}H", dex_bytes, params_off + 4))
        return f"({params}){ret}"

    special_found: Set[str] = set()
    for ci in range(class_sz):
        cls_ti, _, _, _, _, _, cdata_off, _ = struct.unpack_from("<8I", dex_bytes, class_off + ci * 32)
        if cdata_off:
            t = get_type(cls_ti)
            if t in SPECIAL_CLASSES:
                special_found.add(t)

    wanted_ti = {ti: get_type(ti) for ti in range(type_sz) if get_type(ti) in _OWNERS}
    has_call = False
    if wanted_ti:
        for mi in range(meth_sz):
            ci, pi, ni = struct.unpack_from("<HHI", dex_bytes, meth_off + mi * 8)
            if ci in wanted_ti:
                key = f"{wanted_ti[ci]}->{get_str(ni)}{get_proto(pi)}"
                if key in _REWRITE_MAP:
                    has_call = True
                    break

    return (has_call or bool(special_found)), special_found


_INVOKE_RX = re.compile(
    r"^(\s*)invoke-(virtual|direct|super|interface|static)(/range)?\s+(\{[^}]+\}),\s+(\S+)$"
)


def _rewrite_smali_calls(text: str) -> Tuple[str, int]:
    lines = text.splitlines(keepends=True)
    if lines and any(lines[0].strip().endswith(c) for c in SKIP_SELF_CLASSES):
        return text, 0
    changed = 0
    out: List[str] = []
    for line in lines:
        m = _INVOKE_RX.match(line.rstrip("\r\n"))
        if m:
            indent, kind, rng, regs, ref = m.groups()
            rule = _REWRITE_MAP.get(ref)
            if rule is not None:
                is_static_orig, dst_ref = rule
                if (kind == "static") == is_static_orig:
                    nl = "\r\n" if line.endswith("\r\n") else ("\n" if line.endswith("\n") else "")
                    rng_sfx = rng or ""
                    out.append(f"{indent}invoke-static{rng_sfx} {regs}, {dst_ref}{nl}")
                    changed += 1
                    continue
        out.append(line)
    return "".join(out), changed


def _inject_ab_prefix(method_body: str, key_reg: str, kind: str, class_reg: Optional[str] = None) -> str:
    """Inject a FlagsGuard check at the top of an AB/Settings method."""
    if kind == "Z":
        snip = (
            f"    invoke-static {{{key_reg}}}, Lapp/puretok/core/FlagsGuard;->checkBool(Ljava/lang/String;)Ljava/lang/Boolean;\n"
            f"    move-result-object v0\n"
            f"    if-eqz v0, :puretok_orig\n"
            f"    invoke-virtual {{v0}}, Ljava/lang/Boolean;->booleanValue()Z\n"
            f"    move-result v0\n"
            f"    return v0\n"
            f"    :puretok_orig\n"
        )
    elif kind == "I":
        snip = (
            f"    invoke-static {{{key_reg}}}, Lapp/puretok/core/FlagsGuard;->checkInt(Ljava/lang/String;)Ljava/lang/Integer;\n"
            f"    move-result-object v0\n"
            f"    if-eqz v0, :puretok_orig\n"
            f"    invoke-virtual {{v0}}, Ljava/lang/Integer;->intValue()I\n"
            f"    move-result v0\n"
            f"    return v0\n"
            f"    :puretok_orig\n"
        )
    elif kind == "J":
        snip = (
            f"    invoke-static {{{key_reg}}}, Lapp/puretok/core/FlagsGuard;->checkLong(Ljava/lang/String;)Ljava/lang/Long;\n"
            f"    move-result-object v0\n"
            f"    if-eqz v0, :puretok_orig\n"
            f"    invoke-virtual {{v0}}, Ljava/lang/Long;->longValue()J\n"
            f"    move-result-wide v0\n"
            f"    return-wide v0\n"
            f"    :puretok_orig\n"
        )
    elif kind == "F":
        snip = (
            f"    invoke-static {{{key_reg}}}, Lapp/puretok/core/FlagsGuard;->checkFloat(Ljava/lang/String;)Ljava/lang/Float;\n"
            f"    move-result-object v0\n"
            f"    if-eqz v0, :puretok_orig\n"
            f"    invoke-virtual {{v0}}, Ljava/lang/Float;->floatValue()F\n"
            f"    move-result v0\n"
            f"    return v0\n"
            f"    :puretok_orig\n"
        )
    elif kind == "D":
        snip = (
            f"    invoke-static {{{key_reg}}}, Lapp/puretok/core/FlagsGuard;->checkDouble(Ljava/lang/String;)Ljava/lang/Double;\n"
            f"    move-result-object v0\n"
            f"    if-eqz v0, :puretok_orig\n"
            f"    invoke-virtual {{v0}}, Ljava/lang/Double;->doubleValue()D\n"
            f"    move-result-wide v0\n"
            f"    return-wide v0\n"
            f"    :puretok_orig\n"
        )
    elif kind == "S":
        snip = (
            f"    invoke-static {{{key_reg}}}, Lapp/puretok/core/FlagsGuard;->checkString(Ljava/lang/String;)Ljava/lang/String;\n"
            f"    move-result-object v0\n"
            f"    if-eqz v0, :puretok_orig\n"
            f"    return-object v0\n"
            f"    :puretok_orig\n"
        )
    elif kind == "O":
        cls = class_reg or "v0"
        if class_reg:
            snip = (
                f"    invoke-static {{{key_reg}, {cls}}}, Lapp/puretok/core/FlagsGuard;->checkObject(Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Object;\n"
                f"    move-result-object v0\n"
                f"    if-eqz v0, :puretok_orig\n"
                f"    return-object v0\n"
                f"    :puretok_orig\n"
            )
        else:
            snip = (
                f"    const/4 v0, 0x0\n"
                f"    invoke-static {{{key_reg}, v0}}, Lapp/puretok/core/FlagsGuard;->checkObject(Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Object;\n"
                f"    move-result-object v0\n"
                f"    if-eqz v0, :puretok_orig\n"
                f"    return-object v0\n"
                f"    :puretok_orig\n"
            )
    else:
        return method_body

    # Insert right after .registers N / .locals N line (or .prologue)
    m = re.search(r"(^\s*\.(?:registers|locals)\s+\d+\r?\n)", method_body, flags=re.MULTILINE)
    if not m:
        return method_body
    # Note: if method uses .locals, v0 is still local 0; if .registers N, v0 is local 0.
    return method_body[:m.end()] + snip + method_body[m.end():]


def _patch_ab_class(text: str, specs: Dict[str, Tuple[str, str, Optional[str]]]) -> Tuple[str, int]:
    """Patch methods matching signature in specs: {method_sig: (key_reg, kind, class_reg)}."""
    count = 0
    parts = re.split(r"(?=^\.method )", text, flags=re.MULTILINE)
    out: List[str] = []
    for part in parts:
        first_line = part.splitlines()[0] if part else ""
        matched = None
        for sig, cfg in specs.items():
            if sig in first_line:
                matched = cfg
                break
        if matched is not None and ":puretok_orig" not in part:
            key_reg, kind, cls_reg = matched
            new_part = _inject_ab_prefix(part, key_reg, kind, cls_reg)
            if new_part != part:
                count += 1
                part = new_part
        out.append(part)
    return "".join(out), count


def _patch_google_auth(text: str) -> Tuple[str, int]:
    rx = re.compile(r"(\.method public final isAvailable\(\)Z\b.*?\.end method)", re.DOTALL)
    m = rx.search(text)
    if not m:
        return text, 0
    repl = (
        ".method public final isAvailable()Z\n"
        "    .registers 1\n"
        "    const/4 v0, 0x0\n"
        "    return v0\n"
        ".end method"
    )
    return text[:m.start()] + repl + text[m.end():], 1


def _patch_poll_cell(text: str) -> Tuple[str, int]:
    """Replace userPollOption field reads in PollCell.B6 & C6 with FlagsGuard.pollOptionPeek."""
    rx = re.compile(
        r"^(\s*)iget-object\s+(v\d+|p\d+),\s+(v\d+|p\d+),\s+"
        r"Lcom/ss/android/ugc/aweme/comment/model/PollInfo;->userPollOption:Ljava/lang/Integer;$",
        re.MULTILINE,
    )
    parts = re.split(r"(?=^\.method )", text, flags=re.MULTILINE)
    out: List[str] = []
    cnt = 0
    for part in parts:
        head = part.splitlines()[0] if part else ""
        if " B6(Lcom/ss/android/ugc/aweme/comment/model/PollInfo;)I" in head or \
           " C6(Lcom/ss/android/ugc/aweme/comment/model/PollInfo;)Z" in head:
            def _sub(m: re.Match) -> str:
                nonlocal cnt
                cnt += 1
                ind, dst, obj = m.groups()
                return (
                    f"{ind}invoke-static {{{obj}}}, Lapp/puretok/core/FlagsGuard;->pollOptionPeek("
                    f"Lcom/ss/android/ugc/aweme/comment/model/PollInfo;)Ljava/lang/Integer;\n"
                    f"{ind}move-result-object {dst}"
                )
            part = rx.sub(_sub, part)
        out.append(part)
    return "".join(out), cnt


def _patch_share_package(text: str) -> Tuple[str, int]:
    """Notify ShareGuard when AwemeSharePackage is constructed for a video share sheet."""
    if "ShareGuard;->onSharePackage" in text:
        return text, 0
    parts = re.split(r"(?=^\.method )", text, flags=re.MULTILINE)
    out: List[str] = []
    cnt = 0
    for part in parts:
        head = part.splitlines()[0] if part else ""
        if " <init>(" in head:
            new_part = re.sub(
                r"^(\s*)return-void$",
                r"\1invoke-static {p0}, Lapp/puretok/core/ShareGuard;->onSharePackage(Ljava/lang/Object;)V\n\1return-void",
                part,
                flags=re.MULTILINE,
            )
            if new_part != part:
                cnt += 1
                part = new_part
        out.append(part)
    return "".join(out), cnt


def _patch_ss_http_call(text: str) -> Tuple[str, int]:
    """Block analytics/telemetry hosts at Retrofit SsHttpCall execution time."""
    if "NetGuard;->checkRetrofitCall" in text:
        return text, 0
    parts = re.split(r"(?=^\.method )", text, flags=re.MULTILINE)
    out: List[str] = []
    cnt = 0
    for part in parts:
        head = part.splitlines()[0] if part else ""
        if " getResponseWithInterceptorChain()" in head:
            m = re.search(r"(^\s*\.(?:registers|locals)\s+\d+\r?\n)", part, flags=re.MULTILINE)
            if m:
                call = "    invoke-static {p0}, Lapp/puretok/core/NetGuard;->checkRetrofitCall(Ljava/lang/Object;)V\n"
                part = part[:m.end()] + call + part[m.end():]
                cnt += 1
        out.append(part)
    return "".join(out), cnt


# TikTok 48.1.3 AB specs:
# SettingsManager (static LIZ..LJII, instance LJIIIIZZ):
SETTINGS_MANAGER_SPECS: Dict[str, Tuple[str, str, Optional[str]]] = {
    " LIZ(Ljava/lang/String;Z)Z": ("p0", "Z", None),
    " LIZIZ(Ljava/lang/String;D)D": ("p0", "D", None),
    " LIZJ(Ljava/lang/String;F)F": ("p0", "F", None),
    " LJ(Ljava/lang/String;I)I": ("p0", "I", None),
    " LJFF(Ljava/lang/String;J)J": ("p0", "J", None),
    " LJI(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;": ("p0", "S", None),
    " LJII(Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Object;": ("p0", "O", "p1"),
    " LJIIIIZZ(Ljava/lang/String;Ljava/lang/Class;Ljava/lang/Object;)Ljava/lang/Object;": ("p1", "O", "p2"),
}

# Lms4/m; in 48.1.3 (p0 is 'this' for instance methods; wide D/J take 2 registers!)
MS4M_SPECS: Dict[str, Tuple[str, str, Optional[str]]] = {
    " LIZIZ(IILjava/lang/String;ZZ)Z": ("p3", "Z", None),
    " LIZJ(ILjava/lang/String;ZZ)Z": ("p2", "Z", None),
    " LIZLLL(Ljava/lang/String;Z)Z": ("p1", "Z", None),
    " LJ(Ljava/lang/Object;Ljava/lang/String;Z)Ljava/lang/Object;": ("p2", "O", None),
    " LJFF(DILjava/lang/String;Z)D": ("p4", "D", None),       # p1-p2=D, p3=I, p4=String
    " LJI(ZLjava/lang/String;IDI)D": ("p2", "D", None),
    " LJII(FIILjava/lang/String;Z)F": ("p4", "F", None),
    " LJIIIIZZ(ILjava/lang/String;ZF)F": ("p2", "F", None),
    " LJIIJ(IIILjava/lang/String;Z)I": ("p4", "I", None),
    " LJIIJJI(IILjava/lang/String;Z)I": ("p3", "I", None),
    " LJIIL(ILjava/lang/String;)I": ("p2", "I", None),
    " LJIILIIL(IJLjava/lang/String;Z)J": ("p4", "J", None),    # p1=I, p2-p3=J, p4=String
    " LJIILJJIL(ILjava/lang/String;IZJ)J": ("p2", "J", None),
    " LJIILL(IILjava/lang/String;Ljava/lang/String;Z)Ljava/lang/String;": ("p3", "S", None),
    " LJIILLIIL(ILjava/lang/String;Ljava/lang/String;Z)Ljava/lang/String;": ("p2", "S", None),
    " LJIIZILJ(Ljava/lang/Class;Ljava/lang/String;Z)Ljava/lang/Object;": ("p1", "O", "p0"),  # static
    " LJIJ(ZLjava/lang/String;Ljava/lang/Class;I)Ljava/lang/Object;": ("p1", "O", "p2"),     # static
    " LJIJI(Ljava/lang/Class;Ljava/lang/Object;Ljava/lang/String;Z)Ljava/lang/Object;": ("p3", "O", "p1"),
    " LJIJJ(Ljava/lang/String;ZLjava/lang/Object;)Ljava/lang/Object;": ("p1", "O", None),
    " LJIJJLI(ZLjava/lang/String;ILjava/lang/Class;Ljava/lang/Object;I)Ljava/lang/Object;": ("p2", "O", "p4"),
}


def rules_fingerprint() -> str:
    h = hashlib.sha256()
    with open(__file__, "rb") as f:
        h.update(f.read())
    return h.hexdigest()[:16]


def _ensure_fast_rewriter(tools_cache: str) -> str:
    java_src = os.path.join(os.path.dirname(__file__), "java", "FastDexRewriter.java")
    cls_dir = os.path.join(tools_cache, "fast_dex")
    marker = os.path.join(cls_dir, "FastDexRewriter.class")
    apktool_jar = toolchain.ensure_apktool_jar()
    if not os.path.isfile(marker) or os.path.getmtime(marker) < os.path.getmtime(java_src):
        os.makedirs(cls_dir, exist_ok=True)
        subprocess.run(
            ["javac", "-nowarn", "-source", "8", "-target", "8", "-cp", apktool_jar, "-d", cls_dir, java_src],
            check=True,
        )
    return cls_dir


def patch_batch_fast(
    items: List[Tuple[str, bytes]],
    api_level: int,
    cache_dir: Optional[str],
    workers: int,
) -> Dict[str, Tuple[bytes, int]]:
    """Patch call-site-only DEX files in a single dexlib2 JVM batch."""
    if not items:
        return {}
    fp = rules_fingerprint()
    results: Dict[str, Tuple[bytes, int]] = {}
    todo: List[Tuple[str, bytes, Optional[str]]] = []

    for dn, data in items:
        src_hash = hashlib.sha256(data).hexdigest()[:16]
        cpath = os.path.join(cache_dir, f"{dn}.{src_hash}.{fp}.dex") if cache_dir else None
        if cpath and os.path.isfile(cpath):
            with open(cpath, "rb") as f:
                results[dn] = (f.read(), -1)
        else:
            todo.append((dn, data, cpath))

    if not todo:
        return results

    tools_cache = os.path.join(os.path.dirname(os.path.dirname(__file__)), ".cache", "tools")
    cls_dir = _ensure_fast_rewriter(tools_cache)

    with tempfile.TemporaryDirectory(prefix="puretok-fast-") as tmp:
        rules_file = os.path.join(tmp, "rules.txt")
        jobs_file = os.path.join(tmp, "jobs.txt")
        with open(rules_file, "w", encoding="utf-8") as rf:
            for cls in sorted(SKIP_SELF_CLASSES):
                rf.write(f"SKIP|{cls}\n")
            for ow, mn, desc, is_st, tc, tm, td in REWRITES:
                # Split td = "(params)ret"
                rp = td.index(")")
                params = td[1:rp]
                ret = td[rp + 1:]
                orig_key = f"{ow}->{mn}{desc}"
                rf.write(f"RULE|{orig_key}|{'1' if is_st else '0'}|{tc}|{tm}|{params}|{ret}\n")

        job_map: Dict[str, Tuple[bytes, str, Optional[str]]] = {}
        with open(jobs_file, "w", encoding="utf-8") as jf:
            for dn, data, cpath in todo:
                in_p = os.path.join(tmp, f"in_{dn}")
                out_p = os.path.join(tmp, f"out_{dn}")
                with open(in_p, "wb") as f:
                    f.write(data)
                jf.write(f"{dn}|{in_p}|{out_p}\n")
                job_map[dn] = (data, out_p, cpath)

        cp = cls_dir + os.pathsep + toolchain.ensure_apktool_jar()
        res = subprocess.run(
            ["java", "-Xmx3g", "-cp", cp, "FastDexRewriter", str(api_level), rules_file, jobs_file, str(workers)],
            check=True, capture_output=True, text=True,
        )
        for line in res.stdout.splitlines():
            line = line.strip()
            if "|" not in line:
                continue
            dn, cnt_s = line.split("|", 1)
            cnt = int(cnt_s)
            orig_bytes, out_p, cpath = job_map[dn]
            if cnt > 0 and os.path.isfile(out_p):
                with open(out_p, "rb") as f:
                    patched = f.read()
                if cpath:
                    os.makedirs(cache_dir, exist_ok=True)
                    tmp_c = cpath + ".part"
                    with open(tmp_c, "wb") as f:
                        f.write(patched)
                    os.replace(tmp_c, cpath)
                results[dn] = (patched, cnt)
            else:
                results[dn] = (orig_bytes, 0)
    return results


def patch_single_dex(dex_name: str, dex_bytes: bytes, api_level: int, cache_dir: Optional[str]) -> Tuple[bytes, int]:
    """Disassemble, patch, and reassemble a single DEX file (with optional disk cache)."""
    fp = rules_fingerprint()
    src_hash = hashlib.sha256(dex_bytes).hexdigest()[:16]
    cache_path = os.path.join(cache_dir, f"{dex_name}.{src_hash}.{fp}.dex") if cache_dir else None
    if cache_path and os.path.isfile(cache_path):
        with open(cache_path, "rb") as f:
            return f.read(), -1  # -1 indicates cache hit

    with tempfile.TemporaryDirectory(prefix="puretok-dex-") as tmp:
        in_dex = os.path.join(tmp, dex_name)
        smali_dir = os.path.join(tmp, "smali")
        out_dex = os.path.join(tmp, "out.dex")
        with open(in_dex, "wb") as f:
            f.write(dex_bytes)

        apktool_jar = toolchain.ensure_apktool_jar()
        subprocess.run(
            ["java", "-Xmx2g", "-cp", apktool_jar, "com.android.tools.smali.baksmali.Main",
             "d", "--api", str(api_level), in_dex, "-o", smali_dir],
            check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE,
        )

        total_changes = 0
        for dp, _, fns in os.walk(smali_dir):
            for fn in fns:
                if not fn.endswith(".smali"):
                    continue
                p = os.path.join(dp, fn)
                with open(p, "r", encoding="utf-8", errors="ignore") as f:
                    orig = f.read()
                cur, ch = _rewrite_smali_calls(orig)
                total_changes += ch

                rel = os.path.relpath(p, smali_dir).replace("\\", "/")
                if rel == "com/bytedance/ies/abmock/SettingsManager.smali":
                    cur, c2 = _patch_ab_class(cur, SETTINGS_MANAGER_SPECS)
                    total_changes += c2
                elif rel == "ms4/m.smali":
                    cur, c2 = _patch_ab_class(cur, MS4M_SPECS)
                    total_changes += c2
                elif rel == "com/bytedance/lobby/google/GoogleAuth.smali":
                    cur, c2 = _patch_google_auth(cur)
                    total_changes += c2
                elif rel == "com/ss/android/ugc/aweme/commentv2/commentlist/powercell/PollCell.smali":
                    cur, c2 = _patch_poll_cell(cur)
                    total_changes += c2
                elif rel == "com/ss/android/ugc/aweme/share/improve/pkg/AwemeSharePackage.smali":
                    cur, c2 = _patch_share_package(cur)
                    total_changes += c2
                elif rel == "com/bytedance/retrofit2/SsHttpCall.smali":
                    cur, c2 = _patch_ss_http_call(cur)
                    total_changes += c2

                if cur != orig:
                    with open(p, "w", encoding="utf-8") as f:
                        f.write(cur)

        if total_changes == 0:
            return dex_bytes, 0

        apktool_jar = toolchain.ensure_apktool_jar()
        subprocess.run(
            ["java", "-Xmx2g", "-cp", apktool_jar, "com.android.tools.smali.smali.Main",
             "a", "--api", str(api_level), smali_dir, "-o", out_dex],
            check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE,
        )
        with open(out_dex, "rb") as f:
            patched = f.read()

        if cache_path:
            os.makedirs(cache_dir, exist_ok=True)
            tmp_cache = cache_path + ".part"
            with open(tmp_cache, "wb") as f:
                f.write(patched)
            os.replace(tmp_cache, cache_path)
        return patched, total_changes
