#!/usr/bin/env python3
"""Recover JNINativeMethod tables {name, signature, fnPtr} from 32-bit ARM ELF .so files.

Usage: jnimap.py out.tsv lib1.so [lib2.so ...]
Output TSV: lib  fn_vaddr(thumb bit stripped)  thumb  name  signature
Also emits NEEDED libs and register_* / JNI_OnLoad exports to out.tsv.meta
"""
import re, struct, sys

SIG = re.compile(rb'^\((\[*([ZBCSIJFDV]|L[\w/$]+;))*\)\[*([ZBCSIJFDV]|L[\w/$]+;)$')
NAME = re.compile(rb'^[A-Za-z_$][\w$]*$')


class Elf:
    def __init__(self, b):
        self.b = b
        assert b[:4] == b'\x7fELF' and b[4] == 1
        (self.phoff, self.shoff) = struct.unpack_from('<II', b, 0x1c)
        phentsize, phnum, shentsize, shnum, shstrndx = struct.unpack_from('<HHHHH', b, 0x2a)
        self.ph = [struct.unpack_from('<8I', b, self.phoff + i * phentsize) for i in range(phnum)]
        self.sh = [struct.unpack_from('<10I', b, self.shoff + i * shentsize) for i in range(shnum)] if self.shoff else []

    def v2o(self, va):
        for (typ, off, vaddr, _, filesz, _, _, _) in self.ph:
            if typ == 1 and vaddr <= va < vaddr + filesz:
                return va - vaddr + off
        return None

    def exec_range(self, va):
        for (typ, off, vaddr, _, filesz, memsz, flg, _) in self.ph:
            if typ == 1 and flg & 1 and vaddr <= va < vaddr + memsz:
                return True
        return False

    def cstr(self, va, maxlen=256):
        o = self.v2o(va)
        if o is None: return None
        e = self.b.find(b'\0', o, o + maxlen)
        return self.b[o:e] if e > o else None

    def dynamic(self):
        dyn = [p for p in self.ph if p[0] == 2]
        if not dyn: return {}, []
        off, sz = dyn[0][1], dyn[0][4]
        ents = [struct.unpack_from('<iI', self.b, off + i) for i in range(0, sz, 8)]
        d = {}
        needed = []
        for t, v in ents:
            if t == 0: break
            if t == 1: needed.append(v)
            else: d[t] = v
        strtab = d.get(5)
        names = [self.cstr(strtab + n).decode() for n in needed] if strtab else []
        return d, names

    def exports(self):
        d, _ = self.dynamic()
        symtab, strtab, hashva = d.get(6), d.get(5), d.get(4)
        if not (symtab and strtab and hashva): return []
        nchain = struct.unpack_from('<I', self.b, self.v2o(hashva) + 4)[0]
        out = []
        so = self.v2o(symtab)
        for i in range(nchain):
            name, value, size, info, other, shndx = struct.unpack_from('<IIIBBH', self.b, so + 16 * i)
            if shndx and value:
                n = self.cstr(strtab + name)
                if n: out.append((n.decode('latin1'), value))
        return out


def scan(path):
    b = open(path, 'rb').read()
    e = Elf(b)
    base = struct.unpack_from('<I', b, len(b) - 8)[0] if b[-4:] == b'PRE ' else 0  # Android prelink
    e.base = base
    rows = []
    for (typ, off, vaddr, _, filesz, _, flg, _) in e.ph:
        if typ != 1 or flg & 1:   # only non-exec (data) segments
            continue
        for o in range(off, off + filesz - 12, 4):
            p0, p1, p2 = struct.unpack_from('<III', b, o)
            if base:
                p0, p1, p2 = (p0 - base) & 0xffffffff, (p1 - base) & 0xffffffff, (p2 - base) & 0xffffffff
            if not (p0 and p1 and p2) or not e.exec_range(p2 & ~1):
                continue
            s1 = e.cstr(p1)
            if not s1 or not s1.startswith(b'(') or not SIG.match(s1):
                continue
            s0 = e.cstr(p0)
            if not s0 or not NAME.match(s0):
                continue
            rows.append((p2 & ~1, p2 & 1, s0.decode(), s1.decode()))
    return e, rows


def main():
    out = sys.argv[1]
    with open(out, 'w') as f, open(out + '.meta', 'w') as m:
        f.write('lib\tfn_vaddr\tthumb\tname\tsignature\n')
        for p in sys.argv[2:]:
            lib = p.rsplit('/', 1)[-1]
            try:
                e, rows = scan(p)
            except Exception as ex:
                m.write('%s\tERROR %s\n' % (lib, ex)); continue
            _, needed = e.dynamic()
            ex = [n for n, _ in e.exports() if n == 'JNI_OnLoad' or 'register_' in n or n.startswith('Java_')]
            m.write('%s\tjni_methods=%d\tprelink=0x%x\tNEEDED=%s\tEXPORTS=%s\n' % (lib, len(rows), getattr(e, 'base', 0), ','.join(needed), ','.join(ex)))
            for r in rows:
                f.write('%s\t0x%08x\t%d\t%s\t%s\n' % (lib, r[0], r[1], r[2], r[3]))
    print('ok', out)


if __name__ == '__main__':
    main()
