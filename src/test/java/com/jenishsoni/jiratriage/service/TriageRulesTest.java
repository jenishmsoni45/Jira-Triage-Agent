package com.jenishsoni.jiratriage.service;

import com.jenishsoni.jiratriage.domain.Issue;
import com.jenishsoni.jiratriage.domain.IssuePriority;
import com.jenishsoni.jiratriage.domain.IssueStatus;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TriageRulesTest {

    @ParameterizedTest
    @CsvSource({
            "Login fails, fails", "Login failed, failed", "Login failing on Safari, failing",
            "App crashes on start, crashes", "App crashed, crashed", "Password link expired, expired",
            "Exception thrown at checkout, exception", "NullPointerException on save, nullpointerexception",
            "Memory leak in the worker, leak", "Search returns wrong results, wrong",
            "Export is not working, is not working", "Upload doesn't work, doesn't work", "Upload doesn’t work, doesn’t work",
            "Filter does not reset, does not", "Cannot sign in with SSO, cannot", "Parser throws on empty input, throws",
            "Unable to open the board, unable to", "Error on the error page, error"})
    void suggestsBugFor(String summary, String matched) {
        assertEquals(matched, TriageRules.bug(issue(summary, "")).orElse("no match"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Error page needs a new colour", "Improve error messages", "Add a keyboard shortcut",
            "Failover to a second region", "Debug logging for the importer", "Change the board background"})
    void doesNotSuggestBugFor(String summary) {
        assertTrue(TriageRules.bug(issue(summary, "")).isEmpty(), () -> TriageRules.bug(issue(summary, "")).orElseThrow());
    }

    @Test
    void weakBugWordsCountOnlyInTheSummary() {
        assertTrue(TriageRules.bug(issue("Add an export button", "Users cannot export yet. It does not exist.")).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
            "Site is down for all users, site is down", "The API went down, api went down", "Outages in EU region, outages",
            "Down for everyone since 9am, down for everyone", "Import loses data, loses data",
            "Data loss after failover, data loss", "Possible security breach, security breach"})
    void suggestsHighPriorityFor(String summary, String matched) {
        assertEquals(matched, TriageRules.urgent(issue(summary, "")).orElse("no match"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"No data loss observed, cosmetic only", "Restart without any data loss", "Prevent data loss on shutdown",
            "Show a banner when the server is down", "Retry if the api is down", "Scroll down for details", "Login fails"})
    void doesNotSuggestHighPriorityFor(String summary) {
        assertTrue(TriageRules.urgent(issue(summary, "")).isEmpty(), () -> TriageRules.urgent(issue(summary, "")).orElseThrow());
    }

    @Test
    void aNegatedMentionDoesNotHideARealOne() {
        assertEquals("outage", TriageRules.urgent(issue("No data loss so far", "The outage is ongoing.")).orElse("no match"));
    }

    @Test
    void phrasesDoNotSpanSummaryAndDescription() {
        assertTrue(TriageRules.urgent(issue("Export customer data", "Loss of formatting in the file")).isEmpty());
    }

    private static Issue issue(String summary, String description) {
        return new Issue("T-1", summary, description, IssueStatus.OPEN, IssuePriority.LOW, List.of());
    }
}
