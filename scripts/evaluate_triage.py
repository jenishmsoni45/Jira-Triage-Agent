#!/usr/bin/env python3
"""Compare the bug rule with the issue types people chose in Apache Jira.

Run scripts/fetch_apache_issues.py and mvn verify first.
"""
import argparse
import base64
import json
import os
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("projects", nargs="+")
    parser.add_argument("--input", type=Path, default=ROOT / "target/apache")
    parser.add_argument("--output", type=Path, default=ROOT / "target/triage-evaluation.json")
    args = parser.parse_args()
    java_home = os.environ.get("JAVA_HOME")
    java, javac = (str(Path(java_home) / "bin" / name) if java_home else name for name in ("java", "javac"))
    classes, destination = ROOT / "target/classes", ROOT / "target/benchmark-classes"
    destination.mkdir(parents=True, exist_ok=True)
    subprocess.run([javac, "--release", "21", "-cp", str(classes), "-d", str(destination),
                    str(ROOT / "benchmarks/TriageEvaluation.java")], check=True)
    report = []
    for project in args.projects:
        rows = [json.loads(line) for line in (args.input / f"{project}.jsonl").read_text(encoding="utf-8").splitlines()]
        encode = lambda text: base64.b64encode(text.encode()).decode()
        source = destination / f"{project}-triage.tsv"
        source.write_text("".join("\t".join([row["key"], encode(row["summary"]), encode(row["description"]), row["type"]]) + "\n"
                                  for row in rows))
        result = subprocess.run([java, "-cp", os.pathsep.join([str(classes), str(destination)]), "TriageEvaluation", str(source)],
                                check=True, capture_output=True, text=True, timeout=300)
        row = {"project": project, **{key: int(value) for key, value in (line.split("\t") for line in result.stdout.splitlines())}}
        report.append(row)
        print(f"{project:10} issues {row['issues']} bugs {row['bugs']}")
        for name, suggested, correct in (("first version", row["firstVersionSuggested"], row["firstVersionCorrect"]),
                                         ("now", row["suggested"], row["correct"])):
            print(f"  {name:14} found {correct} of {row['bugs']} bugs ({correct / row['bugs']:.1%}); "
                  f"{correct} of {suggested} suggestions right ({correct / suggested:.1%})")
        print(f"  urgent suggested for {row['urgentSuggested']}")
    args.output.write_text(json.dumps(report, indent=2) + "\n")


if __name__ == "__main__":
    main()
