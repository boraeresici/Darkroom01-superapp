#!/usr/bin/env python3
"""From Ghidra-decompiled libcameraex_jni.so.c: map JNI natives -> CameraEx::sendCommand(R) command ids.

Usage: cmd_map.py <libcameraex_jni.so.c>
Prints TSV: cmd_hex  cmd_dec  kind  jni_method  arg2  arg3   (one row per call site; helpers followed 2 levels)
"""
import re, sys
src = open(sys.argv[1], encoding='utf-8', errors='replace').read()
funcs = {}
for chunk in re.split(r'^// ==== ', src, flags=re.M)[1:]:
    head = chunk.split('\n', 1)[0]
    m = re.match(r'([0-9a-f]+) (\S+)(?:\s+\[(.*)\])?', head)
    if not m: continue
    addr, name, cmt = m.groups()
    funcs[name] = (chunk, cmt or '')

CALL = re.compile(r'android::CameraEx::(sendCommandR?)\(([^;]*?)\);', re.S)

def args_of(s):
    # split top-level commas
    out, depth, cur = [], 0, ''
    for ch in s:
        if ch == '(' : depth += 1
        if ch == ')' : depth -= 1
        if ch == ',' and depth == 0: out.append(cur.strip()); cur = ''
        else: cur += ch
    out.append(cur.strip())
    return out

def direct_calls(body):
    res = []
    for m in CALL.finditer(body):
        a = args_of(m.group(2))
        if len(a) >= 2:
            res.append((m.group(1), a[1], a[2] if len(a) > 2 else '', a[3] if len(a) > 3 else ''))
    return res

callee_re = re.compile(r'\b(FUN_[0-9a-f]+|[A-Za-z_]\w*::\w+)\(')
memo = {}
def calls(name, depth):
    if (name, depth) in memo: return memo[(name, depth)]
    body = funcs.get(name, ('', ''))[0]
    r = direct_calls(body)
    if depth > 0:
        for c in set(callee_re.findall(body)):
            if c in funcs and c != name and not c.startswith('jni_') and 'sendCommand' not in c:
                r += calls(c, depth - 1)
    memo[(name, depth)] = r
    return r

def lit(x):
    x = x.strip()
    try: return int(x, 0)
    except ValueError: return None

rows = []
for name, (body, cmt) in funcs.items():
    if not name.startswith('jni_'): continue
    jname = cmt[4:] if cmt.startswith('JNI ') else name
    for kind, cmd, a2, a3 in calls(name, 2):
        v = lit(cmd)
        rows.append((v if v is not None else 1 << 30, kind, jname, cmd, a2, a3))
print('cmd_hex\tcmd_dec\tkind\tjni_method\targ2\targ3')
for v, kind, j, cmd, a2, a3 in sorted(set(rows)):
    print('%s\t%s\t%s\t%s\t%s\t%s' % (hex(v) if v < (1 << 30) else cmd, v if v < (1 << 30) else '?', kind, j, a2[:40], a3[:40]))
