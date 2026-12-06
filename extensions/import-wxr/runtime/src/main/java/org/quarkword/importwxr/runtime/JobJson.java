package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorChoice;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportProblem;

/**
 * The JSON of a job's options, counts, authors and problems, built and read as trees (no reflection). The options
 * never hold the users CSV: its spooled copy is a column of its own that the authors phase clears, and no hash is ever
 * part of any of these documents.
 */
final class JobJson {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private JobJson() {}

    static ObjectNode options(ImportOptions options) {
        ObjectNode node = JSON.objectNode();
        node.put("fetchAttachments", options.fetchAttachments());
        node.put("rewriteUrls", options.rewriteUrls());
        node.put("preserveIds", options.preserveIds());
        ObjectNode mapping = node.putObject("authorMapping");
        options.authorMapping().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    switch (entry.getValue()) {
                        case AuthorChoice.Auto auto -> mapping.put(entry.getKey(), "auto");
                        case AuthorChoice.Create create -> mapping.put(entry.getKey(), "create");
                        case AuthorChoice.Existing existing ->
                            mapping.putObject(entry.getKey())
                                    .put("existing", existing.user().value());
                    }
                });
        if (options.defaultAuthor().isPresent()) {
            node.put("defaultAuthor", options.defaultAuthor().get().value());
        } else {
            node.putNull("defaultAuthor");
        }
        return node;
    }

    /** The options stored for a job; {@code usersCsv} is the job's spooled CSV, when it still has one. */
    static ImportOptions options(JsonNode node, Optional<java.nio.file.Path> usersCsv) {
        Map<String, AuthorChoice> mapping = new LinkedHashMap<>();
        node.path("authorMapping").properties().forEach(entry -> {
            JsonNode choice = entry.getValue();
            if (choice.isObject()) {
                mapping.put(
                        entry.getKey(),
                        new AuthorChoice.Existing(
                                UserId.of(choice.path("existing").asLong())));
            } else if ("create".equals(choice.asText())) {
                mapping.put(entry.getKey(), new AuthorChoice.Create());
            } else {
                mapping.put(entry.getKey(), new AuthorChoice.Auto());
            }
        });
        JsonNode defaultAuthor = node.path("defaultAuthor");
        return new ImportOptions(
                node.path("fetchAttachments").asBoolean(true),
                node.path("rewriteUrls").asBoolean(true),
                node.path("preserveIds").asBoolean(true),
                mapping,
                usersCsv,
                defaultAuthor.isIntegralNumber() ? Optional.of(UserId.of(defaultAuthor.asLong())) : Optional.empty());
    }

    static ObjectNode counts(Counts counts) {
        ObjectNode node = JSON.objectNode();
        ObjectNode created = node.putObject("counts");
        counts.counts().forEach(created::put);
        ObjectNode skipped = node.putObject("skipped");
        counts.skipped().forEach(skipped::put);
        return node;
    }

    static Counts counts(JsonNode node) {
        return new Counts(longs(node.path("counts")), longs(node.path("skipped")));
    }

    private static Map<String, Long> longs(JsonNode node) {
        Map<String, Long> values = new LinkedHashMap<>();
        node.properties()
                .forEach(entry -> values.put(entry.getKey(), entry.getValue().asLong()));
        return values;
    }

    static ArrayNode problems(Problems problems) {
        ArrayNode node = JSON.arrayNode();
        for (ImportProblem problem : problems.kept()) {
            node.add(problem(problem));
        }
        if (problems.dropped() > 0) {
            node.add(problem(Problems.marker(problems.dropped())).put("dropped", problems.dropped()));
        }
        return node;
    }

    static Problems problems(JsonNode node, int max) {
        List<ImportProblem> kept = new ArrayList<>();
        long dropped = 0;
        for (JsonNode entry : node) {
            if (Problems.TOO_MANY.equals(entry.path("code").asText()) && entry.has("dropped")) {
                dropped = entry.path("dropped").asLong();
            } else {
                kept.add(problem(entry));
            }
        }
        return new Problems(Math.max(max, kept.size()), kept, dropped);
    }

    private static ObjectNode problem(ImportProblem problem) {
        ObjectNode node = JSON.objectNode();
        node.put("code", problem.code());
        node.put("line", problem.line());
        node.put("column", problem.column());
        if (problem.item().isPresent()) {
            node.put("item", problem.item().get());
        } else {
            node.putNull("item");
        }
        node.put("message", problem.message());
        return node;
    }

    private static ImportProblem problem(JsonNode node) {
        JsonNode item = node.path("item");
        return new ImportProblem(
                node.path("code").asText(),
                node.path("line").asLong(-1),
                node.path("column").asLong(-1),
                item.isTextual() ? Optional.of(item.asText()) : Optional.empty(),
                node.path("message").asText());
    }

    static ArrayNode authors(List<AuthorOutcome> authors) {
        ArrayNode node = JSON.arrayNode();
        for (AuthorOutcome author : authors) {
            ObjectNode entry = node.addObject();
            entry.put("login", author.login());
            if (author.user().isPresent()) {
                entry.put("user", author.user().get().value());
            } else {
                entry.putNull("user");
            }
            entry.put("created", author.created());
            entry.put("passwordImported", author.passwordImported());
        }
        return node;
    }

    static List<AuthorOutcome> authors(JsonNode node) {
        List<AuthorOutcome> authors = new ArrayList<>();
        for (JsonNode entry : node) {
            JsonNode user = entry.path("user");
            authors.add(new AuthorOutcome(
                    entry.path("login").asText(),
                    user.isIntegralNumber() ? Optional.of(UserId.of(user.asLong())) : Optional.empty(),
                    entry.path("created").asBoolean(),
                    entry.path("passwordImported").asBoolean()));
        }
        return authors;
    }
}
