package com.jenishsoni.jiratriage.duplicate;

import com.jenishsoni.jiratriage.domain.Issue;
import com.jenishsoni.jiratriage.duplicate.DuplicateSearchResult.Candidate;
import com.jenishsoni.jiratriage.duplicate.DuplicateSearchResult.Diagnostics;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Compares issues by the words they share, with rare words counting more (TF-IDF cosine similarity).
 * An inverted index finds every issue that shares a word, so no match above the threshold is missed.
 */
public final class WeightedWordIndex implements DuplicateIndex {

    private static final double ROUNDING = 10_000;
    private static final int WORDS_IN_REASON = 5;

    private final WordSettings settings;
    private final Map<String, Map<String, Double>> entries = new HashMap<>();
    private final Map<String, Map<String, Double>> postings = new HashMap<>();
    /** Lengths depend on how common each word is, so any change to the index clears them. */
    private final Map<String, Double> lengths = new HashMap<>();

    public WeightedWordIndex(WordSettings settings) {
        this.settings = settings;
    }

    @Override
    public synchronized void upsert(Issue issue) {
        Map<String, Double> words = frequencies(issue);
        if (words.equals(entries.get(issue.key()))) {
            return;
        }
        remove(issue.key());
        entries.put(issue.key(), words);
        words.forEach((word, frequency) ->
                postings.computeIfAbsent(word, ignored -> new HashMap<>()).put(issue.key(), frequency));
        lengths.clear();
    }

    @Override
    public synchronized void remove(String issueKey) {
        Map<String, Double> previous = entries.remove(issueKey);
        if (previous == null) {
            return;
        }
        for (String word : previous.keySet()) {
            Map<String, Double> issues = postings.get(word);
            issues.remove(issueKey);
            if (issues.isEmpty()) {
                postings.remove(word);
            }
        }
        lengths.clear();
    }

    @Override
    public synchronized DuplicateSearchResult findDuplicates(String issueKey) {
        Map<String, Double> query = entries.get(issueKey);
        if (query == null) {
            throw new IllegalStateException("Issue is missing from duplicate index: " + issueKey);
        }
        Map<String, Double> products = new HashMap<>();
        int largestPosting = 0;
        for (var word : query.entrySet()) {
            Map<String, Double> issues = postings.get(word.getKey());
            largestPosting = Math.max(largestPosting, issues.size());
            double rarity = rarity(word.getKey());
            double weight = word.getValue() * rarity * rarity;
            issues.forEach((key, frequency) -> products.merge(key, weight * frequency, Double::sum));
        }
        products.remove(issueKey);

        List<Candidate> matches = new ArrayList<>();
        products.forEach((key, product) -> {
            double similarity = Math.round(product / (length(issueKey) * length(key)) * ROUNDING) / ROUNDING;
            if (similarity >= settings.minimumSimilarity()) {
                matches.add(candidate(query, key, similarity));
            }
        });
        matches.sort(Comparator.comparingDouble(Candidate::similarity).reversed().thenComparing(Candidate::issueKey));
        String explanation = query.isEmpty()
                ? "The issue has no words to compare, so it has no matches."
                : "Compares the words two issues share; rare words and summary words count more. Similarity is not a probability, and issues that describe one problem in different words can be missed.";
        return new DuplicateSearchResult(issueKey, "WEIGHTED_WORDS", explanation,
                matches.stream().map(Candidate::issueKey).toList(), List.copyOf(matches), settings.minimumSimilarity(),
                new Diagnostics(query.size(), products.size(), largestPosting, matches.size(), false));
    }

    private Candidate candidate(Map<String, Double> query, String key, double similarity) {
        Map<String, Double> other = entries.get(key);
        List<String> shared = query.keySet().stream().filter(other::containsKey)
                .sorted(Comparator.comparingDouble((String word) -> -contribution(query, other, word))
                        .thenComparing(Comparator.naturalOrder()))
                .toList();
        String strongest = String.join(", ", shared.subList(0, Math.min(WORDS_IN_REASON, shared.size())));
        return new Candidate(key, similarity, shared.size(),
                "Shares " + shared.size() + " word stems; the strongest are: " + strongest + ". Similarity is not a probability.");
    }

    private double contribution(Map<String, Double> left, Map<String, Double> right, String word) {
        double rarity = rarity(word);
        return left.get(word) * right.get(word) * rarity * rarity;
    }

    private double rarity(String word) {
        return Math.log((entries.size() + 1.0) / (postings.get(word).size() + 1.0)) + 1;
    }

    private double length(String issueKey) {
        return lengths.computeIfAbsent(issueKey, key -> {
            double sum = 0;
            for (var word : entries.get(key).entrySet()) {
                double weight = word.getValue() * rarity(word.getKey());
                sum += weight * weight;
            }
            return Math.sqrt(sum);
        });
    }

    private Map<String, Double> frequencies(Issue issue) {
        Map<String, Integer> counts = new HashMap<>();
        WordExtractor.words(issue.summary()).forEach(word -> counts.merge(word, settings.summaryWeight(), Integer::sum));
        WordExtractor.words(issue.description()).forEach(word -> counts.merge(word, 1, Integer::sum));
        Map<String, Double> result = new HashMap<>();
        counts.forEach((word, count) -> result.put(word, 1 + Math.log(count)));
        return result;
    }
}
