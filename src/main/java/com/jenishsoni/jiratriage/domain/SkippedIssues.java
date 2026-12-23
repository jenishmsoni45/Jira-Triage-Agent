package com.jenishsoni.jiratriage.domain;

import java.util.List;

/** Issues that were left out of a result because they could not be read. */
public record SkippedIssues(int total, List<SkippedIssue> examples) {

    public static final SkippedIssues NONE = new SkippedIssues(0, List.of());
    private static final int MOST_EXAMPLES = 20;

    public static SkippedIssues of(List<SkippedIssue> skipped) {
        return new SkippedIssues(skipped.size(), List.copyOf(skipped.subList(0, Math.min(MOST_EXAMPLES, skipped.size()))));
    }

    public record SkippedIssue(String issueKey, String code, String reason) {}
}
