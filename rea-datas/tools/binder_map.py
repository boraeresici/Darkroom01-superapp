#!/usr/bin/env python3
"""Map Binder transaction codes -> server method names.

1) parse Ghidra-decompiled Bn<X>::onTransact: case code -> vtable slot offset (first `param_1 + 0xNN`)
2) resolve vtable slots of the implementing class from ELF dynamic relocations of the server .so

Usage: binder_map.py <client.c> <BnName e.g. BnCameraEx> <server.so> <vtable symbol (mangled)> [vtable_skip_words]
vtable_skip_words: words before the first virtual function (offset-to-top + typeinfo = 2 by default)
"""
import re, struct, subprocess, sys

c_file, bn, server, vt_sym = sys.argv[1:5]
skip = int(sys.argv[5]) if len(sys.argv) > 5 else 2

# --- 1) cases from decompiled onTransact (real one, not the thunk: take the longest body)
src = open(c_file, encoding='utf-8', errors='replace').read()
bodies = re.split(r'^// ==== ', src, flags=re.M)
cands = [b for b in bodies if re.match(r'\S+ android::%s::onTransact' % re.escape(bn), b)]
body = max(cands, key=len)
cases = {}
for m in re.finditer(r'case \(Parcel \*\)(0x[0-9a-f]+|\d+):(.*?)(?=case \(Parcel \*\)|default:|\Z)', body, re.S):
    code = int(m.group(1), 0)
    seg = m.group(2)
    o = re.search(r'\*\(int \*\)param_1 \+ (0x[0-9a-f]+)\)', seg)
    reads = re.findall(r'Parcel::(read\w+)', seg)
    writes = re.findall(r'Parcel::(write\w+)', seg)
    cases[code] = (int(o.group(1), 16) if o else None, reads, writes)

# --- 2) vtable from ELF (readelf-free: use our own tiny parser)
b = open(server, 'rb').read()
phoff = struct.unpack_from('<I', b, 0x1c)[0]
phentsize, phnum = struct.unpack_from('<HH', b, 0x2a)
ph = [struct.unpack_from('<8I', b, phoff + i * phentsize) for i in range(phnum)]
def v2o(va):
    for t, off, vaddr, _, fsz, _, _, _ in ph:
        if t == 1 and vaddr <= va < vaddr + fsz: return va - vaddr + off
dyn = [p for p in ph if p[0] == 2][0]
d = {}
for i in range(0, dyn[4], 8):
    t, v = struct.unpack_from('<iI', b, dyn[1] + i)
    if t == 0: break
    d.setdefault(t, v)
strtab, symtab, hashva = d[5], d[6], d[4]
nsym = struct.unpack_from('<I', b, v2o(hashva) + 4)[0]
def cstr(va):
    o = v2o(va); e = b.index(b'\0', o); return b[o:e].decode('latin1')
syms = []
for i in range(nsym):
    nm, val, sz, info, oth, shn = struct.unpack_from('<IIIBBH', b, v2o(symtab) + 16 * i)
    syms.append((cstr(strtab + nm), val, sz, shn))
by_addr = {}
for n, v, s, shn in syms:
    if shn and v: by_addr.setdefault(v & ~1, n)
rel = {}
for tag_off, tag_sz in ((17, 18), (23, 2)):   # DT_REL/DT_RELSZ, DT_JMPREL/DT_PLTRELSZ
    if tag_off in d:
        o = v2o(d[tag_off])
        for i in range(0, d[tag_sz], 8):
            r_off, r_info = struct.unpack_from('<II', b, o + i)
            typ, si = r_info & 0xff, r_info >> 8
            rel[r_off] = (typ, syms[si][0] if si else None)
vt = [s for s in syms if s[0] == vt_sym]
if not vt: sys.exit('vtable symbol not found: ' + vt_sym)
vt_va = vt[0][1]

def slot_name(off):
    va = vt_va + 4 * skip + off
    if va in rel and rel[va][1]:
        return rel[va][1]
    val = struct.unpack_from('<I', b, v2o(va))[0]
    return by_addr.get(val & ~1, 'fn_0x%x' % val)

def demangle(names):
    try:
        out = subprocess.run(['c++filt'], input='\n'.join(names), capture_output=True, text=True).stdout.splitlines()
        return out if len(out) == len(names) else names
    except Exception:
        return names

rows = sorted(cases.items())
names = demangle([slot_name(off) if off is not None else '-' for _, (off, _, _) in rows])
print('code\tslot\tmethod\treads\twrites')
for (code, (off, rd, wr)), nm in zip(rows, names):
    print('%d\t%s\t%s\t%s\t%s' % (code, hex(off) if off is not None else '-', nm.replace('android::', ''),
                                ','.join(x.replace('read', '') for x in rd), ','.join(x.replace('write', '') for x in wr)))
