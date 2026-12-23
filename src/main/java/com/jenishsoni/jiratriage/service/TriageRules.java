package com.jenishsoni.jiratriage.service;

import com.jenishsoni.jiratriage.domain.Issue;
import com.jenishsoni.jiratriage.duplicate.NormalizedText;
import java.util.Optional;
import java.util.regex.Pattern;

/** Keyword rules. Each returns the text that matched, so a suggestion can say why it was made. */
public final class TriageRules {

    private static final String NOT = "(?: not|n['’]t)";

    private static final Pattern URGENT = Pattern.compile("\\b(?:"
            + "outages?|data loss|data corruption|security breach(?:es)?"
            + "|(?:lose|loses|lost|losing|corrupts|corrupted|corrupting) data"
            + "|(?:site|website|service|server|system|production|cluster|app|application|api|database|everything)"
            + " (?:is|are|was|went|goes) down"
            + "|down for (?:all|every)\\w*)\\b");
    /** "No data loss", "prevents data loss" and "when the server is down" don't report an emergency. */
    private static final Pattern NOT_HAPPENING = Pattern.compile(
            "\\b(?:no|not|never|without|avoid\\w*|prevent\\w*|if|when|whenever|while|until|unless)(?: \\w+){0,2} $");
    private static final int LOOK_BACK = 60;

    private static final Pattern BUG = Pattern.compile("\\b(?:"
            + "bugs?|crash(?:es|ed|ing)?|fail(?:s|ed|ing|ures?)?|broken|breaks|expire[sd]|regressions?"
            + "|incorrect(?:ly)?|wrong(?:ly)?|unexpected(?:ly)?|leak(?:s|ed|ing)?|deadlock(?:s|ed)?|hangs?"
            + "|corrupt(?:s|ed|ion)?|npe|\\w*exceptions?|race conditions?|infinite loop|unable to"
            + "|(?:do|does|did|is|are)" + NOT + " work(?:ing)?|not working|stopped working"
            + "|\\w*errors?(?! (?:page|messages?|handling|handler|codes?|reporting|logs?)\\b)"
            + ")\\b");
    /** Common in ordinary descriptions, but a good sign of a bug in a summary. */
    private static final Pattern BUG_IN_SUMMARY = Pattern.compile(
            "\\b(?:(?:do|does|did)" + NOT + "|cannot|can(?: not|['’]t)|throws|invalid)\\b");

    private static final Pattern DOCUMENTATION = Pattern.compile("\\b(?:document|documentation|docs)\\b");

    private TriageRules() {}

    public static Optional<String> urgent(Issue issue) {
        String text = text(issue);
        var match = URGENT.matcher(text);
        while (match.find()) {
            String before = text.substring(Math.max(0, match.start() - LOOK_BACK), match.start());
            if (!NOT_HAPPENING.matcher(before).find()) {
                return Optional.of(match.group());
            }
        }
        return Optional.empty();
    }

    public static Optional<String> bug(Issue issue) {
        return first(BUG, text(issue)).or(() -> first(BUG_IN_SUMMARY, NormalizedText.normalize(issue.summary())));
    }

    public static Optional<String> documentation(Issue issue) {
        return first(DOCUMENTATION, text(issue));
    }

    private static Optional<String> first(Pattern pattern, String text) {
        var match = pattern.matcher(text);
        return match.find() ? Optional.of(match.group()) : Optional.empty();
    }

    /** The separator keeps a phrase from starting in the summary and ending in the description. */
    private static String text(Issue issue) {
        return NormalizedText.normalize(issue.summary() + " | " + issue.description());
    }
}
