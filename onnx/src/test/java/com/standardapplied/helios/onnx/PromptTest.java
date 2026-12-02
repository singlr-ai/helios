/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import com.standardapplied.helios.onnx.WordSplitter.Word;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Prompt assembly over {@link TinyGliner}'s tokenizer, whose ids are listed in its Javadoc. */
class PromptTest {

  private static HuggingFaceTokenizer tokenizer;

  @BeforeAll
  static void load() throws IOException {
    tokenizer = TinyGliner.tokenizer();
  }

  @AfterAll
  static void release() {
    tokenizer.close();
  }

  private static List<Word> words(String... texts) {
    return java.util.Arrays.stream(texts).map(text -> new Word(text, 0, 1)).toList();
  }

  @Test
  void theLabelsAndWordsAreTokenizedPieceByPieceBehindTheFixedFrame() {
    var prompt =
        Prompt.build(
            tokenizer, List.of("person", "email"), Map.of(), words("Alice", "met", "Bob", "."));

    assertArrayEquals(new long[] {1, 3, 6, 1, 4, 7, 4, 14, 2, 2, 5, 11, 12, 13, 8}, prompt.ids());
    assertArrayEquals(new int[] {4, 6}, prompt.labelPositions());
    assertArrayEquals(new int[] {11, 12, 13, 14}, prompt.wordPositions());
  }

  @Test
  void wordsAreLowerCasedAndAnUnknownWordIsTheUnknownToken() {
    var prompt = Prompt.build(tokenizer, List.of("person"), Map.of(), words("ALICE", "Zed"));

    assertArrayEquals(new long[] {1, 3, 6, 1, 4, 7, 2, 2, 5, 11, 0}, prompt.ids());
  }

  @Test
  void aLabelIsTokenizedAsGiven() {
    var prompt = Prompt.build(tokenizer, List.of("Person"), Map.of(), words("alice", "bob"));

    assertArrayEquals(new long[] {1, 3, 6, 1, 4, 0, 2, 2, 5, 11, 13}, prompt.ids());
  }

  @Test
  void aWordThatMakesNoTokensSharesThePositionOfTheNextWord() {
    var prompt = Prompt.build(tokenizer, List.of("person"), Map.of(), words("alice", "~", "bob"));

    assertArrayEquals(new long[] {1, 3, 6, 1, 4, 7, 2, 2, 5, 11, 13}, prompt.ids());
    assertArrayEquals(new int[] {9, 10, 10}, prompt.wordPositions());
  }

  @Test
  void aLastWordThatMakesNoTokensSharesThePositionOfTheLastToken() {
    var prompt = Prompt.build(tokenizer, List.of("person"), Map.of(), words("alice", "~"));

    assertArrayEquals(new int[] {9, 9}, prompt.wordPositions());
  }

  @Test
  void aLabelWithADescriptionIsListedInTheEntitiesPieceInLabelOrder() {
    var descriptions = new LinkedHashMap<String, String>();
    descriptions.put("email", "alice met");
    descriptions.put("person", "bob");

    var prompt =
        Prompt.build(
            tokenizer, List.of("person", "email", "Other"), descriptions, words("alice", "bob"));

    assertArrayEquals(
        new long[] {1, 3, 6, 0, 0, 13, 0, 0, 11, 12, 1, 4, 7, 4, 14, 4, 0, 2, 2, 5, 11, 13},
        prompt.ids());
    assertArrayEquals(new int[] {11, 13, 15}, prompt.labelPositions());
    assertArrayEquals(new int[] {20, 21}, prompt.wordPositions());
  }

  @Test
  void aLabelWithoutADescriptionLeavesTheEntitiesPieceAlone() {
    var prompt =
        Prompt.build(tokenizer, List.of("person", "email"), Map.of("email", "bob"), words("alice"));

    assertArrayEquals(new long[] {1, 3, 6, 0, 0, 13, 1, 4, 7, 4, 14, 2, 2, 5, 11}, prompt.ids());
    assertArrayEquals(new int[] {7, 9}, prompt.labelPositions());
  }
}
