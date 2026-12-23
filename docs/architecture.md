# Design

## Triage and duplicate matching

Triage looks for words and phrases in the normalized summary and description, in this
order. The full lists are in `TriageRules`.

1. Outages, lost or corrupted data, security breaches, or a system that "is down":
   suggest HIGH priority. A mention within three words after "no", "without", "prevent",
   "if", "when" or similar is skipped.
2. Words for failure in any form, such as "crashed", "failing", "exception", "leak" or "not
   working": suggest the `bug` label. A few weaker signs, such as "cannot", count only in
   the summary.
3. `document`, `documentation`, or `docs`: suggest the `documentation` label.

Existing labels are kept, and so is the priority unless the first rule matches. Each
suggestion names its rule and the text that matched. When nothing matches, the result says
so. Suggestions never apply themselves. The [evaluation](triage-evaluation.md) shows how
often the bug rule is right.

### Weighted words (default)

1. Normalize text with Unicode NFKC, `Locale.ROOT` lowercasing and whitespace
   normalization, then split it into words of letters and numbers.
2. Drop common English words and strip simple endings, so "expired" and "expires" match.
3. Weight each word by `1 + ln(count)`, where a word in the summary counts 3 times, and by
   how rare it is in the backlog: `ln((issues + 1) / (issues with the word + 1)) + 1`.
4. Use an inverted index to visit every issue that shares a word, and score each by cosine
   similarity. Unlike LSH, this misses nothing above the minimum score.
5. Keep scores of at least 0.25, sort by score and then key, and show the first `limit`.

An edit changes how rare words are, so it clears the cached vector lengths and the next
search recomputes the ones it needs. Scores can therefore shift slightly when other
issues change. An issue with no words gets no matches.

`triage.duplicates.method` selects `words` or `phrases`.

| Property under `triage.duplicates` | Default | Effect |
| --- | --- | --- |
| `method` | `words` | `words`, or `phrases` for the index below |
| `words.summary-weight` | 3 | 1 to 10; how many times a summary word counts |
| `words.minimum-similarity` | 0.25 | In (0, 1]; lower finds more and suggests more |

See the [evaluation on real issues](duplicate-evaluation.md) for how these were chosen.

### MinHash/LSH phrase index (`phrases`)

The first version of duplicate search. It is implemented locally without additional dependencies:

1. Normalize summary and description with Unicode NFKC, `Locale.ROOT`
   lowercasing, and whitespace normalization. Extract Unicode letter/number
   tokens (including following combining marks); punctuation separates tokens.
2. Form distinct consecutive token shingles **within each field**, then take
   their set union. No shingle crosses the summary/description boundary.
   The default is two-token shingles. Repeated shingles count once; there is
   no field weighting, stemming, stop-word removal, or semantic embedding.
3. Build a deterministic MinHash signature from those shingles. UTF-8 FNV-1a
   hashes are reduced modulo the prime 2,147,483,647; seeded SplitMix64-style
   mixing supplies nonzero multipliers and offsets for affine permutations.
   For each permutation, retain the minimum value across the shingle set.
4. Split the signature into bands. Bucket keys include the band number and
   its complete row tuple. A query retrieves the union of matching buckets,
   excludes itself, and deduplicates issue IDs across bands.
5. Compare each retrieved candidate's **original string shingle set** with
   the query using exact Jaccard: intersection size divided by union size.
   Keep scores at or above the configured threshold. Sort by descending
   score, then lexicographic issue key for deterministic ties.

MinHash is used for retrieval, not the returned score. `similarity` is exact
lexical shingle overlap in [0, 1], **not a calibrated probability that two
issues describe the same bug**. Hash collisions can introduce extra
candidates; exact string-set reranking avoids treating hash equality as
text equality. LSH can also miss pairs above the Jaccard threshold.

An empty description contributes nothing. A nonempty field shorter than the
configured shingle width contributes its entire token sequence as one
shorter shingle. A punctuation-only issue has no shingles: it is excluded
from LSH buckets and returns no matches. Empty signatures never share a
sentinel bucket. Short texts can be brittle: a one-token shingle does not
overlap a two-token shingle containing that token.

The bundled pairs are paraphrases, so this index does not find them. Tests
also cover identical text, unrelated issues, empty descriptions, short
issues, punctuation, and Unicode normalization.

### Configuration and results

Settings in `src/main/resources/application.properties` are fixed for the
life of the process. In fixture mode, restarting reloads fixtures and rebuilds the index.

