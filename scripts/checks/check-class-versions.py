#!/usr/bin/env python3
"""Checks the class-file version of every compiled Java module against ADR 0020.

The libraries (qopt-protocol, qopt-collector-core, both starters, qopt-temporal, qopt-verdict, qopt-replay, qopt-scenario,
qopt-compare) run inside target
applications or are used by the services and must load on Java 17: class-file major version 61. The service side
(every other module with classes) is compiled for Java 25: major version 69. Reads target/classes and
target/test-classes of each module after a build (for example ./mvnw verify) and prints one line per module.
Exit status 1 when a class has another version or no module was built. Python 3 standard library only.
"""
import glob
import os
import struct
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
JAVA_17 = 61
JAVA_25 = 69
LIBRARIES = {"qopt-protocol", "qopt-collector-core", "qopt-spring-boot3-starter", "qopt-spring-boot4-starter", "qopt-temporal",
             "qopt-verdict", "qopt-replay", "qopt-scenario", "qopt-compare"}


def major_version(path):
    with open(path, "rb") as f:
        magic, _minor, major = struct.unpack(">IHH", f.read(8))
    if magic != 0xCAFEBABE:
        raise ValueError(path + " is not a class file")
    return major


def main():
    failures = 0
    checked = 0
    for module_dir in sorted(glob.glob(os.path.join(ROOT, "qopt-*"))):
        module = os.path.basename(module_dir)
        classes = [p for d in ("classes", "test-classes")
                   for p in glob.glob(os.path.join(module_dir, "target", d, "**", "*.class"), recursive=True)]
        if not classes:
            continue
        expected = JAVA_17 if module in LIBRARIES else JAVA_25
        found = {}
        for path in classes:
            found.setdefault(major_version(path), []).append(path)
        checked += 1
        if set(found) == {expected}:
            print(f"{module}: {len(classes)} classes, major version {expected}")
        else:
            failures += 1
            for version, paths in sorted(found.items()):
                if version != expected:
                    rel = os.path.relpath(paths[0], ROOT)
                    print(f"{module}: {len(paths)} classes with major version {version}, expected {expected}"
                          f" (e.g. {rel})")
    built = {os.path.basename(os.path.dirname(os.path.dirname(d)))
             for d in glob.glob(os.path.join(ROOT, "qopt-*", "target", "classes"))}
    missing = LIBRARIES - built
    if checked == 0:
        print("no compiled classes found; build first (./mvnw verify)")
        return 1
    if missing:
        print("libraries not built: " + ", ".join(sorted(missing)))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
