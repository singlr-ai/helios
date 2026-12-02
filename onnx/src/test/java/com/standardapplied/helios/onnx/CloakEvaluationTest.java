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
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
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
  private static final List<LoadedDetector> LOADED = new ArrayList<>();

  private interface Source extends Function<CloakEvalDocument, Detector> {}

  private record Configuration(String name, String note, List<Source> sources) {}

  private static Source fixed(Detector detector) {
    return document -> detector;
  }

  private static Source gliner(List<String> labels, double threshold) {
    return model(new GlinerSpec(labels, threshold, false));
  }

  private static Source glinerDescribed() {
    return model(new GlinerSpec(WIDE, DEFAULT, true));
  }

  private static Source model(GlinerSpec spec) {
    return document -> MODELS.computeIfAbsent(spec, CloakEvaluationTest::load);
  }

  private static Detector load(GlinerSpec spec) {
    var config = DetectorConfig.newBuilder().withThreshold(spec.threshold());
    if (spec.described()) {
      spec.labels().forEach(label -> config.withLabel(label, DESCRIPTIONS.get(label)));
    } else {
      config.withLabels(spec.labels());
    }
    var loaded = (LoadedDetector) DetectorProvider.resolve(GLINER, config.build());
    LOADED.add(loaded);
    return new CachingDetector(loaded, CACHE_CHARACTERS);
  }

  private static List<Source> grouped(double threshold) {
    return List.of(
        gliner(PEOPLE_PLACES_DATES, threshold),
        gliner(CONTACT_AND_NETWORK, threshold),
        gliner(IDENTIFIERS_AND_SECRETS, threshold));
  }

  private static List<Source> with(Source first, List<Source> rest) {
    return Stream.concat(Stream.of(first), rest.stream()).toList();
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

  private static final List<Configuration> CONFIGURATIONS =
      List.of(
          new Configuration("patterns", null, List.of(standardPatterns())),
          new Configuration("gliner-wide", null, List.of(gliner(WIDE, DEFAULT))),
          new Configuration(
              "patterns+gliner-wide", null, List.of(standardPatterns(), gliner(WIDE, DEFAULT))),
          new Configuration(
              "patterns+gliner-grouped", null, with(standardPatterns(), grouped(DEFAULT))),
          new Configuration(
              "patterns+gliner-described", null, List.of(standardPatterns(), glinerDescribed())),
          new Configuration(
              "patterns+gliner-grouped@0.3", null, with(standardPatterns(), grouped(RELAXED))),
          new Configuration(
              "patterns+gliner-grouped@0.2", null, with(standardPatterns(), grouped(LOOSE))),
          new Configuration("extended-patterns", null, List.of(extendedPatterns())),
          new Configuration(
              "extended+gliner-grouped", null, with(extendedPatterns(), grouped(DEFAULT))),
          new Configuration(
              "extended+gliner-grouped@0.3", null, with(extendedPatterns(), grouped(RELAXED))),
          new Configuration(
              "extended+gliner-grouped+known",
              "uses gold metadata: the gold PERSON and ORGANIZATION values of the first "
                  + HEADER_LINES
                  + " lines of each document",
              with(knownParties(), grouped(DEFAULT))));

  @AfterAll
  static void closeModels() {
    LOADED.forEach(LoadedDetector::close);
    LOADED.clear();
    MODELS.clear();
  }

  @TestFactory
  Stream<DynamicTest> everySet() throws IOException, URISyntaxException {
    var root = Path.of(getClass().getResource("/cloak-eval").toURI());
    try (var sets = Files.list(root)) {
      return sets
          .filter(Files::isDirectory)
          .filter(set -> !set.getFileName().toString().equals("sample"))
          .sorted()
          .map(set -> DynamicTest.dynamicTest(set.getFileName().toString(), () -> evaluate(set)))
          .toList()
          .stream();
    }
  }

  private static void evaluate(Path set) throws IOException {
    var documents = documents(set);
    assertTrue(!documents.isEmpty(), "No documents in " + set);
    var results = new LinkedHashMap<String, List<DocumentScore>>();
    for (var configuration : CONFIGURATIONS) {
      results.put(configuration.name(), scoreAll(configuration, documents));
    }
    var name = set.getFileName().toString();
    var report = Path.of("target", "cloak-eval", name + ".md");
    Files.createDirectories(report.getParent());
    var notes = new HashMap<String, String>();
    CONFIGURATIONS.stream()
        .filter(c -> c.note() != null)
        .forEach(c -> notes.put(c.name(), c.note()));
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
      configuration.sources().forEach(source -> cloak.withDetector(source.apply(document)));
      scores.add(CloakScorer.score(document, CloakProbe.run(cloak.build(), document.text())));
    }
    return scores;
  }
}
