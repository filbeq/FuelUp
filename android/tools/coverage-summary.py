#!/usr/bin/env python3
"""Print the coverage reports as Markdown tables: per module, then per package.

Run `./gradlew -Pcoverage coverage` in android/ first. Used locally and by
.github/workflows/coverage.yml (job summary). Standard library only.
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ANDROID = Path(__file__).resolve().parent.parent
REPORTS = [
    (":core", ANDROID / "core/build/reports/kover/report.xml"),
    (":app (debug)", ANDROID / "app/build/reports/kover/reportDebug.xml"),
    ("merged", ANDROID / "build/reports/kover/reportUnit.xml"),
]
ROOT_PACKAGE = "io/github/filbeq/fuelup"


def cell(element, kind):
    counter = element.find(f"counter[@type='{kind}']")
    if counter is None:
        return "–"
    covered = int(counter.get("covered"))
    total = covered + int(counter.get("missed"))
    if total == 0:
        return "–"
    return f"{100 * covered / total:.1f}% ({covered}/{total})"


def row(name, element):
    return f"| {name} | {cell(element, 'LINE')} | {cell(element, 'BRANCH')} |"


def main():
    roots = {}
    for name, path in REPORTS:
        if not path.exists():
            sys.exit(f"{path} not found: run ./gradlew -Pcoverage coverage first")
        roots[name] = ET.parse(path).getroot()

    lines = [
        "## Unit test coverage",
        "",
        "| Module | Lines | Branches |",
        "|---|---:|---:|",
    ]
    lines += [row(name, root) for name, root in roots.items()]
    lines += [
        "",
        "Per package, each module with its own tests only:",
        "",
        "| Package | Lines | Branches |",
        "|---|---:|---:|",
    ]
    for name in (":core", ":app (debug)"):
        for package in sorted(roots[name].findall("package"), key=lambda p: p.get("name")):
            short = package.get("name").removeprefix(ROOT_PACKAGE).strip("/")
            label = short.replace("/", ".") or "(root)"
            lines.append(row(f"`{label}`", package))
    print("\n".join(lines))


if __name__ == "__main__":
    main()
