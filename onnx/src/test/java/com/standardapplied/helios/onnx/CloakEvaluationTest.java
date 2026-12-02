/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.standardapplied.helios.core.cloak.CachingDetector;
import com.standardapplied.helios.core.cloak.Cloak;
import com.standardapplied.helios.core.cloak.Detector;
import com.standardapplied.helios.core.cloak.DetectorConfig;
import com.standardapplied.helios.core.cloak.DetectorProvider;
import com.standardapplied.helios.core.cloak.LoadedDetector;
import com.standardapplied.helios.core.cloak.PatternDetector;
import com.standardapplied.helios.onnx.CloakScorer.DocumentScore;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Measures how well each cloak configuration in {@link #CONFIGURATIONS} keeps the sensitive values
 * of every labelled set under {@code cloak-eval/} out of what a model is sent. It loads GLiNER and
 * runs every document, so it runs only when {@code HELIOS_CLOAK_EVAL} is set; the report of a set
 * lands in {@code target/cloak-eval/<set>.md}.
 */
@EnabledIfEnvironmentVariable(named = "HELIOS_CLOAK_EVAL", matches = ".+")
class CloakEvaluationTest {

  private static final String GLINER = OnnxDetectorModelId.GLINER_2_5_MULTI.id();

  private static final List<String> PEOPLE_PLACES_DATES =
      List.of("person", "organization", "street address", "date");
  private static final List<String> CONTACT_AND_NETWORK = List.of("phone number", "email", "url");
  private static final List<String> IDENTIFIERS_AND_SECRETS =
      List.of(
          "social security number",
          "medical record number",
          "health plan number",
          "bank account number",
          "tax identification number",
          "license number",
          "case number",
          "serial number",
          "password");
  private static final List<String> WIDE =
      Stream.of(PEOPLE_PLACES_DATES, CONTACT_AND_NETWORK, IDENTIFIERS_AND_SECRETS)
          .flatMap(List::stream)
          .toList();

  private static final Map<String, String> DESCRIPTIONS =
      Map.ofEntries(
          Map.entry("person", "the full or partial name of an individual"),
          Map.entry("organization", "a company, clinic, law firm or insurer by name"),
          Map.entry("street address", "a street, city or postal code where someone lives or works"),
          Map.entry("date", "a date of birth, admission, service, signing or an incident"),
          Map.entry("phone number", "a telephone or fax number"),
          Map.entry("email", "an email address"),
          Map.entry("url", "a web address of a person, portal or private party"),
          Map.entry("social security number", "a United States Social Security number"),
          Map.entry("medical record number", "the number a clinic gives a patient"),
          Map.entry("health plan number", "an insurance member, group or policy number"),
          Map.entry("bank account number", "a bank account number or IBAN"),
          Map.entry("tax identification number", "an employer or taxpayer identification number"),
          Map.entry("license number", "a professional, driver or passport licence number"),
          Map.entry("case number", "a court docket, claim or matter number"),
          Map.entry("serial number", "a device serial number or vehicle identifier"),
          Map.entry("password", "a password, API key or access token"));

  private static final double DEFAULT = DetectorConfig.DEFAULT_THRESHOLD;
  private static final int HEADER_LINES = 15;
  private static final int CACHE_CHARACTERS = 16 << 20;
  private static final double RELAXED = 0.3;
  private static final double LOOSE = 0.2;

  private record GlinerSpec(List<String> labels, double threshold, boolean described) {}

  private static final Map<GlinerSpec, Detector> MODELS = new HashMap<>();
  private static final Map<GlinerSpec, LoadedDetector> OPEN = new HashMap<>();

  private interface Source extends Function<CloakEvalDocument, Detector> {}

  private record Configuration(
      String name, String note, List<Source> deterministic, List<GlinerSpec> models) {}

  private static Source fixed(Detector detector) {
    return document -> detector;
  }

  private static GlinerSpec gliner(List<String> labels, double threshold) {
    return new GlinerSpec(labels, threshold, false);
  }

  private static GlinerSpec glinerDescribed() {
    return new GlinerSpec(WIDE, DEFAULT, true);
  }

  private static Detector model(GlinerSpec spec) {
    return MODELS.computeIfAbsent(spec, CloakEvaluationTest::load);
  }

  private static Detector load(GlinerSpec spec) {
    var config = DetectorConfig.newBuilder().withThreshold(spec.threshold());
    if (spec.described()) {
      spec.labels().forEach(label -> config.withLabel(label, DESCRIPTIONS.get(label)));
    } else {
      config.withLabels(spec.labels());
    }
    var loaded = (LoadedDetector) DetectorProvider.resolve(GLINER, config.build());
    OPEN.put(spec, loaded);
    return new CachingDetector(loaded, CACHE_CHARACTERS);
  }

  private static void keepOnly(List<GlinerSpec> wanted) {
    OPEN.keySet().removeIf(spec -> !wanted.contains(spec) && release(spec));
    MODELS.keySet().removeIf(spec -> !wanted.contains(spec));
  }

  private static boolean release(GlinerSpec spec) {
    OPEN.get(spec).close();
    return true;
  }

  private static List<GlinerSpec> grouped(double threshold) {
    return List.of(
        gliner(PEOPLE_PLACES_DATES, threshold),
        gliner(CONTACT_AND_NETWORK, threshold),
        gliner(IDENTIFIERS_AND_SECRETS, threshold));
  }

  private static Source standardPatterns() {
    return fixed(PatternDetector.standard());
  }

  private static Source extendedPatterns() {
    return fixed(ExtendedPatterns.detector());
  }

  private static Source knownParties() {
    return document -> {
      var builder = ExtendedPatterns.builder();
      headerParties(document).forEach(party -> builder.withValue(party.getKey(), party.getValue()));
      return builder.build();
    };
  }

  private static List<Map.Entry<String, String>> headerParties(CloakEvalDocument document) {
    var headerEnd = document.text().lines().limit(HEADER_LINES).mapToInt(l -> l.length() + 1).sum();
    return document.spans().stream()
        .filter(span -> span.end() <= headerEnd)
        .filter(span -> Set.of("ORGANIZATION", "PERSON").contains(span.label()))
        .map(span -> Map.entry(span.label(), document.value(span)))
        .distinct()
        .toList();
  }

  private static Configuration configuration(
      String name, List<Source> deterministic, List<GlinerSpec> models) {
    return new Configuration(name, null, deterministic, models);
  }

  private static final List<Configuration> CONFIGURATIONS =
      List.of(
          configuration("patterns", List.of(standardPatterns()), List.of()),
          configuration("extended-patterns", List.of(extendedPatterns()), List.of()),
          configuration("gliner-wide", List.of(), List.of(gliner(WIDE, DEFAULT))),
          configuration(
              "patterns+gliner-wide", List.of(standardPatterns()), List.of(gliner(WIDE, DEFAULT))),
          configuration(
              "patterns+gliner-described", List.of(standardPatterns()), List.of(glinerDescribed())),
          configuration("patterns+gliner-grouped", List.of(standardPatterns()), grouped(DEFAULT)),
          configuration("extended+gliner-grouped", List.of(extendedPatterns()), grouped(DEFAULT)),
          new Configuration(
              "extended+gliner-grouped+known",
              "uses gold metadata: the gold PERSON and ORGANIZATION values of the first "
                  + HEADER_LINES
                  + " lines of each document",
              List.of(knownParties()),
              grouped(DEFAULT)),
          configuration(
              "patterns+gliner-grouped@0.3", List.of(standardPatterns()), grouped(RELAXED)),
          configuration(
              "extended+gliner-grouped@0.3", List.of(extendedPatterns()), grouped(RELAXED)),
          configuration(
              "patterns+gliner-grouped@0.2", List.of(standardPatterns()), grouped(LOOSE)));

  @AfterAll
  static void closeModels() {
    keepOnly(List.of());
  }

  @Test
  @Timeout(value = 3, unit = TimeUnit.HOURS)
  void everySetUnderEveryConfiguration() throws IOException, URISyntaxException {
    var root = Path.of(getClass().getResource("/cloak-eval").toURI());
    var sets = new TreeMap<String, List<CloakEvalDocument>>();
    try (var directories = Files.list(root)) {
      for (var set :
          directories
              .filter(Files::isDirectory)
              .filter(set -> !set.getFileName().toString().equals("sample"))
              .toList()) {
        sets.put(set.getFileName().toString(), documents(set));
      }
    }
    var results = new TreeMap<String, Map<String, List<DocumentScore>>>();
    sets.keySet().forEach(set -> results.put(set, new LinkedHashMap<>()));
    for (var configuration : CONFIGURATIONS) {
      keepOnly(configuration.models());
      sets.forEach(
          (set, documents) ->
              results.get(set).put(configuration.name(), scoreAll(configuration, documents)));
    }
    for (var set : sets.keySet()) {
      report(set, sets.get(set), results.get(set));
    }
  }

  private static void report(
      String name, List<CloakEvalDocument> documents, Map<String, List<DocumentScore>> results)
      throws IOException {
    assertTrue(!documents.isEmpty(), "No documents in " + name);
    var notes = new HashMap<String, String>();
    CONFIGURATIONS.stream()
        .filter(c -> c.note() != null)
        .forEach(c -> notes.put(c.name(), c.note()));
    var report = Path.of("target", "cloak-eval", name + ".md");
    Files.createDirectories(report.getParent());
    Files.writeString(report, CloakEvalReport.render(name, results, notes));
    Files.writeString(report.resolveSibling(name + ".json"), CloakEvalReport.json(results));
    System.out.println("Cloak evaluation of " + name + " (" + documents.size() + " documents)");
    System.out.println(CloakEvalReport.summary(results));
    results.values().forEach(scores -> assertEquals(documents.size(), scores.size()));
  }

  private static List<CloakEvalDocument> documents(Path set) throws IOException {
    try (var files = Files.list(set)) {
      return files
          .filter(file -> !file.getFileName().toString().startsWith("_"))
          .filter(file -> file.getFileName().toString().endsWith(".txt"))
          .sorted()
          .map(CloakEvalParser::parse)
          .toList();
    }
  }

  private static List<DocumentScore> scoreAll(
      Configuration configuration, List<CloakEvalDocument> documents) {
    var scores = new ArrayList<DocumentScore>();
    for (var document : documents) {
      var cloak = Cloak.newBuilder();
      configuration.deterministic().forEach(source -> cloak.withDetector(source.apply(document)));
      configuration.models().forEach(spec -> cloak.withDetector(model(spec)));
      scores.add(CloakScorer.score(document, CloakProbe.run(cloak.build(), document.text())));
    }
    return scores;
  }
}
