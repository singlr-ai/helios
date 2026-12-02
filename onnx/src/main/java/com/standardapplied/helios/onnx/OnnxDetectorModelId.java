/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.core.common.Strings;
import java.util.List;

/**
 * Supported ONNX detector model identifiers.
 *
 * <p>Each enum constant maps to a known Hugging Face model, pinned to one commit, that can be
 * downloaded and run locally via ONNX Runtime as a {@link
 * com.standardapplied.helios.core.cloak.Detector}.
 */
public enum OnnxDetectorModelId {

  /**
   * GLiNER 2.5 multilingual (Fastino), exported to ONNX as an encoder and a boundary head: finds
   * spans of text for labels the caller chooses; about 1.1 GB on disk, Apache-2.0.
   */
  GLINER_2_5_MULTI(
      "standardapplied/gliner2.5-multi-v1-onnx", "0870c836dd9a25051962392f390567b9b7a3c649"),

  /**
   * GLiNER 2.5 small (Fastino), English, exported the same way: about a quarter of the size and
   * memory of {@link #GLINER_2_5_MULTI} and faster, for English text; about 280 MB on disk,
   * Apache-2.0.
   */
  GLINER_2_5_SMALL(
      "standardapplied/gliner2.5-small-v1-onnx", "f82cec62d3da67c24e3eae356d2eb40bed7dbd0f");

  static final String ENCODER_FILE = "encoder";
  static final String BOUNDARY_FILE = "boundary";

  private final String id;
  private final String revision;

  OnnxDetectorModelId(String id, String revision) {
    this.id = id;
    this.revision = revision;
  }

  /**
   * Returns the HuggingFace model identifier string.
   *
   * @return the model ID (e.g., "standardapplied/gliner2.5-multi-v1-onnx")
   */
  public String id() {
    return id;
  }

  OnnxFileSelection fileSelection() {
    return new OnnxFileSelection(revision, "onnx", List.of(ENCODER_FILE, BOUNDARY_FILE));
  }

  /**
   * Finds an OnnxDetectorModelId by its string identifier.
   *
   * @param id the model identifier string
   * @return the matching OnnxDetectorModelId, or null if not found
   */
  public static OnnxDetectorModelId fromId(String id) {
    if (Strings.isBlank(id)) {
      return null;
    }
    for (var model : values()) {
      if (model.id.equals(id)) {
        return model;
      }
    }
    return null;
  }

  /**
   * Checks if the given model ID is supported.
   *
   * @param id the model identifier string
   * @return true if the model is supported
   */
  public static boolean isSupported(String id) {
    return fromId(id) != null;
  }
}
