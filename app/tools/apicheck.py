#!/usr/bin/env python3
"""minSdk check without an old android.jar.

Reads the bytecode references of every class under CLASSES (via `javap -c -p`) and looks each
android.*/java.*/javax.*/org.* reference up in the SDK's api-versions.xml. Anything introduced
after MIN_SDK is an error. Inherited members are resolved through <extends>/<implements>.

usage: apicheck.py <classes-dir> <api-versions.xml> <javap> [min-sdk]
"""
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

CHECKED = ("android/", "java/", "javax/", "org/json/", "org/xml/", "org/w3c/", "dalvik/")


def load_api(path):
    classes = {}
    for _, el in ET.iterparse(path, events=("end",)):
        if el.tag != "class":
            continue
        name = el.get("name")
        since = int(el.get("since", "1"))
        members = {}
        supers = []
        for ch in el:
            if ch.tag in ("method", "field"):
                members[ch.get("name")] = int(ch.get("since", since))
            elif ch.tag in ("extends", "implements"):
                supers.append(ch.get("name"))
        classes[name] = (since, members, supers)
        el.clear()
    return classes


def member_since(api, cls, member, seen=None):
    """since-level of member on cls or a supertype; None if unknown."""
    seen = seen or set()
    if cls in seen or cls not in api:
        return None
    seen.add(cls)
    _, members, supers = api[cls]
    if member in members:
        return members[member]
    for s in supers:
        r = member_since(api, s, member, seen)
        if r is not None:
            return r
    return None


REF = re.compile(r"// (Method|InterfaceMethod|Field|class) ([\w/$]+)(?:\.([\w<>$]+):(\S+))?")


def main():
    classes_dir, api_xml, javap = sys.argv[1:4]
    min_sdk = int(sys.argv[4]) if len(sys.argv) > 4 else 10
    api = load_api(api_xml)
    files = []
    for root, _, names in os.walk(classes_dir):
        files += [os.path.join(root, n) for n in names if n.endswith(".class")]
    out = subprocess.run([javap, "-c", "-p"] + files, capture_output=True, text=True, check=True).stdout
    errors = set()
    current = "?"
    for line in out.splitlines():
        m = re.match(r"^(?:public |final |abstract |private |protected |static )*(?:class|interface|enum) ([\w.$]+)", line)
        if m:
            current = m.group(1)
            continue
        r = REF.search(line)
        if not r:
            continue
        kind, owner, name, desc = r.groups()
        if not owner.startswith(CHECKED) or owner.startswith("java/lang/invoke"):
            continue
        if owner not in api:
            errors.add(f"{current}: {owner} not in android.jar API list")
            continue
        csince = api[owner][0]
        if csince > min_sdk:
            errors.add(f"{current}: class {owner} is API {csince}")
            continue
        if kind == "class" or not name:
            continue
        key = name if kind == "Field" else name + desc
        if name == "<init>":
            key = "<init>" + desc
        s = member_since(api, owner, key)
        if s is not None and s > min_sdk:
            errors.add(f"{current}: {owner}.{key} is API {s}")
    for e in sorted(errors):
        print("APICHECK ERROR " + e)
    print(f"apicheck: {len(files)} classes, minSdk {min_sdk}, {len(errors)} problem(s)")
    sys.exit(1 if errors else 0)


if __name__ == "__main__":
    main()
