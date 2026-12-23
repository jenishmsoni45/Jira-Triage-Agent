package com.jenishsoni.jiratriage.integration.jira;

import com.fasterxml.jackson.databind.JsonNode;
import com.jenishsoni.jiratriage.domain.OperationException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Reads a Jira description (Atlassian Document Format, version 1) as plain text. Lists, tables, headings and
 * other blocks keep their words but not their formatting. Images and unknown nodes without text are left out.
 */
final class DescriptionReader {

    private static final Set<String> TEXT_BLOCKS = Set.of("paragraph", "heading", "codeBlock", "taskItem", "decisionItem", "caption");

    private DescriptionReader() {}

    static String read(JsonNode description) {
        if (description.isNull() || description.isMissingNode()) {
            return "";
        }
        requireDocument(description);
        List<String> lines = new ArrayList<>();
        description.path("content").forEach(block -> addBlock(block, lines));
        return String.join("\n", lines);
    }

    /** True when writing the text back would lose something, such as a list, a link or bold text. */
    static boolean hasFormatting(JsonNode description) {
        if (description.isNull() || description.isMissingNode()) {
            return false;
        }
        requireDocument(description);
        for (JsonNode block : description.path("content")) {
            if (!type(block).equals("paragraph")) {
                return true;
            }
            for (JsonNode child : block.path("content")) {
                boolean plain = type(child).equals("hardBreak") || type(child).equals("text") && child.path("marks").isEmpty();
                if (!plain) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void requireDocument(JsonNode node) {
        if (!node.isObject() || !type(node).equals("doc") || !node.path("version").isIntegralNumber()
                || node.path("version").asInt() != 1 || !node.path("content").isArray()) {
            throw new OperationException("UNSUPPORTED_DESCRIPTION", "The description is not an Atlassian Document Format version 1 document");
        }
    }

    private static void addBlock(JsonNode block, List<String> lines) {
        String type = type(block);
        if (TEXT_BLOCKS.contains(type)) {
            lines.add(inlineText(block));
            return;
        }
        if (type.equals("tableRow")) {
            List<String> cells = new ArrayList<>();
            block.path("content").forEach(cell -> cells.add(String.join(" ", childLines(cell)).strip()));
            lines.add(String.join(" | ", cells));
            return;
        }
        String title = block.path("attrs").path("title").asText("");
        if (!title.isEmpty()) {
            lines.add(title);
        }
        List<String> children = childLines(block);
        if (type.equals("listItem") && !children.isEmpty()) {
            children.set(0, "- " + children.getFirst());
        }
        lines.addAll(children);
        if (!block.path("content").isArray()) {
            String text = inline(block);
            if (!text.isEmpty()) {
                lines.add(text);
            }
        }
    }

    private static List<String> childLines(JsonNode block) {
        List<String> lines = new ArrayList<>();
        block.path("content").forEach(child -> addBlock(child, lines));
        return lines;
    }

    private static String inlineText(JsonNode block) {
        StringBuilder line = new StringBuilder();
        block.path("content").forEach(child -> line.append(inline(child)));
        return line.toString();
    }

    private static String inline(JsonNode node) {
        JsonNode attributes = node.path("attrs");
        return switch (type(node)) {
            case "text" -> node.path("text").asText("");
            case "hardBreak" -> "\n";
            case "placeholder" -> "";
            case "emoji" -> attributes.path("text").asText(attributes.path("shortName").asText(""));
            case "inlineCard", "blockCard", "embedCard" -> attributes.path("url").asText("");
            case "media", "mediaInline" -> attributes.path("alt").asText("");
            case "date" -> date(attributes.path("timestamp").asText(""));
            default -> node.path("content").isArray() ? inlineText(node) : attributes.path("text").asText("");
        };
    }

    private static String date(String timestamp) {
        try {
            return Instant.ofEpochMilli(Long.parseLong(timestamp)).atOffset(ZoneOffset.UTC).toLocalDate().toString();
        } catch (NumberFormatException | DateTimeException exception) {
            return "";
        }
    }

    private static String type(JsonNode node) {
        return node.path("type").asText("");
    }
}
