/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.cloak.Detection;
import com.standardapplied.helios.core.cloak.DetectorConfig;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The detector over {@link TinyGliner}, which finds every word as every label: what is checked is
 * which words are offered to the model, where each lands in the caller's text, and how windows and
 * labels are merged.
 */
class GlinerDetectorTest {

  private static GlinerDetector person;

  @BeforeAll
  static void load() throws Exception {
    person = detector("person");
  }

  @AfterAll
  static void release() {
    person.close();
  }

  private static GlinerDetector detector(String... labels) throws Exception {
    var config = DetectorConfig.newBuilder().withLabels(List.of(labels)).build();
    return new GlinerDetector(
        GlinerModel.open(TinyGliner.TOKENIZER, TinyGliner.ENCODER, TinyGliner.BOUNDARY), config);
  }

  private static List<Detection> inTextOrder(List<Detection> detections) {
    return detections.stream()
        .sorted(Comparator.comparing(Detection::label).thenComparingInt(Detection::start))
        .toList();
  }

  @Test
  void everyWordIsFoundAndTheAddedFullStopIsNot() {
    assertEquals(
        List.of(
            new Detection(0, 5, "PERSON"),
            new Detection(6, 9, "PERSON"),
            new Detection(10, 13, "PERSON")),
        inTextOrder(person.detect("Alice met Bob")));
  }

  @Test
  void aTextEndingInPunctuationReportsItsPunctuationAsWordsToo() {
    assertEquals(
        List.of(new Detection(0, 3, "PERSON"), new Detection(3, 4, "PERSON")),
        inTextOrder(person.detect("Bob!")));
  }

  @Test
  void offsetsAreUtf16UnitsSoAnEmojiBeforeAWordShiftsItByTwo() {
    var detections = inTextOrder(person.detect("😀 Alice"));

    assertEquals(List.of(new Detection(0, 2, "PERSON"), new Detection(3, 8, "PERSON")), detections);
  }

  @Test
  void aLabelIsReportedUpperCasedWithUnderscoresAndEachLabelKeepsItsOwnFindings() throws Exception {
    try (var both = detector("Medical record number", "email")) {
      var detections = inTextOrder(both.detect("Alice met Bob"));

      assertEquals(
          List.of(
              new Detection(0, 5, "EMAIL"),
              new Detection(6, 9, "EMAIL"),
              new Detection(10, 13, "EMAIL"),
              new Detection(0, 5, "MEDICAL_RECORD_NUMBER"),
              new Detection(6, 9, "MEDICAL_RECORD_NUMBER"),
              new Detection(10, 13, "MEDICAL_RECORD_NUMBER")),
          detections);
    }
  }

  @Test
  void aTextOfOneWordAfterTheFullStopIsAddedNeverReachesTheModel() throws Exception {
    var closed = detector("person");
    closed.close();

    assertEquals(List.of(), closed.detect(""));
    assertEquals(List.of(), closed.detect("."));
    assertEquals(List.of(), closed.detect("!"));
    assertEquals(List.of(), closed.detect(" \n"));
  }

  @Test
  void aThousandWordsAreCutIntoWindowsAndMergedWithoutRepeatsOrGaps() {
    var text = "bob ".repeat(1000).trim();

    var detections = inTextOrder(person.detect(text));

    assertEquals(
        IntStream.range(0, 1000).mapToObj(i -> new Detection(i * 4, i * 4 + 3, "PERSON")).toList(),
        detections);
  }

  @Test
  void aTextOfExactlyTheWindowSizeIsOneWindow() {
    var text = "bob ".repeat(384).trim();

    assertEquals(384, person.detect(text).size());
  }

  @Test
  void severalThreadsMayDetectAtOnce() {
    var results =
        IntStream.range(0, 32)
            .parallel()
            .mapToObj(i -> person.detect("Alice met Bob"))
            .distinct()
            .toList();

    assertEquals(1, results.size());
    assertEquals(3, results.getFirst().size());
  }

  @Test
  void aModelThatFailsToRunFailsTheDetection() throws Exception {
    var config = DetectorConfig.newBuilder().withLabels(List.of("person")).build();
    try (var failing =
        new GlinerDetector(
            GlinerModel.open(TinyGliner.TOKENIZER, TinyGliner.BOUNDARY, TinyGliner.BOUNDARY),
            config)) {
      assertThrows(OnnxEmbeddingException.class, () -> failing.detect("Alice met Bob"));
    }
  }
}
