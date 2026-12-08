"""Minimal binary AndroidManifest.xml (AXML) parser and editor for PureTok."""

from __future__ import annotations

import struct
from dataclasses import dataclass
from typing import Dict, List, Optional, Tuple

RES_STRING_POOL_TYPE = 0x0001
RES_XML_TYPE = 0x0003
RES_XML_RESOURCE_MAP_TYPE = 0x0180
RES_XML_START_NAMESPACE_TYPE = 0x0100
RES_XML_END_NAMESPACE_TYPE = 0x0101
RES_XML_START_ELEMENT_TYPE = 0x0102
RES_XML_END_ELEMENT_TYPE = 0x0103
RES_XML_CDATA_TYPE = 0x0104

TYPE_STRING = 0x03
TYPE_INT_DEC = 0x10
TYPE_INT_HEX = 0x11
TYPE_INT_BOOLEAN = 0x12

ANDROID_NS = "http://schemas.android.com/apk/res/android"
NO_INDEX = 0xFFFFFFFF

ATTR_IDS = {
    "theme": 0x01010000,
    "label": 0x01010001,
    "name": 0x01010003,
    "exported": 0x01010010,
    "enabled": 0x0101000E,
    "authorities": 0x01010018,
    "initOrder": 0x0101001B,
}


@dataclass
class Attr:
    ns: Optional[str]
    name: str
    raw_value: Optional[str]
    val_type: int
    data: int


@dataclass
class XmlChunk:
    ctype: int
    line: int
    comment: Optional[str]
    # START/END_NAMESPACE: (prefix, uri)
    # START_ELEMENT: (ns, name, id_idx, class_idx, style_idx, attrs)
    # END_ELEMENT: (ns, name)
    # CDATA: (data_str, val_type, data)
    payload: object


def _align4(buf: bytearray) -> None:
    while len(buf) % 4 != 0:
        buf.append(0)


def _read_u16_len(buf: bytes, pos: int) -> Tuple[int, int]:
    hi = struct.unpack_from("<H", buf, pos)[0]
    if hi & 0x8000:
        lo = struct.unpack_from("<H", buf, pos + 2)[0]
        return ((hi & 0x7FFF) << 16) | lo, pos + 4
    return hi, pos + 2


def _read_u8_len(buf: bytes, pos: int) -> Tuple[int, int]:
    b = buf[pos]
    if b & 0x80:
        b2 = buf[pos + 1]
        return ((b & 0x7F) << 8) | b2, pos + 2
    return b, pos + 1


def _encode_utf16_string(s: str) -> bytes:
    n = len(s)
    out = bytearray()
    if n >= 0x8000:
        out += struct.pack("<HH", (n >> 16) | 0x8000, n & 0xFFFF)
    else:
        out += struct.pack("<H", n)
    out += s.encode("utf-16-le")
    out += b"\x00\x00"
    return bytes(out)


