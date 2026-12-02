/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Splits text into the words GLiNER reads, as the reference does: a URL, an e-mail address, an @
 * handle, a run of letters, digits and marks joined by single hyphens or underscores, or any other
 * single character that is not white space. White space is Python's, which also counts the
 * separators U+001C to U+001F and U+0085.
 */
final class WordSplitter {

  /**
   * One word: its text and where it stands in the text it was split from.
   *
   * @param text the characters of the word
   * @param start index of the first character
   * @param end index after the last character
   */
  record Word(String text, int start, int end) {}

  private static final String NON_SPACE = "[^\\s\\x1c-\\x1f\\x85]";
  private static final String LETTER = "[\\p{L}\\p{N}_\\p{M}\\u200c\\u200d]";
  private static final int FLAGS =
      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS;

  private static final Pattern WORD =
      Pattern.compile(
          "(?:https?://|www\\.)"
              + NON_SPACE
              + "++"
              + "|[a-z0-9._%+-]{1,64}@[a-z0-9.-]{1,255}\\.[a-z]{2,}"
              + "|@[a-z0-9_]++"
              + "|"
              + LETTER
              + "++(?:[-_]"
              + LETTER
              + "++)*+"
              + "|"
              + NON_SPACE,
          FLAGS);

  private WordSplitter() {}

  /**
   * The words of {@code text}, in order.
   *
   * @param text any text
   * @return its words, each with the range it occupies in {@code text}
   */
  static List<Word> split(String text) {
    var words = new ArrayList<Word>();
    var matcher = WORD.matcher(text);
    while (matcher.find()) {
      words.add(new Word(matcher.group(), matcher.start(), matcher.end()));
    }
    return words;
  }

  /**
   * The words the model reads for {@code text}: those of the text with a full stop added unless it
   * ends in one, {@code !} or {@code ?}, no word reaching past the end of {@code text}, and at most
   * {@code maxWords} of them.
   *
   * @param text the text, possibly empty
   * @param maxWords the most words to keep
   * @return the words, each with the range it occupies in {@code text}
   */
  static List<Word> forModel(String text, int maxWords) {
    var words = new ArrayList<Word>();
    for (var word : split(terminated(text))) {
      if (words.size() == maxWords) {
        break;
      }
      words.add(new Word(word.text(), word.start(), Math.min(word.end(), text.length())));
    }
    return words;
  }

  private static String terminated(String text) {
    var ends = text.endsWith(".") || text.endsWith("!") || text.endsWith("?");
    return ends ? text : text + ".";
  }
}
