#
# SPDX-FileCopyrightText: 2026 The LineageOS Project
# SPDX-License-Identifier: Apache-2.0
#

import os
import shutil
import zipfile
from fnmatch import fnmatch

from extract_utils.fixups_blob import (
    BlobFixupCtx,
    File,
)


# The SNPE 1.2.8 GPU runtime only accepts the Adreno models in its built-in
# table, while the newer Adreno driver reports this GPU as an Adreno 650.
# Turn the (unused here) Adreno 505 entry into an Adreno 650 one, using the
# same GPU family as Adreno 640: (offset, original, patched).
SNPE_LIB = 'lib/arm64-v8a/libSNPE_G.so'
SNPE_PATCHES = [
    # mov x2, #505 -> mov x2, #650
    (0xECE48, bytes.fromhex('223f80d2'), bytes.fromhex('425180d2')),
    # mov w2, #14 -> mov w2, #13
    (0xECE50, bytes.fromhex('c2018052'), bytes.fromhex('a2018052')),
]


def patch_snpe(data: bytes) -> bytes:
    patched = bytearray(data)
    for offset, old, new in SNPE_PATCHES:
        current = data[offset : offset + len(old)]
        if current not in (old, new):
            raise ValueError(f'Unexpected {SNPE_LIB} contents at {offset:#x}')
        patched[offset : offset + len(new)] = new
    return bytes(patched)


def blob_fixup(
    ctx: BlobFixupCtx,
    file: File,
    file_path: str,
    *args,
    tmp_dir: str,
    **kwargs,
):
    tmp_path = os.path.join(tmp_dir, 'file.zip')

    with (
        zipfile.ZipFile(file_path) as zin,
        zipfile.ZipFile(tmp_path, 'w') as zout,
    ):
        for info in zin.infolist():
            if not any(
                fnmatch(info.filename, pattern)
                for pattern in [
                    'lib/arm64-v8a/libgnustl_shared.so',
                    'lib/arm64-v8a/libSNPE_G.so',
                    'lib/arm64-v8a/libstfaceunlock.so',
                    'lib/arm64-v8a/libstfaceunlocksnpe.so',
                    'res/raw/*',
                ]
            ):
                continue

            out = zipfile.ZipInfo(info.filename, date_time=info.date_time)
            out.external_attr = info.external_attr
            out.internal_attr = info.internal_attr
            out.create_system = info.create_system
            out.compress_type = zipfile.ZIP_STORED

            base = zout.fp.tell() + 30 + len(out.filename.encode('utf-8'))
            pad = (-(base + 4)) % 4096
            out.extra = b'\x9d\x99' + pad.to_bytes(2, 'little') + b'\x00' * pad

            data = zin.read(info.filename)
            if info.filename == SNPE_LIB:
                data = patch_snpe(data)

            zout.writestr(out, data)

    shutil.copy2(tmp_path, file_path)
