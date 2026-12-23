# Bug suggestions on real issues

The first version of the bug rule knew seven exact words. It matched "Login fails" but not
"Login failed" or "App crashes on start". This page measures that version and the current
one against the issue type people chose in Apache's public Jira.

## Result

An issue counts as a bug when its type is Bug. Shares are of all bugs, and of all issues
the rule suggested the bug label for.

| Project | Used for | Bugs | Bugs found, before | Bugs found, now | Suggestions right, before | Suggestions right, now |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| Flume | choosing words | 1,700 | 32.7% | 57.2% | 76.2% | 74.7% |
| Avro | choosing words | 1,832 | 42.4% | 75.5% | 76.3% | 72.0% |
| ZooKeeper | choosing words | 2,526 | 40.6% | 69.6% | 74.3% | 72.8% |
| **Kafka** | **final test** | **8,879** | **42.7%** | **70.7%** | **72.8%** | **69.0%** |

Kafka is the number to quote. Neither version was scored on it until the rules were
committed (`f3a78d3`), and nothing was changed afterwards. Bugs are 45.6% of Kafka's
19,463 issues, so labelling every issue a bug would be right 45.6% of the time.

## What the data changed

- "Leak", "deadlock" and "incorrect" were added: 84% to 88% of the development issues
  that use them are bugs.
- "Flaky" was left out. Only 45% of those issues are bugs; most are about unreliable tests.
- "Doesn't", "cannot", "throws" and "invalid" count only in the summary. "Doesn't" and
  "does not" mark a bug 85% of the time there, and 68% anywhere in the text.
- "Error page", "error message" and similar pairs don't count, because they usually name a
  feature.
- Negation is ignored for bugs. 75% of issues that say something like "no errors" are
  still bugs.

## Urgency is not measured

The urgency rule suggests HIGH priority for outages, lost or corrupted data, and security
breaches. It skips a mention that is negated ("no data loss") or conditional ("when the
server is down"). It is checked only by a table of examples in `TriageRulesTest`.

Apache's priorities can't score it. They are set for many other reasons, and the rule is
narrow on purpose: it fires on 193 of Kafka's 19,463 issues. Most serious issues don't use
its words, so a missing suggestion does not mean an issue is not urgent.

## Limits

- About 3 in 10 bug suggestions are wrong, and about 3 in 10 bugs get none.
- The issue type is one person's choice, so some labels are wrong.
- The words are English and were chosen on server software written in Java, C and similar
  languages. Other products will use other words.

## Reproduce

```sh
mvn verify
python3 scripts/fetch_apache_issues.py FLUME AVRO ZOOKEEPER KAFKA
python3 scripts/evaluate_triage.py FLUME AVRO ZOOKEEPER KAFKA
```

The download and its limits are described in the
[duplicate evaluation](duplicate-evaluation.md#reproduce). Counts are in the
[raw results](triage-evaluation.json).
