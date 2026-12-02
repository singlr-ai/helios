/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.onnx.CloakScorer.DocumentScore;
import com.standardapplied.helios.onnx.CloakScorer.Outcome;
import com.standardapplied.helios.onnx.CloakScorer.SpanResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Renders the scores of every configuration over one set as Markdown. */
final class CloakEvalReport {

  private static final int MOST_LEAKED = 15;
  private static final int LEAKED_LABELS = 5;
  private static final int DOCUMENTS_SHOWN = 3;
  private static final String OUTCOMES = "gold | cloaked % | partly % | leaked %";

  private record Tally(
      int gold, int cloaked, int partly, int leaked, int overCloaked, int nonGold) {

    static Tally of(List<DocumentScore> documents, Predicate<SpanResult> filter) {
      var spans = documents.stream().flatMap(d -> d.spans().stream()).filter(filter).toList();
      return new Tally(
          spans.size(),
          count(spans, Outcome.CLOAKED),
          count(spans, Outcome.PARTLY),
          count(spans, Outcome.LEAKED),
          documents.stream().mapToInt(DocumentScore::overCloaked).sum(),
          documents.stream().mapToInt(DocumentScore::nonGold).sum());
    }

    private static int count(List<SpanResult> spans, Outcome outcome) {
      return (int) spans.stream().filter(s -> s.outcome() == outcome).count();
    }

    String outcomes() {
      return "%d | %s | %s | %s"
          .formatted(gold, percent(cloaked, gold), percent(partly, gold), percent(leaked, gold));
    }

    String overCloaking() {
      return percent(overCloaked, nonGold);
    }

    private static String percent(int part, int whole) {
      return whole == 0 ? "-" : "%.1f".formatted(100.0 * part / whole);
    }
  }

  private CloakEvalReport() {}

  /**
   * A compact table: one row per configuration.
   *
   * @param results the scores of each configuration, by name
   * @return the Markdown table
   */
  static String summary(Map<String, List<DocumentScore>> results) {
    var table =
        new StringBuilder(
            "| configuration | " + OUTCOMES + " | over-cloaked % |\n|---|---|---|---|---|---|\n");
    results.forEach(
        (name, documents) -> {
          var tally = Tally.of(documents, span -> true);
          table.append(
              "| %s | %s | %s |\n".formatted(name, tally.outcomes(), tally.overCloaking()));
        });
    table.append("\nLeaked by label, top %d (leaked/gold):\n\n".formatted(LEAKED_LABELS));
    results.forEach(
        (name, documents) -> table.append("- %s: %s\n".formatted(name, topLeaked(documents))));
    return table.toString();
  }

  private static String topLeaked(List<DocumentScore> documents) {
    var labels = labels(documents);
    var leaked = new TreeMap<String, Tally>();
    labels.forEach(label -> leaked.put(label, Tally.of(documents, s -> s.label().equals(label))));
    var top =
        leaked.entrySet().stream()
            .filter(e -> e.getValue().leaked() > 0)
            .sorted(
                Comparator.comparingInt((Map.Entry<String, Tally> e) -> e.getValue().leaked())
                    .reversed())
            .limit(LEAKED_LABELS)
            .map(e -> "%s %d/%d".formatted(e.getKey(), e.getValue().leaked(), e.getValue().gold()))
            .collect(Collectors.joining(", "));
    return top.isEmpty() ? "none" : top;
  }

  private static TreeSet<String> labels(List<DocumentScore> documents) {
    return documents.stream()
        .flatMap(d -> d.spans().stream())
        .map(SpanResult::label)
        .collect(Collectors.toCollection(TreeSet::new));
  }

  /**
   * The counts of every configuration by label, for programs to compare runs.
   *
   * @param results the scores of each configuration, by name
   * @return a JSON object: configuration, then label, then gold, cloaked, partly and leaked counts
   */
  static String json(Map<String, List<DocumentScore>> results) {
    var configurations = new ArrayList<String>();
    results.forEach(
        (name, documents) -> {
          var labels = new ArrayList<String>();
          labels(documents)
              .forEach(
                  label -> {
                    var t = Tally.of(documents, s -> s.label().equals(label));
                    labels.add(
                        "    %s: {\"gold\": %d, \"cloaked\": %d, \"partly\": %d, \"leaked\": %d}"
                            .formatted(
                                quoted(label), t.gold(), t.cloaked(), t.partly(), t.leaked()));
                  });
          configurations.add(
              "  %s: {\n%s\n  }".formatted(quoted(name), String.join(",\n", labels)));
        });
    return "{\n" + String.join(",\n", configurations) + "\n}\n";
  }

