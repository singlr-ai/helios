/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.onnxruntime.OrtException;
import com.standardapplied.helios.core.cloak.Detection;
import com.standardapplied.helios.core.cloak.DetectorConfig;
import com.standardapplied.helios.core.cloak.DetectorProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link OnnxDetectorProvider} as the detector SPI sees it, and how it creates a detector from a
 * cache a finished marker vouches for, complete or not.
 */
class OnnxDetectorProviderTest {

  private static final OnnxDetectorModelId GLINER = OnnxDetectorModelId.GLINER_2_5_MULTI;

  private final OnnxDetectorProvider provider = new OnnxDetectorProvider();

  @TempDir Path cache;

  @Test
  void isNamedOnnxAndFoundByServiceLoader() {
    assertEquals("onnx", provider.name());
    assertTrue(
        DetectorProvider.providers().stream().anyMatch(OnnxDetectorProvider.class::isInstance));
  }

  @Test
  void supportsOnlyCataloguedModels() {
    assertTrue(provider.supports(GLINER.id()));
    assertFalse(provider.supports("acme/tiny"));
    assertFalse(provider.supports(OnnxModelId.NOMIC_EMBED_V1_5.id()));
  }

  @Test
  void refusesAnUncataloguedModel() {
    var error =
        assertThrows(IllegalArgumentException.class, () -> provider.create("acme/tiny", config()));

    assertEquals("Unsupported ONNX model: acme/tiny", error.getMessage());
  }

  @Test
  void resolveRefusesAModelNoProviderSupports() {
    assertThrows(
        IllegalArgumentException.class, () -> DetectorProvider.resolve("acme/tiny", config()));
  }

  @Test
  void aCompleteCacheCreatesADetectorThatDetects() throws IOException {
    var modelDir = finishedModelDirectory();
    Files.copy(TinyGliner.ENCODER, modelDir.resolve("encoder.onnx"));
    Files.copy(TinyGliner.BOUNDARY, modelDir.resolve("boundary.onnx"));
    Files.copy(TinyGliner.TOKENIZER, modelDir.resolve("tokenizer.json"));

    try (var detector = DetectorProvider.resolve(GLINER.id(), config())) {
      assertEquals(
          List.of(new Detection(0, 3, "PERSON"), new Detection(3, 4, "PERSON")),
          detector.detect("Bob!").stream()
              .sorted(java.util.Comparator.comparingInt(Detection::start))
              .toList());
    }
  }

  @Test
  void aCacheWithoutTheEncoderFailsToCreate() throws IOException {
    var modelDir = finishedModelDirectory();

    var error = assertThrows(OnnxEmbeddingException.class, this::create);

    assertEquals(
        "ONNX model file not found: " + modelDir.resolve("encoder.onnx"), error.getMessage());
  }

  @Test
  void aCacheWithoutTheBoundaryHeadFailsToCreate() throws IOException {
    var modelDir = finishedModelDirectory();
    Files.copy(TinyGliner.ENCODER, modelDir.resolve("encoder.onnx"));

    var error = assertThrows(OnnxEmbeddingException.class, this::create);

    assertEquals(
        "ONNX boundary file not found: " + modelDir.resolve("boundary.onnx"), error.getMessage());
  }

  @Test
  void aCacheWithoutTheTokenizerFailsToCreate() throws IOException {
    var modelDir = finishedModelDirectory();
    Files.copy(TinyGliner.ENCODER, modelDir.resolve("encoder.onnx"));
    Files.copy(TinyGliner.BOUNDARY, modelDir.resolve("boundary.onnx"));

    var error = assertThrows(OnnxEmbeddingException.class, this::create);

    assertEquals(
        "Tokenizer file not found: " + modelDir.resolve("tokenizer.json"), error.getMessage());
  }

  @Test
  void aModelFileTheRuntimeCannotLoadFailsToCreateWithItsCause() throws IOException {
    var modelDir = finishedModelDirectory();
    Files.writeString(modelDir.resolve("encoder.onnx"), "not an onnx model");
    Files.copy(TinyGliner.BOUNDARY, modelDir.resolve("boundary.onnx"));
    Files.copy(TinyGliner.TOKENIZER, modelDir.resolve("tokenizer.json"));

    var error = assertThrows(OnnxEmbeddingException.class, this::create);

    assertInstanceOf(OrtException.class, error.getCause());
    assertEquals(
        "Failed to initialize ONNX detector model: " + error.getCause().getMessage(),
        error.getMessage());
  }

  private DetectorConfig config() {
    return DetectorConfig.newBuilder()
        .withWorkingDirectory(cache.toString())
        .withLabels(List.of("person"))
        .build();
  }

  private void create() {
    provider.create(GLINER.id(), config());
  }

  private Path finishedModelDirectory() throws IOException {
    var revision = GLINER.fileSelection().revision();
    var modelDir = Files.createDirectories(cache.resolve(GLINER.id()).resolve(revision));
    Files.createFile(modelDir.resolve(".finished"));
    return modelDir;
  }
}
