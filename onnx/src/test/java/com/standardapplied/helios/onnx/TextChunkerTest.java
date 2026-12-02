/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.standardapplied.helios.onnx.TextChunker.Window;
import com.standardapplied.helios.onnx.WordSplitter.Word;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TextChunkerTest {

  private static List<Word> words(int count) {
    return IntStream.range(0, count).mapToObj(i -> new Word("w", i * 2, i * 2 + 1)).toList();
  }

  @Test
  void aThousandWordsMakeThreeWindowsThatOverlapBySixtyFourWords() {
    var windows = TextChunker.windows(words(1000));

    assertEquals(
        List.of(new Window(0, 767), new Window(640, 1407), new Window(1280, 1999)), windows);
  }

  @Test
  void aWindowEndingExactlyWithTheLastWordIsTheLast() {
    var windows = TextChunker.windows(words(704));

    assertEquals(List.of(new Window(0, 767), new Window(640, 1407)), windows);
  }

  @Test
  void oneWordPastThatNeedsAThirdWindow() {
    var windows = TextChunker.windows(words(705));

    assertEquals(
        List.of(new Window(0, 767), new Window(640, 1407), new Window(1280, 1409)), windows);
  }

  @Test
  void aTextOfExactlyTheLimitIsOneWindow() {
    assertEquals(List.of(new Window(0, 767)), TextChunker.windows(words(384)));
  }
}
