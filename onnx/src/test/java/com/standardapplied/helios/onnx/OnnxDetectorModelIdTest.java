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
    assertEquals("DanKau/gliner2.5-multi-v1-onnx", GLINER.id());
    assertEquals(
        new OnnxFileSelection(
            "481ad683a5420349c20f7ccc992efd25f9f3b809", "onnx", List.of("encoder", "boundary")),
        GLINER.fileSelection());
  }

  @Test
  void aModelIsFoundByItsId() {
    assertSame(GLINER, OnnxDetectorModelId.fromId("DanKau/gliner2.5-multi-v1-onnx"));
    assertTrue(OnnxDetectorModelId.isSupported("DanKau/gliner2.5-multi-v1-onnx"));
  }

  @Test
  void anUnknownOrBlankIdIsNotSupported() {
    assertNull(OnnxDetectorModelId.fromId("acme/tiny"));
    assertNull(OnnxDetectorModelId.fromId(" "));
    assertNull(OnnxDetectorModelId.fromId(null));
    assertFalse(OnnxDetectorModelId.isSupported("nomic-ai/nomic-embed-text-v1.5"));
  }
}
