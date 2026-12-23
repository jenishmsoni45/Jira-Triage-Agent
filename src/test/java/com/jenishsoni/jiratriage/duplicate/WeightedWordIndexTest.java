package com.jenishsoni.jiratriage.duplicate;

import com.jenishsoni.jiratriage.domain.Issue;
import com.jenishsoni.jiratriage.support.TestDuplicateSettings;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.jenishsoni.jiratriage.duplicate.LshDuplicateIndexTest.issue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeightedWordIndexTest {

    private static final WordSettings SETTINGS = TestDuplicateSettings.words();
    private static final List<Issue> BACKLOG = List.of(
            issue("T-1", "Password reset link expired", ""),
            issue("T-2", "Reset password link has expired", ""),
            issue("T-3", "Checkout page crashes on Safari", ""),
            issue("T-4", "Safari: checkout page crashed", ""),
            issue("T-5", "Export page is slow", ""),
            issue("T-6", "Rotate staging certificates", ""));

    @Test
    void wordFormsShareAStem() {
        assertEquals(List.of("crash", "crash", "crash", "crash"), WordExtractor.words("crash crashes crashed crashing"));
        assertEquals(List.of("expir", "expir", "expir"), WordExtractor.words("Expires, expired; expire"));
        assertEquals(List.of("query", "query", "class", "log"), WordExtractor.words("queries query class log"));
        assertEquals(List.of(), WordExtractor.words("it is on the ... !?"));
    }

    @Test
    void findsReorderedAndInflectedDuplicatesThatPhrasesMiss() {
        var words = index(BACKLOG);
        assertEquals(List.of("T-2"), words.findDuplicates("T-1").candidateKeys());
        assertEquals(1.0, words.findDuplicates("T-1").candidates().getFirst().similarity());
        assertEquals(List.of("T-4"), words.findDuplicates("T-3").candidateKeys());

        var phrases = new LshDuplicateIndex(TestDuplicateSettings.defaults());
        BACKLOG.forEach(phrases::upsert);
        assertEquals(List.of(), phrases.findDuplicates("T-1").candidateKeys());
    }

    @Test
    void rareWordsCountMoreThanCommonOnes() {
        var index = index(List.of(
                issue("T-1", "login error kerberos", ""), issue("T-2", "login kerberos ticket", ""),
                issue("T-3", "login error page", ""), issue("T-4", "login error banner", ""),
                issue("T-5", "login error colour", ""), issue("T-6", "login error font", "")));
        var best = index.findDuplicates("T-1").candidates().getFirst();
        assertEquals("T-2", best.issueKey());
        assertTrue(best.reason().contains("the strongest are: kerbero"), best.reason());
    }

    @Test
    void scoreIsSymmetricAndIndependentOfInsertionOrder() {
        var forward = index(BACKLOG);
        var reversed = index(BACKLOG.reversed());
        for (Issue issue : BACKLOG) {
            assertEquals(forward.findDuplicates(issue.key()), reversed.findDuplicates(issue.key()));
        }
        assertEquals(forward.findDuplicates("T-3").candidates().getFirst().similarity(),
                forward.findDuplicates("T-4").candidates().getFirst().similarity());
    }

    @Test
    void editsAndRemovalsGiveTheSameAnswersAsAFreshIndex() {
        var edited = index(BACKLOG);
        edited.findDuplicates("T-1");
        edited.upsert(issue("T-6", "Password link expired", "Reset again"));
        edited.remove("T-2");
        edited.remove("T-2");
        var fresh = index(List.of(BACKLOG.get(0), BACKLOG.get(2), BACKLOG.get(3), BACKLOG.get(4),
                issue("T-6", "Password link expired", "Reset again")));
        for (String key : List.of("T-1", "T-3", "T-4", "T-5", "T-6")) {
            assertEquals(fresh.findDuplicates(key), edited.findDuplicates(key), key);
        }
        assertThrows(IllegalStateException.class, () -> edited.findDuplicates("T-2"));
    }

    @Test
    void issuesWithoutWordsNeverMatch() {
        var index = index(List.of(issue("T-1", "...", null), issue("T-2", "!!!", ""), issue("T-3", "the", "of")));
        var result = index.findDuplicates("T-1");
        assertTrue(result.candidates().isEmpty());
        assertEquals(0, result.diagnostics().queryTerms());
    }

    @Test
    void limitKeepsTheBestAndReportsHowManyMatched() {
        var index = new WeightedWordIndex(SETTINGS);
        for (int key = 1; key <= 30; key++) {
            index.upsert(issue("T-" + key, "identical issue summary", "identical description"));
        }
        var all = index.findDuplicates("T-1");
        assertEquals(29, all.candidates().size());
        assertFalse(all.diagnostics().candidatesTruncated());
        var limited = all.limitedTo(10);
        assertEquals(all.candidateKeys().subList(0, 10), limited.candidateKeys());
        assertEquals(10, limited.candidates().size());
        assertEquals(29, limited.diagnostics().totalMatches());
        assertTrue(limited.diagnostics().candidatesTruncated());
        assertEquals(all, all.limitedTo(29));
    }

    @Test
    void invalidSettingsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new WordSettings(0, 0.25));
        assertThrows(IllegalArgumentException.class, () -> new WordSettings(3, 0));
        assertThrows(IllegalArgumentException.class, () -> new WordSettings(3, Double.NaN));
    }

    private static WeightedWordIndex index(List<Issue> issues) {
        var index = new WeightedWordIndex(SETTINGS);
        issues.forEach(index::upsert);
        return index;
    }
}
