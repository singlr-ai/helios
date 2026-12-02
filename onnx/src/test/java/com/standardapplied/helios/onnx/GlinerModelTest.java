/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.onnxruntime.OrtException;
import com.standardapplied.helios.onnx.GlinerModel.Candidate;
import com.standardapplied.helios.onnx.GlinerModel.LabelScores;
import com.standardapplied.helios.onnx.WordSplitter.Word;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The two-graph runner over {@link TinyGliner}, whose scores can be worked out by hand. */
class GlinerModelTest {

  @TempDir Path directory;

  @Test
  void everyLabelIsScoredAgainstEveryWordWithTheDotProductOfTheirStates() throws Exception {
    try (var model =
        GlinerModel.open(TinyGliner.TOKENIZER, TinyGliner.ENCODER, TinyGliner.BOUNDARY)) {
      var prompt =
          Prompt.build(
              model.tokenizer(),
              List.of("person", "email"),
              Map.of(),
              List.of(new Word("alice", 0, 5), new Word("bob", 6, 9)));

      var scores = model.run(prompt);

      assertEquals(
          List.of(
              new LabelScores(-4f, List.of(new Candidate(0, 1, 88f), new Candidate(1, 2, 100f))),
              new LabelScores(-6f, List.of(new Candidate(0, 1, 110f), new Candidate(1, 2, 124f)))),
          scores);
    }
  }

  @Test
  void theTokenizerKeepsEveryTokenOfALongPiece() throws Exception {
    try (var model =
        GlinerModel.open(TinyGliner.TOKENIZER, TinyGliner.ENCODER, TinyGliner.BOUNDARY)) {
      var piece = "alice ".repeat(2000);

      assertEquals(2000, model.tokenizer().encode(piece, false, false).getIds().length);
    }
  }

  @Test
  void closingReleasesTheTokenizerAndASecondCloseDoesNothing() throws Exception {
    var model = GlinerModel.open(TinyGliner.TOKENIZER, TinyGliner.ENCODER, TinyGliner.BOUNDARY);
    var tokenizer = model.tokenizer();

    model.close();
    model.close();

    assertTrue(tokenizer.isReleased());
  }

  @Test
  void aGraphThatDoesNotTakeThePromptFailsTheRunWithItsCause() throws Exception {
    try (var model =
        GlinerModel.open(TinyGliner.TOKENIZER, TinyGliner.BOUNDARY, TinyGliner.BOUNDARY)) {
      var prompt =
          Prompt.build(
              model.tokenizer(), List.of("person"), Map.of(), List.of(new Word("alice", 0, 5)));

      var error = assertThrows(OnnxModelException.class, () -> model.run(prompt));

      assertInstanceOf(OrtException.class, error.getCause());
      assertEquals(
          "Failed to run the ONNX detector model: " + error.getCause().getMessage(),
          error.getMessage());
    }
  }

  @Test
  void aBoundaryFileTheRuntimeCannotLoadFailsToOpen() throws IOException {
    var broken = Files.writeString(directory.resolve("boundary.onnx"), "not an onnx model");

    assertThrows(
        OrtException.class,
        () -> GlinerModel.open(TinyGliner.TOKENIZER, TinyGliner.ENCODER, broken));
  }

  @Test
  void aTokenizerThatCannotBeReadFailsToOpen() {
    var missing = directory.resolve("tokenizer.json");

    assertThrows(
        IOException.class,
        () -> GlinerModel.open(missing, TinyGliner.ENCODER, TinyGliner.BOUNDARY));
    assertFalse(Files.exists(missing));
  }
}
