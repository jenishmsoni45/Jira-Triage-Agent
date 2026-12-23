#!/usr/bin/env python3
"""Compare both duplicate methods with the duplicate links people recorded in Apache Jira.

Run scripts/fetch_apache_issues.py and mvn verify first.
"""
import argparse
import base64
import hashlib
import json
import math
import os
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def interval(found, total):
    """95% Wilson interval for a proportion."""
    z, share = 1.96, found / total
    middle = share + z * z / (2 * total)
    spread = z * math.sqrt(share * (1 - share) / total + z * z / (4 * total * total))
    return [round((middle + sign * spread) / (1 + z * z / total), 3) for sign in (-1, 1)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("projects", nargs="+")
    parser.add_argument("--input", type=Path, default=ROOT / "target/apache")
    parser.add_argument("--output", type=Path, default=ROOT / "target/duplicate-evaluation.json")
    args = parser.parse_args()
    java_home = os.environ.get("JAVA_HOME")
    java, javac = (str(Path(java_home) / "bin" / name) if java_home else name for name in ("java", "javac"))
    classes, destination = ROOT / "target/classes", ROOT / "target/benchmark-classes"
    destination.mkdir(parents=True, exist_ok=True)
    subprocess.run([javac, "--release", "21", "-cp", str(classes), "-d", str(destination),
                    str(ROOT / "benchmarks/DuplicateEvaluation.java")], check=True)
    report = []
    for project in args.projects:
        rows = [json.loads(line) for line in (args.input / f"{project}.jsonl").read_text(encoding="utf-8").splitlines()]
        encode = lambda text: base64.b64encode(text.encode()).decode()
        table = "".join("\t".join([row["key"], encode(row["summary"]), encode(row["description"]),
                                   ",".join(row["duplicates"])]) + "\n" for row in rows)
        source = destination / f"{project}.tsv"
        source.write_text(table)
        for method in ("phrases", "words"):
            result = subprocess.run([java, "-Xmx2g", "-cp", os.pathsep.join([str(classes), str(destination)]),
                                     "DuplicateEvaluation", method, str(source)],
                                    check=True, capture_output=True, text=True, timeout=600)
            values = {key: float(value) if "." in value else int(value)
                      for key, value in (line.split("\t") for line in result.stdout.splitlines())}
            pairs, found = values["recordedPairs"], values["foundInTop10"]
            row = {"project": project, "method": method, "inputSha256": hashlib.sha256(table.encode()).hexdigest(), **values,
                   "foundInTop10Share": round(found / pairs, 3), "foundInTop10Interval95": interval(found, pairs),
                   "meanUnlinkedSuggestions": round(values["unlinkedSuggestions"] / values["unlinkedIssues"], 2)}
            report.append(row)
            print(f"{project:10} {method:8} pairs {pairs:4} first {values['foundFirst']:4} top5 {values['foundInTop5']:4} "
                  f"top10 {found:4} ({row['foundInTop10Share']:.1%}, {row['foundInTop10Interval95']}) "
                  f"suggestions/unlinked {row['meanUnlinkedSuggestions']:.2f} silent {values['unlinkedWithNoSuggestion']}/{values['unlinkedIssues']} "
                  f"p50 {values['queryP50Millis']:.1f} ms p95 {values['queryP95Millis']:.1f} ms first query {values['firstQueryMillis']:.0f} ms "
                  f"build {values['buildMillis']:.0f} ms heap {values['indexHeapMiB']:.0f} MiB", flush=True)
    args.output.write_text(json.dumps(report, indent=2) + "\n")


if __name__ == "__main__":
    main()
