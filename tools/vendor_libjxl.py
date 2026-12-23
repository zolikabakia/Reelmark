#!/usr/bin/env python3
"""Vendor the JPEG XL encoder (libjxl) into third_party/ for an offline ndk-build.

Usage: python tools/vendor_libjxl.py <libjxl checkout> [out=third_party/libjxl]
The checkout must have its highway, brotli and skcms submodules
(git clone --branch v0.11.1 https://github.com/libjxl/libjxl; git submodule update --init
third_party/highway third_party/brotli third_party/skcms). Only what the encoder needs is copied:
libjxl's base, colour-management, decoder-core and encoder sources (its own CMake lists), the
public headers, highway, brotli's common + encoder parts, skcms, and every licence. The headers
CMake would generate (version.h, the export headers) are written here, and src/main/cpp/sources.mk
lists the sources for ndk-build. Run once; the result is committed, so builds need no network.

The version stamped into version.h is read from the checkout's lib/CMakeLists.txt (#183).
src/main/cpp/sources.mk is only rewritten for the default OUT; vendoring elsewhere (a trial run)
writes its list beside OUT instead (<OUT>-sources.mk), so the real build is never changed (#183).
"""
import os
import re
import shutil
import sys

SRC = sys.argv[1]
APP = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_OUT = os.path.join(APP, "third_party", "libjxl")
OUT = os.path.abspath(sys.argv[2]) if len(sys.argv) > 2 else DEFAULT_OUT


def version():
    """The checkout's own version (lib/CMakeLists.txt), as (major, minor, patch)."""
    text = open(os.path.join(SRC, "lib", "CMakeLists.txt"), encoding="utf-8").read()
    v = []
    for k in ("MAJOR", "MINOR", "PATCH"):
        m = re.search(r"set\(JPEGXL_%s_VERSION (\d+)\)" % k, text)
        if not m:
            sys.exit("no JPEGXL_%s_VERSION in the checkout's lib/CMakeLists.txt" % k)
        v.append(int(m.group(1)))
    return tuple(v)


VERSION = version()


def lists():
    text = open(os.path.join(SRC, "lib", "jxl_lists.cmake"), encoding="utf-8").read()
    out = {}
    for name, body in re.findall(r"set\((JPEGXL_INTERNAL_\w+_SOURCES)\n(.*?)\)", text, re.S):
        out[name] = [l.strip() for l in body.split("\n") if l.strip()]
    return out


def copy(rel_from, rel_to=None):
    s = os.path.join(SRC, rel_from)
    d = os.path.join(OUT, rel_to or rel_from)
    os.makedirs(os.path.dirname(d), exist_ok=True)
    shutil.copyfile(s, d)


def copy_tree(rel, keep):
    base = os.path.join(SRC, rel)
    for root, _, files in os.walk(base):
        for f in files:
            p = os.path.relpath(os.path.join(root, f), SRC)
            if keep(p.replace(os.sep, "/")):
                copy(p)


def main():
    if os.path.exists(OUT):
        sys.exit(OUT + " exists: move it away first")
    L = lists()
    # the same set as upstream's default library (JPEG transcoding and boxes on, as tested there)
    jxl = L["JPEGXL_INTERNAL_BASE_SOURCES"] + L["JPEGXL_INTERNAL_CMS_SOURCES"] + \
        L["JPEGXL_INTERNAL_DEC_SOURCES"] + L["JPEGXL_INTERNAL_DEC_BOX_SOURCES"] + \
        L["JPEGXL_INTERNAL_DEC_JPEG_SOURCES"] + L["JPEGXL_INTERNAL_ENC_SOURCES"]
    jxl = sorted(set(jxl))
    for p in jxl:
        copy("lib/" + p)
    for f in os.listdir(os.path.join(SRC, "lib", "include", "jxl")):
        copy("lib/include/jxl/" + f)
    # what CMake would generate
    gen = os.path.join(OUT, "lib", "include", "jxl")
    tpl = open(os.path.join(SRC, "lib", "jxl", "version.h.in"), encoding="utf-8").read()
    for k, v in zip(("MAJOR", "MINOR", "PATCH"), VERSION):
        tpl = tpl.replace("@JPEGXL_%s_VERSION@" % k, str(v))
    open(os.path.join(gen, "version.h"), "w", encoding="utf-8").write(tpl)
    for name in ("JXL", "JXL_CMS", "JXL_THREADS"):
        low = name.lower()
        open(os.path.join(gen, low + "_export.h"), "w", encoding="utf-8").write(
            "// Written by Reelmark's tools/vendor_libjxl.py in place of CMake's export header:\n"
            "// a static library inside one shared object exports nothing itself.\n"
            "#ifndef %s_EXPORT_H\n#define %s_EXPORT_H\n#define %s_EXPORT\n#define %s_NO_EXPORT\n"
            "#define %s_DEPRECATED\n#endif\n" % (name, name, name, name, name))
    copy("LICENSE")
    copy("PATENTS")
    copy("AUTHORS")
    # highway: headers everywhere, its library sources, no tests
    copy_tree("third_party/highway/hwy", lambda p: p.endswith(".h") and "/tests/" not in p)
    hwy = ["abort.cc", "aligned_allocator.cc", "nanobenchmark.cc", "per_target.cc", "print.cc", "targets.cc", "timer.cc"]
    for f in hwy:
        copy("third_party/highway/hwy/" + f)
    copy("third_party/highway/LICENSE", "third_party/highway/LICENSE")
    # brotli: common, encoder and decoder (metadata boxes may be brotli-compressed)
    copy_tree("third_party/brotli/c", lambda p: ("/common/" in p or "/enc/" in p or "/dec/" in p or "/include/" in p)
              and (p.endswith(".c") or p.endswith(".h")))
    copy("third_party/brotli/LICENSE", "third_party/brotli/LICENSE")
    # skcms
    copy("third_party/skcms/skcms.cc")
    copy("third_party/skcms/skcms.h")
    copy("third_party/skcms/skcms_internal.h")
    copy_tree("third_party/skcms/src", lambda p: p.endswith(".h"))
    copy("third_party/skcms/LICENSE", "third_party/skcms/LICENSE")

    brotli = sorted(os.path.relpath(os.path.join(r, f), OUT).replace(os.sep, "/")
                    for r, _, fs in os.walk(os.path.join(OUT, "third_party", "brotli", "c"))
                    for f in fs if f.endswith(".c"))
    srcs = ["lib/" + p for p in jxl if p.endswith(".cc")] + \
        ["third_party/highway/hwy/" + f for f in hwy] + brotli + ["third_party/skcms/skcms.cc"]
    # the committed list only for the real vendoring; a trial run's list goes beside its OUT
    if os.path.normcase(OUT) == os.path.normcase(os.path.abspath(DEFAULT_OUT)):
        mk = os.path.join(APP, "src", "main", "cpp", "sources.mk")
    else:
        mk = OUT.rstrip("/\\") + "-sources.mk"
    os.makedirs(os.path.dirname(mk), exist_ok=True)
    with open(mk, "w", encoding="utf-8") as f:
        f.write("# Written by tools/vendor_libjxl.py: libjxl %d.%d.%d encoder sources (paths below JXL_ROOT)\n" % VERSION)
        f.write("JXL_SOURCES := \\\n" + " \\\n".join("    " + s for s in srcs) + "\n")
    print("libjxl %d.%d.%d: %d sources, written to %s; list in %s" % (VERSION + (len(srcs), OUT, mk)))


main()