class AxmlDoc:
    def __init__(self, raw: bytes):
        ctype, hdr, total = struct.unpack_from("<HHI", raw, 0)
        if ctype != RES_XML_TYPE or total != len(raw):
            raise ValueError("Invalid AXML header")
        pos = hdr

        # 1. StringPool
        sp_type, sp_hdr, sp_size = struct.unpack_from("<HHI", raw, pos)
        if sp_type != RES_STRING_POOL_TYPE:
            raise ValueError("Expected StringPool")
        str_cnt, style_cnt, flags, str_start, _style_start = struct.unpack_from("<IIIII", raw, pos + 8)
        if style_cnt != 0:
            raise ValueError("Styled StringPool not supported")
        utf8 = bool(flags & 0x100)
        offsets = struct.unpack_from(f"<{str_cnt}I", raw, pos + sp_hdr)
        str_base = pos + str_start
        self.strings: List[str] = []
        for off in offsets:
            p = str_base + off
            if utf8:
                _, p = _read_u8_len(raw, p)
                blen, p = _read_u8_len(raw, p)
                self.strings.append(raw[p:p + blen].decode("utf-8", errors="replace"))
            else:
                slen, p = _read_u16_len(raw, p)
                self.strings.append(raw[p:p + slen * 2].decode("utf-16-le", errors="replace"))
        pos += sp_size

        # 2. Optional ResourceMap
        self.res_map: List[int] = []
        if pos < len(raw):
            rm_type, rm_hdr, rm_size = struct.unpack_from("<HHI", raw, pos)
            if rm_type == RES_XML_RESOURCE_MAP_TYPE:
                cnt = (rm_size - rm_hdr) // 4
                self.res_map = list(struct.unpack_from(f"<{cnt}I", raw, pos + rm_hdr))
                pos += rm_size

        def s_at(idx: int) -> Optional[str]:
            return None if idx == NO_INDEX else self.strings[idx]

        # 3. XML nodes
        self.chunks: List[XmlChunk] = []
        while pos < len(raw):
            nt, nhdr, nsize = struct.unpack_from("<HHI", raw, pos)
            line, comment_idx = struct.unpack_from("<II", raw, pos + 8)
            comment = s_at(comment_idx)
            body = pos + nhdr
            if nt in (RES_XML_START_NAMESPACE_TYPE, RES_XML_END_NAMESPACE_TYPE):
                pfx, uri = struct.unpack_from("<II", raw, body)
                self.chunks.append(XmlChunk(nt, line, comment, (s_at(pfx), s_at(uri))))
            elif nt == RES_XML_START_ELEMENT_TYPE:
                ns_i, name_i, attr_start, attr_size, attr_cnt, id_i, cls_i, sty_i = struct.unpack_from(
                    "<IIHHHHHH", raw, body
                )
                attrs: List[Attr] = []
                ap = body + attr_start
                for _ in range(attr_cnt):
                    ans_i, aname_i, araw_i, vsize, _zero, vtype, vdata = struct.unpack_from("<IIIHBBi", raw, ap)
                    u_data = vdata & 0xFFFFFFFF
                    attrs.append(Attr(
                        ns=s_at(ans_i),
                        name=self.strings[aname_i],
                        raw_value=s_at(araw_i),
                        val_type=vtype,
                        data=u_data,
                    ))
                    ap += attr_size
                self.chunks.append(XmlChunk(
                    nt, line, comment,
                    (s_at(ns_i), self.strings[name_i], id_i, cls_i, sty_i, attrs)
                ))
            elif nt == RES_XML_END_ELEMENT_TYPE:
                ns_i, name_i = struct.unpack_from("<II", raw, body)
                self.chunks.append(XmlChunk(nt, line, comment, (s_at(ns_i), self.strings[name_i])))
            elif nt == RES_XML_CDATA_TYPE:
                data_i, _vsize, _z, vt, vd = struct.unpack_from("<IHBBI", raw, body)
                self.chunks.append(XmlChunk(nt, line, comment, (s_at(data_i), vt, vd)))
            else:
                raise ValueError(f"Unknown XML chunk 0x{nt:04x}")
            pos += nsize

    def _rebuild_string_table(self) -> Tuple[List[str], List[int], Dict[str, int]]:
        """Keep existing res_map prefix intact, append any new strings cleanly."""
        strings = list(self.strings)
        res_map = list(self.res_map)
        index: Dict[str, int] = {}
        for i, s in enumerate(strings):
            if s not in index:
                index[s] = i

        # Ensure every attribute name with known android resId maps to a prefix slot if missing
        needed_res_attrs: Dict[str, int] = {}
        for ch in self.chunks:
            if ch.ctype == RES_XML_START_ELEMENT_TYPE:
                for attr in ch.payload[5]:
                    if attr.ns == ANDROID_NS and attr.name in ATTR_IDS:
                        needed_res_attrs[attr.name] = ATTR_IDS[attr.name]

        # Note: attributes sharing a name with a res_map slot must sit at index < len(res_map)
        for aname, rid in needed_res_attrs.items():
            idx = index.get(aname)
            if idx is not None and idx < len(res_map) and res_map[idx] == rid:
                continue
            # Check if any existing slot has this rid
            found = next((i for i, r in enumerate(res_map) if r == rid), None)
            if found is not None and strings[found] == aname:
                index[aname] = found
                continue
            # Insert at end of res_map by appending to res_map & shifting? Easier: only append if missing,
            # or if aname already exists after res_map, we must keep res_map aligned by placing at len(res_map).
            # In TikTok manifest, all standard attr names are already in res_map; if any isn't, append to res_map.
            pos = len(res_map)
            strings.insert(pos, aname)
            res_map.append(rid)
            # Recompute index
            index = {}
            for i, s in enumerate(strings):
                if s not in index:
                    index[s] = i

        def intern(s: Optional[str]) -> int:
            if s is None:
                return NO_INDEX
            i = index.get(s)
            if i is None:
                i = len(strings)
                strings.append(s)
                index[s] = i
            return i

        # Pre-intern all strings used in chunks
        for ch in self.chunks:
            intern(ch.comment)
            if ch.ctype in (RES_XML_START_NAMESPACE_TYPE, RES_XML_END_NAMESPACE_TYPE):
                intern(ch.payload[0])
                intern(ch.payload[1])
            elif ch.ctype == RES_XML_START_ELEMENT_TYPE:
                ns, name, _, _, _, attrs = ch.payload
                intern(ns)
                intern(name)
                for a in attrs:
                    intern(a.ns)
                    intern(a.name)
                    intern(a.raw_value)
            elif ch.ctype == RES_XML_END_ELEMENT_TYPE:
                intern(ch.payload[0])
                intern(ch.payload[1])
            elif ch.ctype == RES_XML_CDATA_TYPE:
                intern(ch.payload[0])

        return strings, res_map, index

    def to_bytes(self) -> bytes:
        strings, res_map, idx = self._rebuild_string_table()

        def s_idx(s: Optional[str]) -> int:
            return NO_INDEX if s is None else idx[s]

        # Encode StringPool (UTF-16LE)
        pool_data = bytearray()
        offsets: List[int] = []
        for s in strings:
            offsets.append(len(pool_data))
            pool_data += _encode_utf16_string(s)
        _align4(pool_data)

        sp_hdr = 28
        str_start = sp_hdr + 4 * len(strings)
        sp_total = str_start + len(pool_data)
        sp_chunk = bytearray()
        sp_chunk += struct.pack("<HHI", RES_STRING_POOL_TYPE, sp_hdr, sp_total)
        sp_chunk += struct.pack("<IIIII", len(strings), 0, 0, str_start, 0)
        for o in offsets:
            sp_chunk += struct.pack("<I", o)
        sp_chunk += pool_data

        # Encode ResourceMap
        rm_chunk = bytearray()
        if res_map:
            rm_size = 8 + 4 * len(res_map)
            rm_chunk += struct.pack("<HHI", RES_XML_RESOURCE_MAP_TYPE, 8, rm_size)
            for rid in res_map:
                rm_chunk += struct.pack("<I", rid)

        # Encode XML nodes
        body = bytearray()
        for ch in self.chunks:
            c_idx = s_idx(ch.comment)
            if ch.ctype in (RES_XML_START_NAMESPACE_TYPE, RES_XML_END_NAMESPACE_TYPE):
                pfx, uri = ch.payload
                body += struct.pack("<HHIIIII", ch.ctype, 16, 24, ch.line, c_idx, s_idx(pfx), s_idx(uri))
            elif ch.ctype == RES_XML_START_ELEMENT_TYPE:
                ns, name, id_i, cls_i, sty_i, attrs = ch.payload
                nsize = 36 + 20 * len(attrs)
                body += struct.pack("<HHIIIIIHHHHHH", ch.ctype, 16, nsize, ch.line, c_idx,
                                    s_idx(ns), s_idx(name), 20, 20, len(attrs), id_i, cls_i, sty_i)
                for a in attrs:
                    # For string attributes, data must match raw_value string index
                    data_val = s_idx(a.raw_value) if a.val_type == TYPE_STRING and a.raw_value is not None else a.data
                    body += struct.pack("<IIIHBBI", s_idx(a.ns), s_idx(a.name), s_idx(a.raw_value),
                                        8, 0, a.val_type, data_val & 0xFFFFFFFF)
            elif ch.ctype == RES_XML_END_ELEMENT_TYPE:
                ns, name = ch.payload
                body += struct.pack("<HHIIIII", ch.ctype, 16, 24, ch.line, c_idx, s_idx(ns), s_idx(name))
            elif ch.ctype == RES_XML_CDATA_TYPE:
                dstr, vt, vd = ch.payload
                body += struct.pack("<HHIIIIHBBI", ch.ctype, 16, 28, ch.line, c_idx, s_idx(dstr), 8, 0, vt, vd)

        total = 8 + len(sp_chunk) + len(rm_chunk) + len(body)
        return struct.pack("<HHI", RES_XML_TYPE, 8, total) + bytes(sp_chunk) + bytes(rm_chunk) + bytes(body)

    # ---- High-level manifest edits ----

    def set_attr(self, attrs: List[Attr], name: str, val_type: int, data: int, raw_value: Optional[str] = None) -> None:
        for a in attrs:
            if a.ns == ANDROID_NS and a.name == name:
                a.val_type = val_type
                a.data = data
                a.raw_value = raw_value
                return
        attrs.append(Attr(ANDROID_NS, name, raw_value, val_type, data))

    def patch_puretok(self, disable_components: Tuple[str, ...], app_label: str = "PureTok") -> Dict[str, int]:
        """Apply PureTok manifest edits: label, install permission, disable telemetry components, inject PureProvider & PureSettingsActivity."""
        stats = {"labeled": 0, "disabled": 0, "injected": 0}
        app_start_idx = None
        app_end_idx = None
        has_install_perm = False

        # Detect which elements represent launcher activities or <application>
        depth = 0
        stack: List[str] = []
        in_launcher_candidate = False
        launcher_attrs: Optional[List[Attr]] = None
        is_launcher = False

        for i, ch in enumerate(self.chunks):
            if ch.ctype == RES_XML_START_ELEMENT_TYPE:
                _, tag, _, _, _, attrs = ch.payload
                stack.append(tag)
                depth += 1

                if tag == "uses-permission":
                    pname = next((a.raw_value for a in attrs if a.ns == ANDROID_NS and a.name == "name"), None)
                    if pname == "android.permission.REQUEST_INSTALL_PACKAGES":
                        has_install_perm = True

                if tag == "application":
                    app_start_idx = i
                    self.set_attr(attrs, "label", TYPE_STRING, 0, app_label)
                    stats["labeled"] += 1

                if tag in ("activity", "activity-alias"):
                    in_launcher_candidate = True
                    launcher_attrs = attrs
                    is_launcher = False
                elif in_launcher_candidate and tag == "category":
                    for a in attrs:
                        if a.name == "name" and a.raw_value == "android.intent.category.LAUNCHER":
                            is_launcher = True

                if tag in ("service", "receiver", "provider"):
                    comp_name = next((a.raw_value for a in attrs if a.ns == ANDROID_NS and a.name == "name"), None)
                    if comp_name and any(comp_name.startswith(p) or comp_name == p for p in disable_components):
                        self.set_attr(attrs, "enabled", TYPE_INT_BOOLEAN, 0, None)
                        stats["disabled"] += 1

            elif ch.ctype == RES_XML_END_ELEMENT_TYPE:
                _, tag = ch.payload
                if tag in ("activity", "activity-alias") and in_launcher_candidate:
                    if is_launcher and launcher_attrs is not None:
                        self.set_attr(launcher_attrs, "label", TYPE_STRING, 0, app_label)
                        stats["labeled"] += 1
                    in_launcher_candidate = False
                    launcher_attrs = None
                    is_launcher = False
                if tag == "application":
                    app_end_idx = i
                if stack:
                    stack.pop()
                depth -= 1

        if app_end_idx is None:
            raise RuntimeError("<application> end tag not found in AndroidManifest.xml")

        # Inject PureProvider (startup hook before Application.onCreate) & PureSettingsActivity
        provider_attrs = [
            Attr(ANDROID_NS, "name", "app.puretok.core.PureProvider", TYPE_STRING, 0),
            Attr(ANDROID_NS, "exported", None, TYPE_INT_BOOLEAN, 0),
            Attr(ANDROID_NS, "authorities", "com.zhiliaoapp.musically.puretok", TYPE_STRING, 0),
            Attr(ANDROID_NS, "initOrder", None, TYPE_INT_DEC, 99999),
        ]
        activity_attrs = [
            Attr(ANDROID_NS, "theme", None, 0x01, 0x01030241),  # Theme.DeviceDefault.NoActionBar
            Attr(ANDROID_NS, "label", "PureTok Settings", TYPE_STRING, 0),
            Attr(ANDROID_NS, "name", "app.puretok.ui.PureSettingsActivity", TYPE_STRING, 0),
            Attr(ANDROID_NS, "exported", None, TYPE_INT_BOOLEAN, 0),
        ]
        injected = [
            XmlChunk(RES_XML_START_ELEMENT_TYPE, 0, None, (None, "provider", 0, 0, 0, provider_attrs)),
            XmlChunk(RES_XML_END_ELEMENT_TYPE, 0, None, (None, "provider")),
            XmlChunk(RES_XML_START_ELEMENT_TYPE, 0, None, (None, "activity", 0, 0, 0, activity_attrs)),
            XmlChunk(RES_XML_END_ELEMENT_TYPE, 0, None, (None, "activity")),
        ]
        self.chunks[app_end_idx:app_end_idx] = injected
        if not has_install_perm and app_start_idx is not None:
            perm_attrs = [
                Attr(ANDROID_NS, "name", "android.permission.REQUEST_INSTALL_PACKAGES", TYPE_STRING, 0),
            ]
            self.chunks[app_start_idx:app_start_idx] = [
                XmlChunk(RES_XML_START_ELEMENT_TYPE, 0, None, (None, "uses-permission", 0, 0, 0, perm_attrs)),
                XmlChunk(RES_XML_END_ELEMENT_TYPE, 0, None, (None, "uses-permission")),
            ]
        stats["injected"] = 2
        return stats
