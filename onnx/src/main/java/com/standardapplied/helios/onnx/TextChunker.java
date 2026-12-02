/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.onnx.WordSplitter.Word;
import java.util.ArrayList;
import java.util.List;

/**
 * Cuts a text of more words than the model reads at once into overlapping windows of whole words:
 * {@value #MAX_WORDS} words each, every window starting {@value #STEP} words after the one before.
 */
final class TextChunker {

  /** The most words the model reads in one call. */
  static final int MAX_WORDS = 384;

  private static final int OVERLAP = 64;
  private static final int STEP = MAX_WORDS - OVERLAP;

  private TextChunker() {}

  /**
   * The character range of each window over {@code words}.
   *
   * @param words the words of a text, at least one
   * @return the ranges, first window first; the last window ends with the last word
   */
  static List<Window> windows(List<Word> words) {
    var windows = new ArrayList<Window>();
    var first = 0;
    int last;
    do {
      last = Math.min(first + MAX_WORDS, words.size());
      windows.add(new Window(words.get(first).start(), words.get(last - 1).end()));
      first += STEP;
    } while (last < words.size());
    return windows;
  }

  /**
   * One window of a text.
   *
   * @param start index of its first character
   * @param end index after its last character
   */
  record Window(int start, int end) {}
}
