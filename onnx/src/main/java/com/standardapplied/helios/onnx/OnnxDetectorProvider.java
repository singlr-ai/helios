/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.core.cloak.DetectorConfig;
import com.standardapplied.helios.core.cloak.DetectorProvider;
import com.standardapplied.helios.core.cloak.LoadedDetector;
import java.util.logging.Logger;

/**
 * ONNX Runtime detector provider. Downloads models from HuggingFace and runs inference locally via
 * ONNX Runtime.
 *
 * <p>Discovered via JPMS ServiceLoader. Supports the models of {@link OnnxDetectorModelId}.
 */
public final class OnnxDetectorProvider implements DetectorProvider {

  private static final Logger LOGGER = Logger.getLogger(OnnxDetectorProvider.class.getName());

  /** No-arg constructor for ServiceLoader. */
  public OnnxDetectorProvider() {}

  @Override
  public String name() {
    return "onnx";
  }

  @Override
  public boolean supports(String modelName) {
    return OnnxDetectorModelId.isSupported(modelName);
  }

  @Override
  public LoadedDetector create(String modelName, DetectorConfig config) {
    var model = OnnxDetectorModelId.fromId(modelName);
    if (model == null) {
      throw new IllegalArgumentException("Unsupported ONNX model: " + modelName);
    }
    LOGGER.info("Creating ONNX detector model: %s".formatted(modelName));
    return new GlinerDetector(GlinerModel.load(model, config.workingDirectory()), config);
  }
}
