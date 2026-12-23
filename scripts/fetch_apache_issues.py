#!/usr/bin/env python3
"""Download public Apache Jira issues for the duplicate and triage evaluations.

Reads issues.apache.org anonymously, one page at a time. The text belongs to its
authors, so it is written under target/ and never committed.
"""
import argparse
import json
from pathlib import Path
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
SEARCH = "https://issues.apache.org/jira/rest/api/2/search?"
PAGE_SIZE = 500


def page(jql, start):
    url = SEARCH + urllib.parse.urlencode({
        "jql": jql, "startAt": start, "maxResults": PAGE_SIZE, "fields": "summary,description,issuelinks,issuetype"})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(url, timeout=90) as response:
                return json.load(response)
        except (urllib.error.URLError, TimeoutError):
            if attempt == 3:
                raise
            time.sleep(5 * (attempt + 1))


def duplicates(issue):
    """Keys this issue is marked as duplicating, within the same project."""
    project = issue["key"].split("-")[0] + "-"
    keys = {link["outwardIssue"]["key"] for link in issue["fields"].get("issuelinks") or []
            if link["type"]["name"] == "Duplicate" and "outwardIssue" in link}
    return sorted(key for key in keys if key.startswith(project))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("projects", nargs="+")
    parser.add_argument("--created-before", default="2026-07-01")
    parser.add_argument("--output", type=Path, default=ROOT / "target/apache")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    for project in args.projects:
        jql = f'project = {project} AND created < "{args.created_before}" ORDER BY created ASC, key ASC'
        rows = {}
        start, total = 0, 1
        while start < total:
            result = page(jql, start)
            total = result["total"]
            if not result["issues"]:
                break
            for issue in result["issues"]:
                fields = issue["fields"]
                rows[issue["key"]] = {"key": issue["key"], "summary": fields["summary"],
                                      "description": fields.get("description") or "",
                                      "type": fields["issuetype"]["name"],
                                      "duplicates": duplicates(issue)}
            start += len(result["issues"])
            print(f"{project}: {start}/{total}", flush=True)
            time.sleep(0.5)
        if len(rows) != total:
            raise SystemExit(f"{project}: expected {total} issues, received {len(rows)}")
        path = args.output / f"{project}.jsonl"
        path.write_text("".join(json.dumps(row) + "\n" for row in rows.values()), encoding="utf-8")


if __name__ == "__main__":
    main()
