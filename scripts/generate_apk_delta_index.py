#!/usr/bin/env python3

from __future__ import annotations

import hashlib
import json
import os
import struct
import sys
from dataclasses import dataclass

FASTCDC_THRESHOLD = 16384
MIN_SIZE = 4096
AVG_SIZE = 8192
MAX_SIZE = 32768
MASK_S = 0x000000003FFF0000
MASK_L = 0x000000000FFF0000
U64_MASK = 0xFFFFFFFFFFFFFFFF

GEAR = [
    int.from_bytes(
        hashlib.sha256(f"cymatic-fastcdc-v1:{i}".encode("ascii")).digest()[:8],
        "big",
    )
    for i in range(256)
]


@dataclass(frozen=True)
class ZipEntryLayout:
    header_offset: int
    data_offset: int
    compressed_size: int
    compression_method: int


def fastcdc_lengths(buf: memoryview, offset: int, length: int) -> list[int]:
    """Split a byte slice deterministically using FastCDC."""
    lengths: list[int] = []
    pos = 0
    while pos < length:
        remaining = length - pos
        if remaining <= MIN_SIZE:
            lengths.append(remaining)
            break

        max_len = min(remaining, MAX_SIZE)
        normal_size = min(max_len, AVG_SIZE)
        fp = 0
        cut = max_len

        base = offset + pos
        i = MIN_SIZE
        while i < normal_size:
            fp = ((fp << 1) + GEAR[buf[base + i]]) & U64_MASK
            if (fp & MASK_S) == 0:
                cut = i + 1
                break
            i += 1
        else:
            i = normal_size
            while i < max_len:
                fp = ((fp << 1) + GEAR[buf[base + i]]) & U64_MASK
                if (fp & MASK_L) == 0:
                    cut = i + 1
                    break
                i += 1

        lengths.append(cut)
        pos += cut
    return lengths


def parse_zip_layout(data: bytes) -> list[ZipEntryLayout] | None:
    size = len(data)
    if size < 22:
        return None

    search_start = max(0, size - 65557)
    eocd_offset = data.rfind(b"PK\x05\x06", search_start)
    if eocd_offset < 0 or eocd_offset + 22 > size:
        return None

    (
        disk_num,
        cd_disk,
        disk_entries,
        total_entries,
        cd_size,
        cd_offset,
        _comment_len,
    ) = struct.unpack_from("<HHHHIIH", data, eocd_offset + 4)

    if (
        disk_num != 0
        or cd_disk != 0
        or disk_entries == 0xFFFF
        or total_entries == 0xFFFF
        or cd_size == 0xFFFFFFFF
        or cd_offset == 0xFFFFFFFF
    ):
        return None

    if cd_offset + cd_size > eocd_offset:
        return None

    entries: list[ZipEntryLayout] = []
    cursor = cd_offset
    for _ in range(total_entries):
        if cursor + 46 > cd_offset + cd_size:
            return None
        if data[cursor : cursor + 4] != b"PK\x01\x02":
            return None

        (
            compression_method,
            compressed_size,
            name_len,
            extra_len,
            comment_len,
            local_header_offset,
        ) = struct.unpack_from("<H8xI4xHHH8xI", data, cursor + 10)

        if compressed_size == 0xFFFFFFFF or local_header_offset == 0xFFFFFFFF:
            return None

        if local_header_offset + 30 > size:
            return None
        if data[local_header_offset : local_header_offset + 4] != b"PK\x03\x04":
            return None

        lfh_name_len, lfh_extra_len = struct.unpack_from(
            "<HH", data, local_header_offset + 26
        )
        data_offset = local_header_offset + 30 + lfh_name_len + lfh_extra_len
        if data_offset + compressed_size > size:
            return None

        entries.append(
            ZipEntryLayout(
                header_offset=local_header_offset,
                data_offset=data_offset,
                compressed_size=compressed_size,
                compression_method=compression_method,
            )
        )
        cursor += 46 + name_len + extra_len + comment_len

    entries.sort(key=lambda e: e.header_offset)
    return entries


def segment_apk(data: bytes) -> list[tuple[int, int, bool]]:
    size = len(data)
    entries = parse_zip_layout(data)
    if entries is None:
        return [(0, size, size >= FASTCDC_THRESHOLD)]

    segments: list[tuple[int, int, bool]] = []
    cursor = 0
    for entry in entries:
        if entry.header_offset < cursor:
            return [(0, size, size >= FASTCDC_THRESHOLD)]
        if entry.header_offset > cursor:
            gap_len = entry.header_offset - cursor
            segments.append((cursor, gap_len, gap_len >= FASTCDC_THRESHOLD))

        header_len = entry.data_offset - entry.header_offset
        if header_len > 0:
            segments.append((entry.header_offset, header_len, False))

        if entry.compressed_size > 0:
            can_fastcdc = (
                entry.compression_method == 0
                and entry.compressed_size >= FASTCDC_THRESHOLD
            )
            segments.append((entry.data_offset, entry.compressed_size, can_fastcdc))

        cursor = entry.data_offset + entry.compressed_size

    if cursor < size:
        tail_len = size - cursor
        segments.append((cursor, tail_len, tail_len >= FASTCDC_THRESHOLD))

    return segments


def build_delta_index(apk_path: str) -> dict:
    with open(apk_path, "rb") as f:
        data = f.read()

    view = memoryview(data)
    apk_size = len(data)
    apk_sha256 = hashlib.sha256(view).hexdigest()

    chunks: list[str] = []
    covered = 0
    for offset, length, use_fastcdc in segment_apk(data):
        if use_fastcdc:
            sub_pos = offset
            for chunk_len in fastcdc_lengths(view, offset, length):
                digest = hashlib.sha256(view[sub_pos : sub_pos + chunk_len]).hexdigest()
                chunks.append(f"{chunk_len}:{digest}")
                sub_pos += chunk_len
                covered += chunk_len
        else:
            digest = hashlib.sha256(view[offset : offset + length]).hexdigest()
            chunks.append(f"{length}:{digest}")
            covered += length

    if covered != apk_size:
        raise RuntimeError(
            f"Segment coverage mismatch: covered={covered}, apk_size={apk_size}"
        )

    return {
        "format": 1,
        "apkName": os.path.basename(apk_path),
        "apkSize": apk_size,
        "apkSha256": apk_sha256,
        "chunks": chunks,
    }


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        print(
            f"Usage: {argv[0]} <input.apk> <output.delta.json>",
            file=sys.stderr,
        )
        return 2

    input_apk = argv[1]
    output_json = argv[2]

    index = build_delta_index(input_apk)
    out_dir = os.path.dirname(os.path.abspath(output_json))
    if out_dir:
        os.makedirs(out_dir, exist_ok=True)
    with open(output_json, "w", encoding="utf-8") as f:
        json.dump(index, f, separators=(",", ":"))
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
