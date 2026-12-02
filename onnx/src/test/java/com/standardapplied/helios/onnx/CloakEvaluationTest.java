/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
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

  private record Configuration(String name, List<Supplier<Detector>> detectors) {}

  private static Supplier<Detector> patterns() {
    return PatternDetector::standard;
  }

  private static Supplier<Detector> gliner(List<String> labels) {
    return () ->
        DetectorProvider.resolve(GLINER, DetectorConfig.newBuilder().withLabels(labels).build());
  }

  private static Supplier<Detector> glinerDescribed() {
    return () -> {
      var config = DetectorConfig.newBuilder();
      WIDE.forEach(label -> config.withLabel(label, DESCRIPTIONS.get(label)));
      return DetectorProvider.resolve(GLINER, config.build());
    };
  }

  private static final List<Configuration> CONFIGURATIONS =
      List.of(
          new Configuration("patterns", List.of(patterns())),
          new Configuration("gliner-wide", List.of(gliner(WIDE))),
          new Configuration("patterns+gliner-wide", List.of(patterns(), gliner(WIDE))),
          new Configuration(
              "patterns+gliner-grouped",
              List.of(
                  patterns(),
                  gliner(PEOPLE_PLACES_DATES),
                  gliner(CONTACT_AND_NETWORK),
                  gliner(IDENTIFIERS_AND_SECRETS))),
          new Configuration("patterns+gliner-described", List.of(patterns(), glinerDescribed())));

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
    Files.writeString(report, CloakEvalReport.render(name, results));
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
    var detectors = configuration.detectors().stream().map(Supplier::get).toList();
    try {
      var cloak = Cloak.newBuilder();
      detectors.forEach(cloak::withDetector);
      var built = cloak.build();
      var scores = new ArrayList<DocumentScore>();
      for (var document : documents) {
        scores.add(CloakScorer.score(document, CloakProbe.run(built, document.text())));
      }
      return scores;
    } finally {
      detectors.forEach(
          detector -> {
            if (detector instanceof LoadedDetector loaded) {
              loaded.close();
            }
          });
    }
  }
}
