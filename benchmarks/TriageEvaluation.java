import com.jenishsoni.jiratriage.domain.Issue;
import com.jenishsoni.jiratriage.domain.IssuePriority;
import com.jenishsoni.jiratriage.domain.IssueStatus;
import com.jenishsoni.jiratriage.duplicate.NormalizedText;
import com.jenishsoni.jiratriage.service.TriageRules;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

/** Compares the bug rule, and the first version of it, with the issue type people chose. */
public final class TriageEvaluation {

    private static final Pattern FIRST_VERSION = Pattern.compile("\\b(bug|crash|error|fails|failure|broken|expired)\\b");

    public static void main(String[] args) throws Exception {
        int issues = 0;
        int bugs = 0;
        int[] suggested = new int[2];
        int[] correct = new int[2];
        int urgent = 0;
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            String[] parts = line.split("\t", -1);
            var issue = new Issue(parts[0], decode(parts[1]), decode(parts[2]), IssueStatus.OPEN, IssuePriority.MEDIUM, List.of());
            boolean bug = parts[3].equals("Bug");
            boolean[] matched = {
                    FIRST_VERSION.matcher(NormalizedText.normalize(issue.summary() + " " + issue.description())).find(),
                    TriageRules.bug(issue).isPresent()};
            issues++;
            if (bug) { bugs++; }
            for (int version = 0; version < 2; version++) {
                if (matched[version]) { suggested[version]++; }
                if (matched[version] && bug) { correct[version]++; }
            }
            if (TriageRules.urgent(issue).isPresent()) { urgent++; }
        }
        emit("issues", issues);
        emit("bugs", bugs);
        emit("firstVersionSuggested", suggested[0]);
        emit("firstVersionCorrect", correct[0]);
        emit("suggested", suggested[1]);
        emit("correct", correct[1]);
        emit("urgentSuggested", urgent);
    }

    private static String decode(String value) { return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8); }
    private static void emit(String key, Object value) { System.out.println(key + "\t" + value); }
}
