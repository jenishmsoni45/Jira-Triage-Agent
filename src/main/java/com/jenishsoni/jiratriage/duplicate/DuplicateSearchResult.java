package com.jenishsoni.jiratriage.duplicate;

import com.jenishsoni.jiratriage.domain.SkippedIssues;
import java.util.List;

public record DuplicateSearchResult(
        String issueKey, String method, String explanation, List<String> candidateKeys,
        List<Candidate> candidates, double minimumSimilarity, Diagnostics diagnostics,
        SkippedIssues skipped) {

    DuplicateSearchResult(String issueKey, String method, String explanation, List<Candidate> candidates,
                          double minimumSimilarity, Diagnostics diagnostics) {
        this(issueKey, method, explanation, candidates.stream().map(Candidate::issueKey).toList(), List.copyOf(candidates),
                minimumSimilarity, diagnostics, SkippedIssues.NONE);
    }

    public DuplicateSearchResult withSkipped(SkippedIssues issues) {
        return new DuplicateSearchResult(issueKey, method, explanation, candidateKeys, candidates, minimumSimilarity,
                diagnostics, issues);
    }

    /** Keeps the best {@code limit} candidates; diagnostics still count every match. */
    public DuplicateSearchResult limitedTo(int limit) {
        if (candidates.size() <= limit) {
            return this;
        }
        return new DuplicateSearchResult(issueKey, method, explanation, List.copyOf(candidateKeys.subList(0, limit)),
                List.copyOf(candidates.subList(0, limit)), minimumSimilarity,
                new Diagnostics(diagnostics.queryTerms(), diagnostics.retrievedCandidates(),
                        diagnostics.largestBucketSize(), diagnostics.totalMatches(), true), skipped);
    }

    public record Candidate(String issueKey, double similarity, int sharedTerms, String reason) {}

    public record Diagnostics(int queryTerms, int retrievedCandidates, int largestBucketSize, int totalMatches,
                              boolean candidatesTruncated) {}
}