  private static String quoted(String text) {
    return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }

  /**
   * The full report of one set.
   *
   * @param set the set's name
   * @param results the scores of each configuration, by name
   * @param notes what to say after the name in a configuration's heading, by name
   * @return the Markdown report
   */
  static String render(
      String set, Map<String, List<DocumentScore>> results, Map<String, String> notes) {
    var report = new StringBuilder("# Cloak evaluation: " + set + "\n\n");
    report.append(summary(results));
    results.forEach(
        (name, documents) -> report.append(configuration(name, notes.get(name), documents)));
    return report.toString();
  }

  private static String configuration(String name, String note, List<DocumentScore> documents) {
    return "\n## %s\n\n%s%s%s%s"
        .formatted(
            note == null ? name : "%s (%s)".formatted(name, note),
            labelTable(documents),
            groupTable("difficulty", documents, d -> d.document().difficulty()),
            groupTable("length", documents, d -> d.document().lengthBand()),
            mostLeaked(documents));
  }

  private static String labelTable(List<DocumentScore> documents) {
    var labels = labels(documents);
    var table = new StringBuilder("| label | " + OUTCOMES + " |\n|---|---|---|---|---|\n");
    labels.forEach(
        label ->
            table.append(
                "| %s | %s |\n"
                    .formatted(
                        label, Tally.of(documents, s -> s.label().equals(label)).outcomes())));
    var all = Tally.of(documents, s -> true);
    table.append("| **all** | %s |\n\n".formatted(all.outcomes()));
    return table.toString();
  }

  private static String groupTable(
      String title, List<DocumentScore> documents, Function<DocumentScore, String> group) {
    var groups = new TreeMap<String, List<DocumentScore>>();
    documents.forEach(d -> groups.computeIfAbsent(group.apply(d), k -> new ArrayList<>()).add(d));
    var table =
        new StringBuilder(
            "| %s | documents | %s | over-cloaked %% |\n|---|---|---|---|---|---|---|\n"
                .formatted(title, OUTCOMES));
    groups.forEach(
        (key, members) -> {
          var tally = Tally.of(members, s -> true);
          table.append(
              "| %s | %d | %s | %s |\n"
                  .formatted(key, members.size(), tally.outcomes(), tally.overCloaking()));
        });
    return table.append('\n').toString();
  }

  private record Key(String label, String value) {}

  private static String mostLeaked(List<DocumentScore> documents) {
    var leaked = new LinkedHashMap<Key, List<String>>();
    documents.stream()
        .flatMap(d -> d.spans().stream())
        .filter(s -> s.outcome() == Outcome.LEAKED)
        .forEach(
            s ->
                leaked
                    .computeIfAbsent(new Key(s.label(), s.value()), k -> new ArrayList<>())
                    .add(s.documentId()));
    var section =
        new StringBuilder(
            "Most-leaked gold values:\n\n| count | label | value | documents |\n|---|---|---|---|\n");
    leaked.entrySet().stream()
        .sorted(
            Comparator.comparingInt((Map.Entry<Key, List<String>> e) -> e.getValue().size())
                .reversed())
        .limit(MOST_LEAKED)
        .forEach(entry -> section.append(leakedRow(entry.getKey(), entry.getValue())));
    return section.append('\n').toString();
  }

  private static String leakedRow(Key key, List<String> documentIds) {
    return "| %d | %s | %s | %s |\n"
        .formatted(
            documentIds.size(),
            key.label(),
            key.value().replace("|", "\\|"),
            documentIds.stream()
                .distinct()
                .limit(DOCUMENTS_SHOWN)
                .collect(Collectors.joining(", ")));
  }
}
