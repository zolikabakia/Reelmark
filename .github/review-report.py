#!/usr/bin/env python3
"""Turn Android lint's XML report into a Markdown fix list for Reelmark's own code.

    python review-report.py lint-results-debug.xml [full.md] > report.md

Findings in third_party/ are skipped (the engine's old ones are already filtered by
lint-baseline.xml). The printed report is cut to fit a GitHub issue; `full.md`, when given, gets
the whole list.
"""
import collections
import os
import sys
import xml.etree.ElementTree as ET

LIMIT = 60000  # GitHub issue bodies hold 65536 characters
ORDER = {"Fatal": 0, "Error": 1, "Warning": 2, "Information": 3}


def main():
    path = sys.argv[1]
    full_path = sys.argv[2] if len(sys.argv) > 2 else None
    if not os.path.exists(path):
        why = open("lint.failed").read().strip() if os.path.exists("lint.failed") else "no lint report"
        out = f"# Automated review\n\n**lint did not run** ({why}). See the run's `lint.log`.\n"
        print(out)
        if full_path:
            open(full_path, "w").write(out)
        return
    items = []
    for issue in ET.parse(path).getroot().iter("issue"):
        loc = issue.find("location")
        f = (loc.get("file", "") if loc is not None else "").replace("\\", "/")
        if "/third_party/" in f or "/build/" in f or issue.get("id") == "LintBaseline":
            continue
        cwd = os.getcwd().replace("\\", "/") + "/"
        f = f[len(cwd):] if f.startswith(cwd) else f
        line = loc.get("line", "") if loc is not None else ""
        items.append((issue.get("severity", "Warning"), issue.get("id", ""), f, line, issue.get("message", "")))
    items.sort(key=lambda i: (ORDER.get(i[0], 9), i[1], i[2], int(i[3] or 0)))
    errors = sum(1 for i in items if i[0] in ("Fatal", "Error"))
    head = [f"# Automated review\n",
            f"**Errors: {errors}**, warnings: {len(items) - errors} (Android lint; Open Camera's own findings "
            f"are in lint-baseline.xml and not listed).\n"]
    if not items:
        head.append("Nothing to fix.\n")
    by_id = collections.OrderedDict()
    for i in items:
        by_id.setdefault((i[0], i[1]), []).append(i)
    body = []
    for (sev, iid), group in by_id.items():
        body.append(f"\n## {sev}: {iid} ({len(group)})\n")
        for _, _, f, line, msg in group:
            where = f"`{f}:{line}`" if line else f"`{f}`"
            body.append(f"- [ ] {where}: {msg}")
    full = "\n".join(head + body) + "\n"
    if full_path:
        open(full_path, "w", encoding="utf-8").write(full)
    if len(full) > LIMIT:
        cut = full[:LIMIT].rsplit("\n", 1)[0]
        full = cut + "\n\n(cut to fit; the whole list is in the run's `review-report` artifact)\n"
    print(full)


if __name__ == "__main__":
    main()
