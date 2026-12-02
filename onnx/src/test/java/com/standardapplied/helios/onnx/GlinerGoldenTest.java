/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import com.standardapplied.helios.core.cloak.DetectorConfig;
import com.standardapplied.helios.core.cloak.DetectorProvider;
import com.standardapplied.helios.core.cloak.LoadedDetector;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Parity with the official {@code gliner2} 2.2.0 package on {@code fastino/gliner2.5-multi-v1}: for
 * each input in {@code gliner-golden.json} the real model, loaded through the detector SPI, reports
 * exactly the spans, labels and UTF-16 offsets the package did, with scores within a thousandth. A
 * detector holds its labels, so the model is loaded once for each distinct label set, and cases are
 * run grouped by label set.
 */
class GlinerGoldenTest {

  private static final double SCORE_TOLERANCE = 1e-3;

  private record Entity(String label, int start, int end, double score) {}

  private record Golden(String id, String text, List<String> labels, List<Entity> entities) {}

  private static LoadedDetector detector;
  private static List<String> loadedLabels = List.of();

  @AfterAll
  static void release() {
    if (detector != null) {
      detector.close();
    }
  }

  @TestFactory
  Stream<DynamicTest> reportsWhatTheReferencePackageReported() throws IOException {
    return goldens().stream()
        .sorted(Comparator.comparing(golden -> golden.labels().toString()))
        .map(golden -> DynamicTest.dynamicTest(golden.id(), () -> matches(golden)));
  }

  private static void matches(Golden golden) {
    var findings =
        assertInstanceOf(GlinerDetector.class, detectorFor(golden.labels()))
            .findings(golden.text());

    var expected = golden.entities().stream().map(GlinerGoldenTest::key).sorted().toList();
    var actual =
        findings.stream()
            .map(
                finding ->
                    "%s [%d, %d)"
                        .formatted(
                            finding.detection().label(),
                            finding.detection().start(),
                            finding.detection().end()))
            .sorted()
            .toList();
    assertEquals(expected, actual, golden.id());
    for (var entity : golden.entities()) {
      var finding =
          findings.stream().filter(f -> key(entity).equals(key(f))).findFirst().orElseThrow();
      assertEquals(
          entity.score(), finding.score(), SCORE_TOLERANCE, golden.id() + " " + key(entity));
    }
    assertEquals(
        findings.stream().map(GlinerDetector.Finding::detection).toList(),
        detectorFor(golden.labels()).detect(golden.text()),
        golden.id());
  }

  private static String key(Entity entity) {
    return "%s [%d, %d)"
        .formatted(
            entity.label().toUpperCase(Locale.ROOT).replace(' ', '_'),
            entity.start(),
            entity.end());
  }

  private static String key(GlinerDetector.Finding finding) {
    var detection = finding.detection();
    return "%s [%d, %d)".formatted(detection.label(), detection.start(), detection.end());
  }

  private static LoadedDetector detectorFor(List<String> labels) {
    if (!labels.equals(loadedLabels)) {
      release();
      detector =
          DetectorProvider.resolve(
              OnnxDetectorModelId.GLINER_2_5_MULTI.id(),
              DetectorConfig.newBuilder().withLabels(labels).build());
      loadedLabels = labels;
    }
    return detector;
  }

  private static List<Golden> goldens() throws IOException {
    var tree =
        new ObjectMapper()
            .readTree(Files.readString(Path.of("src/test/resources/gliner-golden.json")));
    var goldens = new ArrayList<Golden>();
    for (var node : tree) {
      goldens.add(
          new Golden(
              node.get("id").asText(),
              node.get("text").asText(),
              strings(node.get("labels")),
              entities(node.get("entities"))));
    }
    return goldens;
  }

  private static List<String> strings(JsonNode array) {
    var strings = new ArrayList<String>();
    array.forEach(node -> strings.add(node.asText()));
    return strings;
  }

  private static List<Entity> entities(JsonNode array) {
    var entities = new ArrayList<Entity>();
    for (var node : array) {
      entities.add(
          new Entity(
              node.get("label").asText(),
              node.get("start").asInt(),
              node.get("end").asInt(),
              node.get("score").asDouble()));
    }
    return entities;
  }
}
