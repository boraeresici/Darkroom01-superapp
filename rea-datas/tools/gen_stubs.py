#!/usr/bin/env python3
"""Generate compile-only Java stubs for the Sony Scalar SDK from dexapi.py .norm dumps.

Usage: gen_stubs.py <out_src_dir> <report.txt> a.norm [b.norm ...]
With several .norm files only the COMMON subset is emitted (identical line in every file).
Constants whose value differs between inputs are dropped (must be read at runtime).
"""
import collections, os, re, sys

out, report, inputs = sys.argv[1], sys.argv[2], sys.argv[3:]
sets = [set(l.rstrip('\n') for l in open(p) if l.strip()) for p in inputs]
common = set.intersection(*sets)

# constants present in all inputs by name but with different values
def const_key(l):
    m = re.match(r'F (\S+?):(\S+) \[(.*?)\] = ', l)
    return m.group(0) if m else None
byname = [collections.defaultdict(set) for _ in sets]
for i, s in enumerate(sets):
    for l in s:
        k = const_key(l)
        if k: byname[i][k].add(l)
divergent = sorted(k for k in byname[0] if all(k in b for b in byname[1:]) and any(b[k] != byname[0][k] for b in byname[1:]))

CL = re.compile(r'C (\S+) extends (\S+)(?: implements (\S+))? \[(.*)\]$')
FL = re.compile(r'F (\S+)\.(\w+):(\S+) \[(.*?)\](?: = (.*))?$')
ML = re.compile(r'M (\S+)\.([\w<>$]+)\((.*?)\)(\S+) \[(.*)\]$')

classes, fields, methods = {}, collections.defaultdict(list), collections.defaultdict(list)
for l in sorted(common):
    if m := CL.match(l):
        classes[m.group(1)] = dict(sup=m.group(2), ifs=(m.group(3) or '').split(',') if m.group(3) else [], fl=m.group(4).split())
    elif m := FL.match(l):
        c, n, t, fl, v = m.groups(); fields[c].append((n, t, fl.split(), v))
    elif m := ML.match(l):
        c, n, p, r, fl = m.groups(); methods[c].append((n, [x for x in p.split(',') if x], r, fl.split()))

def anon(c): return any(part.isdigit() for part in c.split('$')[1:])
def jt(t): return t.replace('$', '.')
PRIM = {'boolean': 'false', 'byte': '(byte)0', 'short': '(short)0', 'char': "'\\0'", 'int': '0', 'long': '0L', 'float': '0f', 'double': '0d'}
def default(t): return PRIM.get(t, '(%s)null' % jt(t))
def visible(fl): return 'public' in fl or 'protected' in fl
def mods(fl, keep):  return ' '.join(x for x in fl if x in keep)

def lit(t, v):
    if v is None: return None
    if t == 'java.lang.String':
        if v.startswith("'"):
            s = eval(v)  # repr() of a python str
            return '"' + s.replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n').replace('\r', '\\r').replace('\t', '\\t') + '"'
        return None
    if t == 'boolean': return 'true' if v == 'True' else 'false'
    if t == 'long': return v + 'L'
    if t == 'float':
        f = float(v); return 'Float.NaN' if f != f else ('%rF' % f).replace('inf', 'Infinity') if abs(f) != float('inf') else ('Float.POSITIVE_INFINITY' if f > 0 else 'Float.NEGATIVE_INFINITY')
    if t == 'double':
        f = float(v); return 'Double.NaN' if f != f else (repr(f) if abs(f) != float('inf') else ('Double.POSITIVE_INFINITY' if f > 0 else 'Double.NEGATIVE_INFINITY'))
    if t == 'char': return "(char)%s" % v.split(':')[-1]
    if t in ('int', 'short', 'byte'):
        return ('(%s)' % t if t != 'int' else '') + v
    return None

keep_cls = {c for c in classes if not anon(c) and visible(classes[c]['fl'])}
# a nested class is only emitted if its whole outer chain is emitted
keep_cls = {c for c in keep_cls if all('$'.join(c.split('$')[:i]) in keep_cls for i in range(1, c.count('$') + 1))}
SONY = re.compile(r'com\.sony\.[\w.$]+')
def refs_ok(*types):
    # every com.sony type referenced must be emitted (a6000 hides some nested types as package-private)
    for t in types:
        for r in SONY.findall(t or ''):
            r = r.rstrip('[]')
            if r not in keep_cls: return False
    return True
for c in list(keep_cls):
    info = classes[c]
    info['ifs'] = [i for i in info['ifs'] if refs_ok(i)]
dropped = []
for c in list(methods):
    keep = [m for m in methods[c] if refs_ok(m[2], *m[1])]
    dropped += ['%s.%s' % (c, m[0]) for m in methods[c] if m not in keep]
    methods[c] = keep
for c in list(fields):
    fields[c] = [f for f in fields[c] if refs_ok(f[1])]
children = collections.defaultdict(list)
for c in sorted(keep_cls):
    if '$' in c: children[c.rsplit('$', 1)[0]].append(c)

