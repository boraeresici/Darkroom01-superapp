#!/usr/bin/env python3
"""Extract the embedded DEX from Dalvik ODEX ('dey\\n') files. Usage: odex2dex.py <src_dir> <out_dir>"""
import os, struct, sys
src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
n = 0
for root, _, files in os.walk(src):
    for f in files:
        if not f.endswith('.odex'):
            continue
        p = os.path.join(root, f)
        b = open(p, 'rb').read()
        if b[:4] != b'dey\n':
            print('skip(not odex)', p); continue
        off, ln = struct.unpack_from('<II', b, 8)
        dex = b[off:off+ln]
        assert dex[:4] == b'dex\n', p
        open(os.path.join(out, f[:-5] + '.dex'), 'wb').write(dex)
        n += 1
print('extracted', n)