| Property under `triage.duplicates` | Default | Constraint / effect |
| --- | --- | --- |
| `shingle-size` | 2 | 1–10 tokens; larger shingles require longer exact phrases |
| `signature-size` | 64 | 1–1024 rows; more rows require more hashing and storage |
| `bands` | 32 | Positive and must divide signature size; defaults to 2 rows per band |
| `seed` | 20261007 | Signed 64-bit seed; keep fixed for reproducible retrieval |
| `minimum-similarity` | 0.30 | Finite value in (0, 1]; applied to exact Jaccard after retrieval |

At fixed signature size, more bands/fewer rows generally broaden candidate
retrieval at the cost of more scoring; fewer bands/more rows make retrieval
stricter and can miss more matches. The Jaccard threshold cannot recover
pairs that never shared a bucket. Changing the seed can change retrieval.

Example startup with an alternative configuration:

```sh
java -jar target/jira-triage-agent-0.1.0-SNAPSHOT.jar --triage.duplicates.method=phrases --triage.duplicates.signature-size=256 --triage.duplicates.bands=128 --triage.duplicates.minimum-similarity=0.4
```

`find_duplicates` takes `issueKey` and an optional `limit` (1 to 50, default 10). Both
methods return the same shape; `method` is `WEIGHTED_WORDS` or `MINHASH_LSH_JACCARD`.

- `candidateKeys` and `candidates`: the best matches in order, each with `issueKey`,
  `similarity`, `sharedTerms` and a `reason`.
- `minimumSimilarity`: the threshold used by this process.
- `diagnostics`: `queryTerms`, `retrievedCandidates` before the threshold,
  `largestBucketSize` (the most issues under one word or band), `totalMatches` above the
  threshold, and `candidatesTruncated` when `limit` hid some.

### Edits, large buckets, and runtime limits

The fixture gateway owns index consistency. It seeds the index at startup
and refreshes only the edited issue's bucket memberships when an applied
summary/description change alters its shingles. Old memberships and empty
buckets are removed. Updates and duplicate queries share the gateway lock,
so tool queries cannot observe a partially updated issue/index pair.
Dry runs, rejected edits, and status/priority/label-only updates do not alter
the index. Search and triage use the shared text normalizer.

Neither index caps buckets or candidates. Only the list shown is limited, and
`totalMatches` still reports the full count.

For K signature rows and S distinct shingles in an issue, signature
construction takes O(K × S) hashing work after tokenization. The index
stores shingle sets, band tuples, and bucket memberships. Queries visit
matching buckets instead of scanning every issue. Their work depends on
the sum of visited bucket sizes, exact intersections for distinct retrieved
candidates, and sorting the retained matches.

Boilerplate or many identical issues can put most of the backlog in the
same buckets. A single query can then score almost every issue, return a
large response, and hold the local gateway lock for longer. Querying all
issues in this case can approach quadratic pairwise work. There is **no
guaranteed near-linear runtime**. See the synthetic measurements below for
observed costs and their limits.

### Small brute-force retrieval assessment

`CandidateRetrievalQualityTest` builds a fixed synthetic corpus of 12
issues: three groups of lexical variants and three unrelated issues. It
exhaustively computes exact shingle Jaccard for all 66 unordered pairs and
uses the same 0.30 threshold as a lexical oracle. This evaluates candidate
retrieval, not whether humans consider issues duplicates.

With the documented defaults, the local test found 9 above-threshold
oracle pairs. LSH retrieved all 9 while proposing 9 pairs before reranking;
there were no misses on **this small corpus**. The regression test requires
at least 90% recall against this oracle. It is not a general recall guarantee,
a held-out evaluation, human-labeled precision, or a scalability benchmark.

Regenerate the machine-readable result with:

```sh
mvn -o -Dtest=CandidateRetrievalQualityTest test
```

The report is `target/duplicate-retrieval-quality.json` and records settings,
pair counts, lexical-oracle candidate recall, and missed pairs. It is a
generated build artifact and is not intended to be committed.


## Implementation constraints

MinHash reduces shingle hashes modulo 2,147,483,647. Multipliers and values are
below 2^31, so their product plus offset fits in a signed long. Coefficient
generation uses intentional 64-bit wraparound. Band keys compare full row arrays;
a Java hash-code collision does not merge unequal signatures.

Issue patches treat null as unchanged; empty descriptions and label lists clear
those fields. `changed` describes the proposal and `applied` records an actual
write. A duplicate link points from `issueKey` to `duplicateOfKey`. Fixture
mutations and index refreshes share a lock. The HTTP adapter uses read-before-write
and cannot provide the same atomicity across remote clients.