def ctor_call(sup, own=None):
    if sup not in classes and own and (sup.startswith('android.view.') or sup.startswith('android.widget.')):
        return 'super(%s);' % ', '.join('p%d' % i for i in range(len(own)))  # e.g. View(Context[, AttributeSet])
    if sup in classes:
        cs = [m for m in methods[sup] if m[0] == '<init>']
        if cs and not any(not m[1] for m in cs):
            return 'super(%s);' % ', '.join(default(p) for p in cs[0][1])
    return ''

def emit(c, ind):
    info = classes[c]; fl = info['fl']; simple = c.rsplit('.', 1)[-1].split('$')[-1]
    is_if, is_enum, is_ann = 'interface' in fl, 'enum' in fl, 'annotation' in fl
    kind = '@interface' if is_ann else 'interface' if is_if else 'enum' if is_enum else 'class'
    m = [x for x in fl if x in ('public', 'protected')]
    if '$' in c: m.append('static')
    if 'abstract' in fl and not is_if: m.append('abstract')
    if 'final' in fl and kind == 'class': m.append('final')
    head = ' '.join(m + [kind, simple])
    sup = info['sup']
    if kind == 'class' and sup not in ('java.lang.Object', '-'):
        head += ' extends ' + jt(sup)
    ifs = [jt(i) for i in info['ifs'] if i and not (is_ann and i == 'java.lang.annotation.Annotation')]
    if ifs and not is_ann:
        head += (' extends ' if is_if else ' implements ') + ', '.join(ifs)
    L = [ind + head + ' {']
    if is_enum:
        consts = [f[0] for f in fields[c] if f[1] == c and 'enum' in f[2]]
        L.append(ind + '    ' + ', '.join(consts) + ';')
    for n, t, ffl, v in fields[c]:
        if is_enum and t == c and 'enum' in ffl: continue
        if not visible(ffl): continue
        mm = mods(ffl, ('public', 'protected', 'static', 'final'))
        val = lit(t, v) if 'static' in ffl and 'final' in ffl else None
        if 'final' in ffl and val is None:
            val = default(t)
        if is_if:
            if val is None: continue
            L.append('%s    %s %s = %s;' % (ind, jt(t), n, val)); continue
        L.append('%s    %s %s %s%s;' % (ind, mm, jt(t), n, (' = ' + val) if val else ''))
    seen = {}
    for n, ps, r, mfl in methods[c]:
        if n == '<clinit>' or not visible(mfl): continue
        if is_enum and (n in ('values', 'valueOf') or n == '<init>'): continue
        key = (n, tuple(ps))
        if key in seen and r == 'java.lang.Object': continue
        seen[key] = (n, ps, r, mfl)
    for n, ps, r, mfl in seen.values():
        args = ', '.join('%s p%d' % (jt(p), i) for i, p in enumerate(ps))
        if n == '<init>':
            if is_if or is_ann: continue
            L.append('%s    %s %s(%s) { %s throw new RuntimeException("Stub!"); }' % (ind, mods(mfl, ('public', 'protected')), simple, args, ctor_call(info['sup'], ps)))
            continue
        if is_ann:
            L.append('%s    %s %s();' % (ind, jt(r), n)); continue
        if is_if:
            L.append('%s    %s%s %s(%s);' % (ind, 'static ' if 'static' in mfl else '', jt(r), n, args)) if 'static' not in mfl else None
            continue
        mm = mods(mfl, ('public', 'protected', 'static', 'final', 'abstract', 'native'))
        mm = mm.replace('native', '').strip()
        body = ';' if 'abstract' in mfl else ' { throw new RuntimeException("Stub!"); }'
        L.append('%s    %s %s %s(%s)%s' % (ind, mm, jt(r), n, args, body))
    # implicit ctor for classes whose super lacks a no-arg ctor and that have no visible ctor
    if kind == 'class' and not any(x[0] == '<init>' for x in seen.values()):
        call = ctor_call(info['sup'])
        if call: L.append('%s    private %s() { %s throw new RuntimeException("Stub!"); }' % (ind, simple, call))
    for ch in children[c]:
        L += emit(ch, ind + '    ')
    L.append(ind + '}')
    return L

n = 0
for c in sorted(keep_cls):
    if '$' in c: continue
    pkg, simple = c.rsplit('.', 1)
    d = os.path.join(out, *pkg.split('.')); os.makedirs(d, exist_ok=True)
    with open(os.path.join(d, simple + '.java'), 'w') as f:
        f.write('// AUTO-GENERATED compile-only stub (common a6000/a6500 Scalar API). Do not ship.\n')
        f.write('package %s;\n\n' % pkg + '\n'.join(emit(c, '')) + '\n')
    n += 1
with open(report, 'w') as f:
    f.write('# Methods dropped (reference types not visible on both bodies)\n' + ''.join(d + '\n' for d in sorted(set(dropped))) + '\n')
    f.write('# Divergent constants (dropped from stub; read at runtime)\n')
    for k in divergent:
        vals = [sorted(b[k])[0].split(' = ')[-1] for b in byname]
        f.write('%s  %s\n' % (k.split(' [')[0][2:], ' | '.join(vals)))
print('top-level classes:', n, 'divergent constants:', len(divergent))
