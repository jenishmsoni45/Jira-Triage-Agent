package com.jenishsoni.jiratriage.duplicate;

import java.util.List;

public record DuplicateSearchResult(
        String issueKey, String method, String explanation, List<String> candidateKeys,
        List<Candidate> candidates, double minimumSimilarity, Diagnostics diagnostics) {

    /** Keeps the best {@code limit} candidates; diagnostics still count every match. */
    public DuplicateSearchResult limitedTo(int limit) {
        if (candidates.size() <= limit) {
            return this;
        }
        return new DuplicateSearchResult(issueKey, method, explanation, List.copyOf(candidateKeys.subList(0, limit)),
                List.copyOf(candidates.subList(0, limit)), minimumSimilarity,
                new Diagnostics(diagnostics.queryTerms(), diagnostics.retrievedCandidates(),
                        diagnostics.largestBucketSize(), diagnostics.totalMatches(), true));
    }

    public record Candidate(String issueKey, double similarity, int sharedTerms, String reason) {}

    public record Diagnostics(int queryTerms, int retrievedCandidates, int largestBucketSize, int totalMatches,
                              boolean candidatesTruncated) {}
}
