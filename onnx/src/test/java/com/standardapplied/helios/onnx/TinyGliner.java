/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * A GLiNER model small enough to check by hand, under {@code src/test/resources/gliner-tiny}. Its
 * tokenizer is a word-level vocabulary of {@code ( ) [P] [E] [SEP_TEXT] entities person . ! ? alice
 * met bob email}, every other word being {@code [UNK]} (id 0) and a {@code ~} being erased. Its
 * encoder gives each token the hidden state {@code [id, position]}. Its boundary head scores the
 * label {@code q} against the word {@code w} with the dot product of their states, so every
 * candidate {@code [w, w + 1)} is valid and scores far above any threshold, and abstains for a
 * label with {@code -position} of its marker, so never.
 */
final class TinyGliner {

  static final Path DIRECTORY = Path.of("src/test/resources/gliner-tiny");
  static final Path TOKENIZER = DIRECTORY.resolve("tokenizer.json");
  static final Path ENCODER = DIRECTORY.resolve("encoder.onnx");
  static final Path BOUNDARY = DIRECTORY.resolve("boundary.onnx");

  private TinyGliner() {}

  static HuggingFaceTokenizer tokenizer() throws IOException {
    return HuggingFaceTokenizer.newInstance(
        TOKENIZER, Map.of("addSpecialTokens", "false", "truncation", "false"));
  }
}
