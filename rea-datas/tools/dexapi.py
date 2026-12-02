#!/usr/bin/env python3
"""Dump the public API surface of DEX files as sorted, diffable lines.

Usage: dexapi.py [--prefix com/sony] [--all] out.txt file1.dex [file2.dex ...]
Lines:
  C <class> extends <super> implements <...> [flags]
  F <class>.<name>:<type> [flags] = <static value>
  M <class>.<name>(<params>)<ret> [flags]
By default only public/protected members are emitted (--all for everything).
"""
import struct, sys

ACC = [(0x1, 'public'), (0x2, 'private'), (0x4, 'protected'), (0x8, 'static'), (0x10, 'final'),
       (0x20, 'synchronized'), (0x100, 'native'), (0x200, 'interface'), (0x400, 'abstract'),
       (0x4000, 'enum'), (0x2000, 'annotation')]


def flags(v, is_method=False):
    out = []
    for bit, name in ACC:
        if v & bit:
            if is_method and bit == 0x20 and not (v & 0x20000):
                pass
            out.append(name)
    return ' '.join(out)


def uleb(b, o):
    r = s = 0
    while True:
        x = b[o]; o += 1
        r |= (x & 0x7f) << s; s += 7
        if not x & 0x80:
            return r, o


def human(t):
    arr = 0
    while t.startswith('['):
        arr += 1; t = t[1:]
    prim = {'V': 'void', 'Z': 'boolean', 'B': 'byte', 'S': 'short', 'C': 'char', 'I': 'int',
            'J': 'long', 'F': 'float', 'D': 'double'}
    if t.startswith('L'):
        t = t[1:-1].replace('/', '.')
    else:
        t = prim.get(t, t)
    return t + '[]' * arr


class Dex:
    def __init__(self, data):
        self.b = b = data
        (self.str_n, self.str_off, self.type_n, self.type_off, self.proto_n, self.proto_off,
         self.field_n, self.field_off, self.meth_n, self.meth_off, self.cls_n, self.cls_off) = \
            struct.unpack_from('<12I', b, 0x38)
        self._s = {}

    def s(self, i):
        if i in self._s:
            return self._s[i]
        off = struct.unpack_from('<I', self.b, self.str_off + 4 * i)[0]
        _, o = uleb(self.b, off)
        e = self.b.index(b'\0', o)
        v = self.b[o:e].decode('utf-8', 'replace')  # MUTF-8 approx
        self._s[i] = v
        return v

    def t(self, i):
        return self.s(struct.unpack_from('<I', self.b, self.type_off + 4 * i)[0])

    def proto(self, i):
        shorty, ret, poff = struct.unpack_from('<III', self.b, self.proto_off + 12 * i)
        params = []
        if poff:
            n = struct.unpack_from('<I', self.b, poff)[0]
            params = [self.t(struct.unpack_from('<H', self.b, poff + 4 + 2 * k)[0]) for k in range(n)]
        return params, self.t(ret)

    def field(self, i):
        c, ty, nm = struct.unpack_from('<HHI', self.b, self.field_off + 8 * i)
        return self.t(c), self.t(ty), self.s(nm)

    def method(self, i):
        c, p, nm = struct.unpack_from('<HHI', self.b, self.meth_off + 8 * i)
        return self.t(c), self.proto(p), self.s(nm)

    def encoded_value(self, o):
        h = self.b[o]; o += 1
        typ, arg = h & 0x1f, h >> 5
        def raw(n, signed=False):
            v = int.from_bytes(self.b[o:o + n], 'little')
            if signed and n and v & (1 << (8 * n - 1)):
                v -= 1 << (8 * n)
            return v
        n = arg + 1
        if typ == 0x00: return raw(1, True), o + 1
        if typ in (0x02,): return raw(n, True), o + n
        if typ == 0x03: return 'char:%d' % raw(n), o + n
        if typ in (0x04, 0x06): return raw(n, True), o + n
        if typ == 0x10:
            v = int.from_bytes(self.b[o:o + n], 'little') << (8 * (4 - n))
            return struct.unpack('<f', struct.pack('<I', v & 0xffffffff))[0], o + n
        if typ == 0x11:
            v = int.from_bytes(self.b[o:o + n], 'little') << (8 * (8 - n))
            return struct.unpack('<d', struct.pack('<Q', v & 0xffffffffffffffff))[0], o + n
        if typ == 0x17: return repr(self.s(raw(n))), o + n
        if typ == 0x18: return 'class:' + self.t(raw(n)), o + n
        if typ == 0x19 or typ == 0x1b: return 'field', o + n
        if typ == 0x1a: return 'method', o + n
        if typ == 0x1c:
            cnt, o = uleb(self.b, o)
            vals = []
            for _ in range(cnt):
                v, o = self.encoded_value(o); vals.append(v)
            return vals, o
        if typ == 0x1d:
            _, o = uleb(self.b, o); cnt, o = uleb(self.b, o)
            for _ in range(cnt):
                _, o = uleb(self.b, o); _, o = self.encoded_value(o)
            return 'annotation', o
        if typ == 0x1e: return 'null', o
        if typ == 0x1f: return bool(arg), o
        return '?%x' % typ, o + n

    def classes(self):
        for k in range(self.cls_n):
            (ci, acc, sup, ifoff, src, annoff, dataoff, svoff) = struct.unpack_from('<8I', self.b, self.cls_off + 32 * k)
            name = self.t(ci)
            supn = self.t(sup) if sup != 0xffffffff else None
            ifaces = []
            if ifoff:
                n = struct.unpack_from('<I', self.b, ifoff)[0]
                ifaces = [self.t(struct.unpack_from('<H', self.b, ifoff + 4 + 2 * j)[0]) for j in range(n)]
            sfields, ifields, dmeth, vmeth = [], [], [], []
            if dataoff:
                o = dataoff
                ns, o = uleb(self.b, o); ni, o = uleb(self.b, o); nd, o = uleb(self.b, o); nv, o = uleb(self.b, o)
                for lst, cnt, is_m in ((sfields, ns, False), (ifields, ni, False), (dmeth, nd, True), (vmeth, nv, True)):
                    idx = 0
                    for _ in range(cnt):
                        d, o = uleb(self.b, o); idx += d
                        a, o = uleb(self.b, o)
                        if is_m:
                            _, o = uleb(self.b, o)
                        lst.append((idx, a))
            svals = []
            if svoff:
                svals, _ = self.encoded_value_array(svoff)
            yield name, acc, supn, ifaces, sfields, ifields, dmeth, vmeth, svals

    def encoded_value_array(self, o):
        cnt, o = uleb(self.b, o)
        vals = []
        for _ in range(cnt):
            v, o = self.encoded_value(o); vals.append(v)
        return vals, o


