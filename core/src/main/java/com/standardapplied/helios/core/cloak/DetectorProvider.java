/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.List;
import java.util.ServiceLoader;

/**
 * Service Provider Interface (SPI) for detectors backed by a model.
 *
 * <p>Implementations are discovered via JPMS {@link ServiceLoader}. Provider modules declare
 * themselves with {@code provides com.standardapplied.helios.core.cloak.DetectorProvider with ...}
 * in their {@code module-info.java}.
 *
 * <p>Example usage:
 *
 * <pre>{@code
 * var config = DetectorConfig.newBuilder().withLabels(List.of("person")).build();
 * LoadedDetector detector = DetectorProvider.resolve("standardapplied/gliner2.5-multi-v1-onnx", config);
 * }</pre>
 */
public interface DetectorProvider {

  /**
   * The unique name of this provider.
   *
   * @return provider name (e.g., "onnx")
   */
  String name();

  /**
   * Check if this provider supports the given model name.
   *
   * @param modelName the model identifier to check
   * @return true if this provider can create detectors for the given model
   */
  boolean supports(String modelName);

  /**
   * Loads a model and returns the detector that runs it.
   *
   * @param modelName the model to load (e.g., "standardapplied/gliner2.5-multi-v1-onnx")
   * @param config the labels to look for and where the model is cached
   * @return a detector holding the loaded model; close it to release the model
   * @throws IllegalArgumentException if the model name is not supported by this provider
   */
  LoadedDetector create(String modelName, DetectorConfig config);

  /**
   * List all available detector providers discovered via ServiceLoader.
   *
   * @return immutable list of all registered providers
   */
  static List<DetectorProvider> providers() {
    return ServiceLoader.load(DetectorProvider.class).stream()
        .map(ServiceLoader.Provider::get)
        .toList();
  }

  /**
   * Finds the first provider that supports the model name and creates its detector.
   *
   * @param modelName the model identifier (e.g., "standardapplied/gliner2.5-multi-v1-onnx")
   * @param config the labels to look for and where the model is cached
   * @return the created detector; close it to release the model
   * @throws IllegalArgumentException if no provider supports the model name
   */
  static LoadedDetector resolve(String modelName, DetectorConfig config) {
    return providers().stream()
        .filter(provider -> provider.supports(modelName))
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalArgumentException("No detector provider found for model: " + modelName))
        .create(modelName, config);
  }
}
