package com.jenishsoni.jiratriage.duplicate;

import com.jenishsoni.jiratriage.domain.Issue;

public interface DuplicateIndex {

    void upsert(Issue issue);

    void remove(String issueKey);

    /** Every match at or above the index's minimum similarity, best first. */
    DuplicateSearchResult findDuplicates(String issueKey);

    @FunctionalInterface
    interface Factory {
        DuplicateIndex create();
    }
}
