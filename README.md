# Jira Triage Agent

An MCP server for searching, triaging, and deduplicating issues. Built with
Java 21, Spring Boot, and the official MCP Java SDK.

The server runs locally over stdio with six bundled synthetic issues. Triage
uses deterministic rules; duplicate search compares the words issues share, with rare
words counting more. No Jira account or language model is needed.

On 741 duplicates that people recorded in Apache Kafka's public Jira, the search shows
the right issue in its top 10 for 318 (43%). The first version, which compared exact
phrases, managed 63 (8.5%). [How it was measured, and what it costs](docs/duplicate-evaluation.md).

The bug rule finds 71% of Kafka's 8,879 bugs, up from 43%, and 69% of its suggestions are
right, down from 73%. [How it was measured](docs/triage-evaluation.md).

## Design

```text
MCP client → JiraTools → TriageService → JiraGateway
                                       ├─ FixtureJiraGateway → DuplicateIndex
                                       └─ JiraCloudGateway   → loopback HTTP mock
```

Packages under `com.jenishsoni.jiratriage` separate domain records, storage,
services, duplicate detection, MCP transport, and REST integration. The service
and domain layers have no MCP dependency. Algorithm and configuration details are
in the [design notes](docs/architecture.md).

## Key decisions

| Decision | Why | What it costs |
| --- | --- | --- |
| Compare weighted words, not exact phrases | Finds 5 times as many of Kafka's recorded duplicates | About 5 more suggestions per issue to look through |
| An inverted index finds candidates | It checks every issue that shares a word, so nothing above the minimum score is missed | The first search after an edit is slower: 81 ms on 19,463 Kafka issues |
| Show 10 results and report the total | A short list is usable, and the total shows when more matched | A match below the top 10 needs a higher `limit` |
| Keep the phrase index as a setting | The two methods can be compared on the same data | A second index to maintain |
| Triage uses fixed rules, not a language model | Every suggestion names the rule and the text that matched | Rules see words, not meaning: about 3 in 10 bug suggestions on Kafka are wrong |
| Changes are previews unless `dryRun` is `false` | A tool call that leaves it out changes nothing | Applying a change takes an explicit flag |
| Skip an issue that can't be read, and report it | One odd issue in a real backlog shouldn't break every search | Results can be incomplete, so callers must check `skipped` |
| Refuse plain-text edits of formatted descriptions | Writing plain text back would remove lists, tables and links | Those descriptions must be edited in Jira |
| The fixture store and its index share one lock | A query never sees an edited issue with an old index entry | A slow query holds up other calls |

## Run

Requires JDK 21 and Maven 3.9.11. Python 3 is needed only for the demo and benchmarks.

```sh
mvn verify
python3 scripts/demo.py
```

The first Maven build needs dependencies from Maven Central. With a populated
cache, use `mvn -o verify` to build and test offline. The application itself makes
no external requests. The HTTP adapter tests bind an ephemeral loopback port.

The demo launches the packaged server, discovers the tools, searches and triages
issues, edits a near-duplicate, and previews/applies/replays a duplicate link.
Its changes disappear when the child process exits.

To launch the server directly:

```sh
java -jar target/jira-triage-agent-0.1.0-SNAPSHOT.jar
```

The process waits for an MCP client on stdin. Stdout carries JSON-RPC; diagnostics
go to stderr. Keep those streams separate. Closing stdin shuts down the server.
The server does not expose an HTTP endpoint.

## Tools

| Tool | Purpose | Example arguments |
| --- | --- | --- |
| `search_issues` | Substring search with status/label filters | `{"query":"password","limit":20}` |
| `get_issue` | Issue details and duplicate links | `{"issueKey":"DEMO-1"}` |
| `triage_issue` | Explain priority and label suggestions | `{"issueKey":"DEMO-1"}` |
| `find_duplicates` | Similar issues, best first, with scores | `{"issueKey":"DEMO-1","limit":10}` |
| `update_issue` | Preview or apply field replacements | `{"issueKey":"DEMO-1","fields":{"priority":"LOW"},"dryRun":true}` |
| `link_duplicate` | Link a duplicate to its original | `{"issueKey":"DEMO-2","duplicateOfKey":"DEMO-1","dryRun":true}` |

Both mutation tools default to `dryRun: true`. Fixture writes are in memory and
reset on restart. Repeating the same link is a no-op; self-links, conflicting
targets, and cycles are rejected. Triage suggestions never apply themselves.

See the [tool contract](docs/tools.md) for validation, result fields, and JSON-RPC
examples. For hosts that accept an `mcpServers` configuration:

```json
{
  "mcpServers": {
    "jira-triage-agent": {
      "command": "/path/to/jdk-21/bin/java",
      "args": ["-jar", "/path/to/jira-triage-agent/target/jira-triage-agent-0.1.0-SNAPSHOT.jar"]
    }
  }
}
```

## Benchmarks

[Duplicate search on real issues](docs/duplicate-evaluation.md) compares both methods on
four Apache projects and gives their speed and memory.

The earlier phrase index, still available with `--triage.duplicates.method=phrases`, was
tuned on 50K synthetic issues. The selected setting used 38.9% less index heap than the
original (464.2 against 760.2 MiB) and recovered 3,977 of 4,000 pairs that share enough
phrases. That experiment measured agreement with phrase overlap, not with real
duplicates, which is why the evaluation above replaced it as the main measure.

```sh
python3 scripts/benchmark.py
python3 scripts/tune_lsh.py
```

See [benchmark methodology](docs/benchmarks.md), [configuration selection](docs/tuning.md),
and [paired results](docs/tuning-results.md). Raw measurements and source hashes
are included with the reports.

## Tests

```sh
mvn test
mvn verify
```

`test` runs 90 unit and integration tests. `verify` also packages the executable
JAR and runs six stdio protocol tests: **96 tests total**. Coverage includes input
errors, previews, idempotency, index updates, pagination, retries, timeouts, and
startup without HTTP requests. Reports are written to `target/surefire-reports`
and `target/failsafe-reports`.

CI runs `mvn verify` on every pull request.

Pinned dependencies: Spring Boot 3.5.16, MCP SDK 2.0.1, Jackson 2.21.10,
JUnit 5.12.2, and Surefire/Failsafe 3.5.6. The Jackson version matches the MCP SDK's
Jackson 2 module requirements.

## Limits

- Duplicate search compares words, not meaning. It misses more than half of Kafka's
  recorded duplicates, and most suggestions still need a person to check them.
- Word endings, common words and triage words are English only.
- The urgency rule is checked only against written examples, not real priorities.
- The REST adapter is experimental and accepts loopback HTTP origins only. Its
  [mock contract](docs/jira-mock-contract.md) has not been validated against Jira
  Cloud. Status transitions and general rich-text editing are unsupported.
- Fixture state is not persistent.
- It has not been deployed or tried with a real assistant.
