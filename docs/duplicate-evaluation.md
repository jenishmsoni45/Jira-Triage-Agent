# Duplicate search on real issues

The first version of `find_duplicates` compared exact two-word phrases. On the six
bundled issues it found neither of the two obvious pairs: "Password reset link
expires" and "expired link" share a meaning but almost no phrases. This page measures
that method against the replacement, weighted words, on duplicates that people
recorded in Apache's public Jira.

## Result

The right issue counts as found when it is among the 10 results the tool shows.

| Project | Used for | Recorded duplicates | Phrases found | Words found | Words, 95% interval |
| --- | --- | ---: | ---: | ---: | --- |
| Flume | choosing settings | 150 | 17 (11.3%) | 82 (54.7%) | 46.7% to 62.4% |
| Avro | choosing settings | 107 | 8 (7.5%) | 54 (50.5%) | 41.1% to 59.8% |
| ZooKeeper | choosing settings | 183 | 27 (14.8%) | 99 (54.1%) | 46.9% to 61.2% |
| **Kafka** | **final test** | **741** | **63 (8.5%)** | **318 (42.9%)** | **39.4% to 46.5%** |

Kafka is the number to quote. Neither method was scored on it until the code and
settings were committed (`51219f2`), and nothing was tuned afterwards. On Kafka the
right issue was the first result for 189 duplicates (25.5%), against 57 for phrases.

## What it costs

More suggestions, most of which are probably not duplicates. For 500 random Kafka
issues with no recorded duplicate, words suggested 5.55 issues on average and nothing
for 57 of them; phrases suggested 0.42 and nothing for 444. Some of those suggestions
may be duplicates nobody recorded, so this is not a precision figure.

Part of the gain comes from showing more results. In a trial on the three development
projects, ranking by phrases with no minimum score put the right issue in the top 10
for 35% to 41% of duplicates, against about 66% for words. So words rank better, and
the old minimum score also hid many matches.

| Kafka, 2 GiB heap | Phrases | Words |
| --- | ---: | ---: |
| Build the index | 1,354 ms | 1,314 ms |
| Index heap, approximate | 290 MiB | 181 MiB |
| First query after a change | 4 ms | 81 ms |
| Query p50 | under 0.1 ms | 3.8 ms |
| Query p95 | 0.7 ms | 10.4 ms |

One run on an Apple M4 with OpenJDK 21.0.8, index only, without MCP or HTTP.

## How the settings were chosen

A trial on Flume, Avro and ZooKeeper compared phrases, plain words, stemmed words,
extra weight for the summary, shortened descriptions, summaries alone, and BM25. Weighted
words with stemming beat BM25 on all three. Shortening descriptions helped one project
and not the others, so it was left out. The minimum score of 0.25 gave 3 to 4.5
suggestions for an issue with no recorded duplicate; 0.20 found a few more duplicates
but gave about 6.

## Limits

- More than half of Kafka's recorded duplicates are still missed. Many describe one
  problem in different words, which word matching can't see.
- The links come from people, so some duplicates are unrecorded and some links are loose.
- The search looks at the whole project, including issues created after the duplicate.
- Issues are used as they read today, including edits made after they were closed.
- All four are Apache projects in English. Other backlogs may behave differently.

## Reproduce

```sh
mvn verify
python3 scripts/fetch_apache_issues.py FLUME AVRO ZOOKEEPER KAFKA
python3 scripts/evaluate_duplicates.py FLUME AVRO ZOOKEEPER KAFKA
```

The first script downloads about 32,000 public issues created before 2026-07-01 from
`issues.apache.org`, without an account. The text stays under `target/` and is not part
of this repository. Issues can be edited later, so counts may move slightly; the
[raw results](duplicate-evaluation.json) record a hash of each input.
