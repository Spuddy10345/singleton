#!/usr/bin/env python3
"""
Turns the JUnit XML written by Surefire and Failsafe into a readable test report.

    python3 tools/generate_test_report.py

Reads  : target/surefire-reports/*.xml   (unit tests)
         target/failsafe-reports/*.xml   (integration tests)
Writes : docs/test-results.md

The report lists every test with its expected outcome (taken from the
@DisplayName text, which Surefire is configured to write into the XML), its
pass/fail result and its execution time - the evidence the assessment brief asks
for. Run `mvn verify` first so the XML is current.
"""

from __future__ import annotations

import datetime as _dt
import glob
import os
import sys
import xml.etree.ElementTree as ET

REPORT_PATH = os.path.join("docs", "test-results.md")


class Case:
    def __init__(self, name: str, status: str, time: float, detail: str = ""):
        self.name = name
        self.status = status
        self.time = time
        self.detail = detail

    @property
    def icon(self) -> str:
        return {"pass": "PASS", "fail": "**FAIL**", "error": "**ERROR**", "skip": "skipped"}[self.status]


class Suite:
    def __init__(self, name: str, kind: str):
        self.name = name
        self.kind = kind
        self.cases: list[Case] = []

    @property
    def total(self) -> int:
        return len(self.cases)

    @property
    def failures(self) -> int:
        return sum(1 for case in self.cases if case.status in ("fail", "error"))

    @property
    def skipped(self) -> int:
        return sum(1 for case in self.cases if case.status == "skip")

    @property
    def time(self) -> float:
        return sum(case.time for case in self.cases)


def parse_directory(directory: str, kind: str) -> list[Suite]:
    """Reads every TEST-*.xml in a Surefire/Failsafe report directory."""
    suites: list[Suite] = []
    for path in sorted(glob.glob(os.path.join(directory, "TEST-*.xml"))):
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError as exc:
            print(f"  ! could not parse {path}: {exc}", file=sys.stderr)
            continue

        suite_name = root.get("name") or os.path.basename(path)
        suite = Suite(suite_name, kind)

        for element in root.iter("testcase"):
            name = element.get("name", "?")
            time = float(element.get("time") or 0.0)

            if element.find("failure") is not None:
                node = element.find("failure")
                suite.cases.append(Case(name, "fail", time, (node.get("message") or "").strip()))
            elif element.find("error") is not None:
                node = element.find("error")
                suite.cases.append(Case(name, "error", time, (node.get("message") or "").strip()))
            elif element.find("skipped") is not None:
                suite.cases.append(Case(name, "skip", time))
            else:
                suite.cases.append(Case(name, "pass", time))

        if suite.cases:
            suites.append(suite)
    return suites


def escape(text: str) -> str:
    """Keeps a value safe inside a markdown table cell."""
    return text.replace("|", "\\|").replace("\n", " ").strip()


def write_report(unit: list[Suite], integration: list[Suite]) -> None:
    every = unit + integration
    total = sum(s.total for s in every)
    failed = sum(s.failures for s in every)
    skipped = sum(s.skipped for s in every)
    passed = total - failed - skipped
    duration = sum(s.time for s in every)

    generated = _dt.datetime.now().strftime("%d %B %Y at %H:%M")

    lines: list[str] = []
    add = lines.append

    add("# Test Results")
    add("")
    add(f"_Generated from the JUnit XML reports on {generated} by "
        "`tools/generate_test_report.py`, after `mvn verify`._")
    add("")

    # ---- headline ----
    add("## Summary")
    add("")
    add("| Metric | Result |")
    add("| :--- | ---: |")
    add(f"| Total tests | **{total}** |")
    add(f"| Passed | **{passed}** |")
    add(f"| Failed | **{failed}** |")
    add(f"| Skipped | {skipped} |")
    add(f"| Unit tests (no database) | {sum(s.total for s in unit)} |")
    add(f"| Integration tests (real MySQL) | {sum(s.total for s in integration)} |")
    add(f"| Total execution time | {duration:.2f} s |")
    add(f"| Outcome | {'**ALL TESTS PASSED**' if failed == 0 else '**FAILURES PRESENT**'} |")
    add("")

    # ---- per suite ----
    add("## Test Suites")
    add("")
    add("| Suite | Type | Tests | Passed | Failed | Time (s) |")
    add("| :--- | :--- | ---: | ---: | ---: | ---: |")
    for suite in every:
        add(f"| {escape(suite.name)} | {suite.kind} | {suite.total} | "
            f"{suite.total - suite.failures - suite.skipped} | {suite.failures} | {suite.time:.3f} |")
    add("")

    # ---- detail ----
    for heading, group in (("Unit Tests", unit), ("Integration Tests", integration)):
        if not group:
            continue
        add(f"## {heading} - Detailed Results")
        add("")
        for suite in group:
            add(f"### {escape(suite.name)}")
            add("")
            add("| # | Test case (expected behaviour) | Result | Time (s) |")
            add("| ---: | :--- | :--- | ---: |")
            for index, case in enumerate(suite.cases, start=1):
                cell = escape(case.name)
                if case.detail:
                    cell += f"<br/>_{escape(case.detail)[:180]}_"
                add(f"| {index} | {cell} | {case.icon} | {case.time:.3f} |")
            add("")

    os.makedirs(os.path.dirname(REPORT_PATH), exist_ok=True)
    with open(REPORT_PATH, "w", encoding="utf-8") as handle:
        handle.write("\n".join(lines) + "\n")

    print(f"Wrote {REPORT_PATH}")
    print(f"  {total} tests, {passed} passed, {failed} failed, {skipped} skipped "
          f"({duration:.2f}s)")


def main() -> int:
    unit = parse_directory(os.path.join("target", "surefire-reports"), "unit")
    integration = parse_directory(os.path.join("target", "failsafe-reports"), "integration")

    if not unit and not integration:
        print("No JUnit XML reports found. Run `mvn verify` first.", file=sys.stderr)
        return 1

    write_report(unit, integration)
    return 0


if __name__ == "__main__":
    sys.exit(main())
