/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Builds the pattern of an identifier recognised by the cue phrase before it. The cue, the filler
 * words and the separators are matched going forward, never by look-behind, so a scan stays linear;
 * the identifier is capture group 1.
 */
final class CuedIdentifier {

  static final String IDENTIFIER =
      "[A-Za-z0-9](?:[A-Za-z0-9]|[\\-/.:](?=[A-Za-z0-9])|(?<=\\d) (?=\\d)){3,29}+"
          + "(?![A-Za-z0-9])";
  static final String SECRET_TOKEN = "[^\\s\"'`(\\[<]\\S{4,78}[^\\s.,;:)\"'`\\]>]";
  static final int MAX_CUE_LENGTH = 40;

  private static final String CUE_START = "(?<![\\p{L}\\p{N}])";
  private static final String SEPARATOR = "[\\s:#.=\\-\"'`]{0,4}+";
  private static final String FILLER =
      SEPARATOR + "(?:no|number|num|id|is|of|report|ref|reference|code)\\b\\.?+";
  private static final String AFTER_CUE =
      "\\b(?:" + FILLER + "(?:" + FILLER + "(?:" + FILLER + ")?)?)?" + SEPARATOR;
  private static final String WORD_GAP = "[\\s_.\\-]{1,2}";
  private static final String IDENTIFIER_START = "(?<=[\\s:#.=\\-\"'`])";

  private CuedIdentifier() {}

  static Pattern pattern(List<String> cues, String token) {
    var alternatives = cues.stream().map(CuedIdentifier::cue).toList();
    return Pattern.compile(
        CUE_START
            + "(?:"
            + String.join("|", alternatives)
            + ")"
            + AFTER_CUE
            + IDENTIFIER_START
            + "("
            + token
            + ")",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
  }

  static boolean hasDigit(String text) {
    return text.chars().anyMatch(Character::isDigit);
  }

  private static String cue(String text) {
    var regex = new StringBuilder();
    for (var character : text.strip().toCharArray()) {
      regex.append(
          switch (character) {
            case ' ' -> WORD_GAP;
            case '\'' -> "['’]";
            default -> Character.isLetterOrDigit(character) ? "" + character : "\\" + character;
          });
    }
    return regex.toString();
  }
}
