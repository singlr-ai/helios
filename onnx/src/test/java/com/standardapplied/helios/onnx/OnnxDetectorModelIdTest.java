/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class OnnxDetectorModelIdTest {

  private static final OnnxDetectorModelId GLINER = OnnxDetectorModelId.GLINER_2_5_MULTI;

  @Test
  void glinerIsThePinnedOnnxExportOfTheMultilingualModel() {
    assertEquals("standardapplied/gliner2.5-multi-v1-onnx", GLINER.id());
    assertEquals(
        new OnnxFileSelection(
            "0870c836dd9a25051962392f390567b9b7a3c649", "onnx", List.of("encoder", "boundary")),
        GLINER.fileSelection());
  }

  @Test
  void theSmallModelIsThePinnedOnnxExportOfTheEnglishModel() {
    var small = OnnxDetectorModelId.GLINER_2_5_SMALL;
    assertEquals("standardapplied/gliner2.5-small-v1-onnx", small.id());
    assertEquals(
        new OnnxFileSelection(
            "f82cec62d3da67c24e3eae356d2eb40bed7dbd0f", "onnx", List.of("encoder", "boundary")),
        small.fileSelection());
    assertSame(small, OnnxDetectorModelId.fromId(small.id()));
  }

  @Test
  void aModelIsFoundByItsId() {
    assertSame(GLINER, OnnxDetectorModelId.fromId("standardapplied/gliner2.5-multi-v1-onnx"));
    assertTrue(OnnxDetectorModelId.isSupported("standardapplied/gliner2.5-multi-v1-onnx"));
  }

  @Test
  void anUnknownOrBlankIdIsNotSupported() {
    assertNull(OnnxDetectorModelId.fromId("acme/tiny"));
    assertNull(OnnxDetectorModelId.fromId(" "));
    assertNull(OnnxDetectorModelId.fromId(null));
    assertFalse(OnnxDetectorModelId.isSupported("nomic-ai/nomic-embed-text-v1.5"));
  }
}
