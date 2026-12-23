package com.jenishsoni.jiratriage.domain;

import java.util.List;

public record Backlog(List<Issue> issues, SkippedIssues skipped) {

    public Backlog {
        issues = List.copyOf(issues);
    }
}
