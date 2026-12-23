import com.jenishsoni.jiratriage.domain.Issue;
import com.jenishsoni.jiratriage.domain.IssuePriority;
import com.jenishsoni.jiratriage.domain.IssueStatus;
import com.jenishsoni.jiratriage.duplicate.DuplicateIndex;
import com.jenishsoni.jiratriage.duplicate.DuplicateSettings;
import com.jenishsoni.jiratriage.duplicate.LshDuplicateIndex;
import com.jenishsoni.jiratriage.duplicate.WeightedWordIndex;
import com.jenishsoni.jiratriage.duplicate.WordSettings;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Random;
import java.util.Set;

/** Runs one duplicate index over a project's issues and compares it with the duplicate links people recorded. */
public final class DuplicateEvaluation {

    private static final int SHOWN = 10;
    private static final int UNLINKED_SAMPLE = 500;

    private record Pair(String duplicate, String original) {}

    public static void main(String[] args) throws Exception {
        List<Issue> issues = new ArrayList<>();
        List<Pair> recorded = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(args[1]))) {
            String[] parts = line.split("\t", -1);
            issues.add(new Issue(parts[0], decode(parts[1]), decode(parts[2]), IssueStatus.OPEN, IssuePriority.MEDIUM, List.of()));
            for (String original : parts[3].split(",")) {
                if (!original.isEmpty()) { recorded.add(new Pair(parts[0], original)); }
            }
        }
        Set<String> keys = new HashSet<>();
        issues.forEach(issue -> keys.add(issue.key()));
        List<Pair> pairs = recorded.stream().filter(pair -> keys.contains(pair.original())).toList();
        Set<String> linked = new HashSet<>();
        pairs.forEach(pair -> { linked.add(pair.duplicate()); linked.add(pair.original()); });

        System.gc();
        long heapBefore = usedHeap();
        long start = System.nanoTime();
        DuplicateIndex index = index(args[0]);
        issues.forEach(index::upsert);
        emit("buildMillis", millisSince(start));
        System.gc();
        emit("indexHeapMiB", (usedHeap() - heapBefore) / 1048576.0);
        emit("issues", issues.size());
        emit("recordedPairs", pairs.size());

        List<String> sample = new ArrayList<>(issues.stream().map(Issue::key).filter(key -> !linked.contains(key)).toList());
        Collections.shuffle(sample, new Random(1));
        sample = sample.subList(0, Math.min(UNLINKED_SAMPLE, sample.size()));
        start = System.nanoTime();
        index.findDuplicates(sample.getFirst());
        emit("firstQueryMillis", millisSince(start));

        int first = 0;
        int inFive = 0;
        int shown = 0;
        List<Double> latency = new ArrayList<>();
        for (Pair pair : pairs) {
            start = System.nanoTime();
            var result = index.findDuplicates(pair.duplicate()).limitedTo(SHOWN);
            latency.add(millisSince(start));
            int position = result.candidateKeys().indexOf(pair.original());
            if (position == 0) { first++; }
            if (position >= 0 && position < 5) { inFive++; }
            if (position >= 0) { shown++; }
        }
        emit("foundFirst", first);
        emit("foundInTop5", inFive);
        emit("foundInTop10", shown);

        int suggestions = 0;
        int silent = 0;
        for (String key : sample) {
            start = System.nanoTime();
            int size = index.findDuplicates(key).limitedTo(SHOWN).candidates().size();
            latency.add(millisSince(start));
            suggestions += size;
            if (size == 0) { silent++; }
        }
        emit("unlinkedIssues", sample.size());
        emit("unlinkedSuggestions", suggestions);
        emit("unlinkedWithNoSuggestion", silent);
        double[] sorted = latency.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        emit("queries", sorted.length);
        emit("queryP50Millis", sorted[(int) Math.ceil(sorted.length * 0.50) - 1]);
        emit("queryP95Millis", sorted[(int) Math.ceil(sorted.length * 0.95) - 1]);
    }

    private static DuplicateIndex index(String method) throws Exception {
        var properties = new Properties();
        try (var input = DuplicateEvaluation.class.getResourceAsStream("/application.properties")) { properties.load(input); }
        String prefix = "triage.duplicates.";
        return switch (method) {
            case "words" -> new WeightedWordIndex(new WordSettings(
                    Integer.parseInt(properties.getProperty(prefix + "words.summary-weight")),
                    Double.parseDouble(properties.getProperty(prefix + "words.minimum-similarity"))));
            case "phrases" -> new LshDuplicateIndex(new DuplicateSettings(
                    Integer.parseInt(properties.getProperty(prefix + "shingle-size")),
                    Integer.parseInt(properties.getProperty(prefix + "signature-size")),
                    Integer.parseInt(properties.getProperty(prefix + "bands")),
                    Long.parseLong(properties.getProperty(prefix + "seed")),
                    Double.parseDouble(properties.getProperty(prefix + "minimum-similarity"))));
            default -> throw new IllegalArgumentException("Method must be words or phrases");
        };
    }

    private static String decode(String value) { return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8); }
    private static long usedHeap() { return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory(); }
    private static double millisSince(long start) { return (System.nanoTime() - start) / 1_000_000.0; }
    private static void emit(String key, Object value) { System.out.println(key + "\t" + value); }
}
