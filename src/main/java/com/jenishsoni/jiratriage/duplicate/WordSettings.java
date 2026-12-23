package com.jenishsoni.jiratriage.duplicate;

public record WordSettings(int summaryWeight, double minimumSimilarity) {

    public WordSettings {
        if (summaryWeight < 1 || summaryWeight > 10) {
            throw new IllegalArgumentException("words.summary-weight must be between 1 and 10");
        }
        if (!Double.isFinite(minimumSimilarity) || minimumSimilarity <= 0 || minimumSimilarity > 1) {
            throw new IllegalArgumentException("words.minimum-similarity must be finite and in (0, 1]");
        }
    }
}
