/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class OnnxFileSelectionTest {

  private static final String REVISION = "0123456789abcdef0123456789abcdef01234567";

  @Test
  void aRevisionThatIsNotAFullCommitShaIsRefused() {
    var prefixes = List.of("model");

    var error =
        assertThrows(
            IllegalArgumentException.class, () -> new OnnxFileSelection("main", "onnx", prefixes));

    assertEquals(
        "revision must be a 40-character lowercase hex commit SHA, got: main", error.getMessage());
  }

  @Test
  void aNullRevisionIsRefused() {
    var prefixes = List.of("model");

    assertThrows(
        IllegalArgumentException.class, () -> new OnnxFileSelection(null, "onnx", prefixes));
  }

  @Test
  void atLeastOneOnnxFileStemIsRequired() {
    var none = List.<String>of();

    var error =
        assertThrows(
            IllegalArgumentException.class, () -> new OnnxFileSelection(REVISION, "onnx", none));

    assertEquals("at least one ONNX file stem is required", error.getMessage());
  }

  @Test
  void theStemsAreKeptInOrder() {
    var selection = new OnnxFileSelection(REVISION, "", List.of("b", "a"));

    assertEquals(List.of("b", "a"), selection.onnxFilenamePrefixes());
  }
}
