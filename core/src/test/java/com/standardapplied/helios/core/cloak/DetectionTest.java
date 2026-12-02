/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DetectionTest {

  @ParameterizedTest
  @ValueSource(strings = {"EMAIL", "MEDICAL_RECORD_NUMBER", "ABCDEFGHIJKLMNOPQRSTUVWXYZ_ABCDE"})
  void aLabelOfUpperCaseWordsJoinedBySingleUnderscoresIsAccepted(String label) {
    assertEquals(label, new Detection(0, 1, label).label());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "email",
        "EMAIL_",
        "_EMAIL",
        "E__MAIL",
        "EMAIL1",
        "E MAIL",
        "ABCDEFGHIJKLMNOPQRSTUVWXYZ_ABCDEF"
      })
  void anyOtherLabelIsRefused(String label) {
    var ex = assertThrows(IllegalArgumentException.class, () -> new Detection(0, 1, label));
    assertEquals(
        "label must be upper-case words joined by single underscores, at most 32 characters: "
            + label,
        ex.getMessage());
  }

  @Test
  void theLabelIsRequired() {
    var ex = assertThrows(NullPointerException.class, () -> new Detection(0, 1, null));
    assertEquals("label must not be null", ex.getMessage());
  }

  @Test
  void aNegativeStartIsRefused() {
    var ex = assertThrows(IllegalArgumentException.class, () -> new Detection(-1, 1, "EMAIL"));
    assertEquals("a detection covers at least one character: [-1, 1)", ex.getMessage());
  }

  @Test
  void anEmptyRangeIsRefused() {
    var ex = assertThrows(IllegalArgumentException.class, () -> new Detection(3, 3, "EMAIL"));
    assertEquals("a detection covers at least one character: [3, 3)", ex.getMessage());
  }
}
