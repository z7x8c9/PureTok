"""Fast APK zip rewriter that preserves compression and 4-byte alignment for resources.arsc / native libs."""

from __future__ import annotations

import os
import struct
import zipfile
from typing import Callable, Dict, Optional, Set, Tuple

STORED = zipfile.ZIP_STORED
DEFLATED = zipfile.ZIP_DEFLATED


class ApkRewriter:
    def __init__(self, src_path: str):
        self.src_path = src_path
        self._zin = zipfile.ZipFile(src_path, "r")
        self._entries: Dict[str, zipfile.ZipInfo] = {i.filename: i for i in self._zin.infolist()}
        self._replaced: Dict[str, Tuple[bytes, int]] = {}
        self._removed: Set[str] = set()

    def names(self) -> Set[str]:
        return (set(self._entries) | set(self._replaced)) - self._removed

    def has(self, name: str) -> bool:
        return name in self.names()

    def read(self, name: str) -> bytes:
        if name in self._replaced:
            return self._replaced[name][0]
        return self._zin.read(name)

    def replace(self, name: str, data: bytes, compress_type: Optional[int] = None) -> None:
        if compress_type is None:
            old = self._entries.get(name)
            compress_type = old.compress_type if old is not None else DEFLATED
        self._removed.discard(name)
        self._replaced[name] = (data, compress_type)

    def add(self, name: str, data: bytes, compress_type: int = DEFLATED) -> None:
        self._removed.discard(name)
        self._replaced[name] = (data, compress_type)

    def remove(self, name: str) -> None:
        self._replaced.pop(name, None)
        self._removed.add(name)

    def drop_signature(self) -> int:
        dropped = 0
        for name in list(self.names()):
            if name.startswith("META-INF/") and (
                name.endswith((".SF", ".RSA", ".DSA", ".EC")) or name == "META-INF/MANIFEST.MF"
            ):
                self.remove(name)
                dropped += 1
        return dropped

    def write(self, dst_path: str, on_progress: Optional[Callable[[int, int], None]] = None) -> None:
        os.makedirs(os.path.dirname(os.path.abspath(dst_path)), exist_ok=True)
        order = [i.filename for i in self._zin.infolist() if i.filename not in self._removed]
        for k in sorted(self._replaced):
            if k not in self._entries:
                order.append(k)

        total = len(order)
        with zipfile.ZipFile(dst_path, "w") as zout:
            for idx, name in enumerate(order):
                if name in self._replaced:
                    data, ctype = self._replaced[name]
                    zi = zipfile.ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
                    zi.compress_type = ctype
                    if ctype == STORED:
                        # Ensure 4-byte alignment (or 4096 for .so)
                        align = 4096 if name.endswith(".so") else 4
                        header_len = 30 + len(name.encode("utf-8"))
                        cur_pos = zout.fp.tell()
                        rem = (cur_pos + header_len) % align
                        if rem:
                            pad = align - rem
                            # Extra field ID 0xFFFF padding
                            if pad < 4:
                                pad += align
                            zi.extra = struct.pack("<HH", 0xFFFF, pad - 4) + b"\x00" * (pad - 4)
                    zout.writestr(zi, data, compress_type=ctype)
                else:
                    src_info = self._entries[name]
                    data = self._zin.read(name)
                    zi = zipfile.ZipInfo(name, date_time=src_info.date_time)
                    zi.compress_type = src_info.compress_type
                    zi.external_attr = src_info.external_attr
                    if src_info.compress_type == STORED:
                        align = 4096 if name.endswith(".so") else 4
                        header_len = 30 + len(name.encode("utf-8"))
                        cur_pos = zout.fp.tell()
                        rem = (cur_pos + header_len) % align
                        if rem:
                            pad = align - rem
                            if pad < 4:
                                pad += align
                            zi.extra = struct.pack("<HH", 0xFFFF, pad - 4) + b"\x00" * (pad - 4)
                    zout.writestr(zi, data, compress_type=src_info.compress_type)
                if on_progress and (idx % 2000 == 0 or idx + 1 == total):
                    on_progress(idx + 1, total)

    def close(self) -> None:
        self._zin.close()
