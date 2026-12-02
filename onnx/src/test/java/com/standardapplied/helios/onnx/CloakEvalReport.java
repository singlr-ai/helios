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
    return table.toString();
  }

  /**
   * The full report of one set.
   *
   * @param set the set's name
   * @param results the scores of each configuration, by name
   * @return the Markdown report
   */
  static String render(String set, Map<String, List<DocumentScore>> results) {
    var report = new StringBuilder("# Cloak evaluation: " + set + "\n\n");
    report.append(summary(results));
    results.forEach((name, documents) -> report.append(configuration(name, documents)));
    return report.toString();
  }

  private static String configuration(String name, List<DocumentScore> documents) {
    return "\n## %s\n\n%s%s%s%s"
        .formatted(
            name,
            labelTable(documents),
            groupTable("difficulty", documents, d -> d.document().difficulty()),
            groupTable("length", documents, d -> d.document().lengthBand()),
            mostLeaked(documents));
  }

  private static String labelTable(List<DocumentScore> documents) {
    var labels =
        documents.stream()
            .flatMap(d -> d.spans().stream())
            .map(SpanResult::label)
            .collect(Collectors.toCollection(TreeSet::new));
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
