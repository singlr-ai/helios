/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.embedding.EmbeddingConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DetectorConfigTest {

  private static DetectorConfig.Builder withPerson() {
    return DetectorConfig.newBuilder().withLabels(List.of("person"));
  }

  @Test
  void defaultsToTheEmbeddingCacheAndHalfConfidence() {
    var config = withPerson().build();

    assertEquals(EmbeddingConfig.defaults().workingDirectory(), config.workingDirectory());
    assertEquals(0.5, config.threshold());
    assertEquals(List.of("person"), config.labels());
  }

  @Test
  void keepsWhatItIsGiven() {
    var config =
        DetectorConfig.newBuilder()
            .withWorkingDirectory("/tmp/models")
            .withLabels(List.of("Person", "medical record number"))
            .withThreshold(0.8)
            .build();

    assertEquals("/tmp/models", config.workingDirectory());
    assertEquals(List.of("Person", "medical record number"), config.labels());
    assertEquals(0.8, config.threshold());
  }

  @Test
  void aLabelOfTheLongestAllowedLengthIsAccepted() {
    var longest = "a".repeat(Detection.MAX_LABEL_LENGTH);

    assertEquals(List.of(longest), withPerson().withLabels(List.of(longest)).build().labels());
  }

  @Test
  void labelsAreRequired() {
    var error =
        assertThrows(IllegalArgumentException.class, () -> DetectorConfig.newBuilder().build());

    assertEquals("At least one label is required", error.getMessage());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"", " ", "person ", " person", "medical  record", "e-mail", "person2", "naïve"})
  void aLabelThatIsNotWordsOfLettersIsRefused(String label) {
    var builder = withPerson().withLabels(List.of(label));

    var error = assertThrows(IllegalArgumentException.class, builder::build);

    assertEquals(
        "A label is words of ASCII letters separated by single spaces, at most 32 characters: "
            + label,
        error.getMessage());
  }

  @Test
  void aLabelLongerThanADetectionLabelIsRefused() {
    var tooLong = "a".repeat(Detection.MAX_LABEL_LENGTH + 1);

    var builder = withPerson().withLabels(List.of(tooLong));

    assertThrows(IllegalArgumentException.class, builder::build);
  }

  @Test
  void twoLabelsThatDifferOnlyInCaseAreRefused() {
    var builder = withPerson().withLabels(List.of("person", "Person"));

    var error = assertThrows(IllegalArgumentException.class, builder::build);

    assertEquals("Duplicate label: Person", error.getMessage());
  }

  @ParameterizedTest
  @ValueSource(doubles = {0, 1, -0.1, 1.5, Double.NaN})
  void aThresholdOutsideZeroAndOneIsRefused(double threshold) {
    var builder = withPerson().withThreshold(threshold);

    var error = assertThrows(IllegalArgumentException.class, builder::build);

    assertEquals("Threshold must be above 0 and below 1: " + threshold, error.getMessage());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "   "})
  void aBlankWorkingDirectoryIsRefused(String directory) {
    var builder = withPerson().withWorkingDirectory(directory);

    var error = assertThrows(IllegalArgumentException.class, builder::build);

    assertEquals("Working directory must not be blank", error.getMessage());
  }

  @Test
  void aNullWorkingDirectoryIsRefused() {
    var builder = withPerson().withWorkingDirectory(null);

    assertThrows(IllegalArgumentException.class, builder::build);
  }
}