def main():
    args = sys.argv[1:]
    prefix = None; show_all = False
    while args and args[0].startswith('--'):
        a = args.pop(0)
        if a == '--prefix': prefix = args.pop(0)
        elif a == '--all': show_all = True
    out, files = args[0], args[1:]
    lines = []
    vis = lambda a: show_all or (a & 0x5)
    for f in files:
        d = Dex(open(f, 'rb').read())
        src = f.rsplit('/', 1)[-1]
        for name, acc, sup, ifs, sf, inf, dm, vm, sv in d.classes():
            if prefix and not name.startswith('L' + prefix):
                continue
            if not vis(acc) and '$' not in name:
                continue
            cn = human(name)
            lines.append('C %s extends %s%s [%s] <%s>' % (cn, human(sup) if sup else '-',
                         (' implements ' + ','.join(map(human, ifs))) if ifs else '', flags(acc), src))
            for i, (fi, a) in enumerate(sf):
                if not vis(a): continue
                _, ty, nm = d.field(fi)
                val = (' = %s' % (sv[i],)) if i < len(sv) else ''
                lines.append('F %s.%s:%s [%s]%s' % (cn, nm, human(ty), flags(a), val))
            for fi, a in inf:
                if not vis(a): continue
                _, ty, nm = d.field(fi)
                lines.append('F %s.%s:%s [%s]' % (cn, nm, human(ty), flags(a)))
            for mi, a in dm + vm:
                if not vis(a): continue
                _, (ps, ret), nm = d.method(mi)
                lines.append('M %s.%s(%s)%s [%s]' % (cn, nm, ','.join(map(human, ps)), human(ret), flags(a, True)))
    lines = sorted(set(lines))
    open(out, 'w').write('\n'.join(lines) + '\n')
    print(out, len(lines), 'lines')


if __name__ == '__main__':
    main()
