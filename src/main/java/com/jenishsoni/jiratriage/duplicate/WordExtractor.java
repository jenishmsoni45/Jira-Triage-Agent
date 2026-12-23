package com.jenishsoni.jiratriage.duplicate;

import java.util.List;
import java.util.Set;

/** Splits text into lowercase words, drops common ones and strips simple English endings. */
final class WordExtractor {

    private static final Set<String> COMMON = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "been", "but", "by", "can", "for", "from", "has", "have", "if",
            "in", "into", "is", "it", "its", "not", "of", "on", "or", "that", "the", "then", "there", "this", "to",
            "was", "we", "were", "when", "which", "will", "with");
    private static final List<String> ENDINGS = List.of("ing", "ed", "es", "s");
    private static final int SHORTEST_STEM = 4;

    private WordExtractor() {}

    static List<String> words(String text) {
        return NormalizedText.tokens(text).stream().filter(word -> !COMMON.contains(word)).map(WordExtractor::stem).toList();
    }

    static String stem(String word) {
        if (word.length() > SHORTEST_STEM && word.endsWith("ies")) {
            return word.substring(0, word.length() - 3) + "y";
        }
        String stem = word;
        for (String ending : ENDINGS) {
            if (word.endsWith(ending) && word.length() - ending.length() >= SHORTEST_STEM && !word.endsWith("ss")) {
                stem = word.substring(0, word.length() - ending.length());
                break;
            }
        }
        return stem.length() > SHORTEST_STEM && stem.endsWith("e") ? stem.substring(0, stem.length() - 1) : stem;
    }
}
