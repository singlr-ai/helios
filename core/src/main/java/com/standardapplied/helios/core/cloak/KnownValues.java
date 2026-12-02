/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Finds where values already known to be sensitive stand in a text: each exact occurrence of a
 * value of at least {@value #MIN_LENGTH} characters that is not part of a longer word or number. A
 * shorter value is left to the detectors, since a pair of letters stands in too many places.
 */
final class KnownValues {

  static final int MIN_LENGTH = 4;

  private KnownValues() {}

  static List<Detection> in(String text, Map<String, String> labelsByValue) {
    var found = new ArrayList<Detection>();
    labelsByValue.forEach(
        (value, label) -> {
          if (value.length() >= MIN_LENGTH) {
            collect(text, value, label, found);
          }
        });
    return found;
  }

  private static void collect(String text, String value, String label, List<Detection> found) {
    var start = text.indexOf(value);
    while (start >= 0) {
      var end = start + value.length();
      if (standsAlone(text, start, end)) {
        found.add(new Detection(start, end, label));
      }
      start = text.indexOf(value, start + 1);
    }
  }

  private static boolean standsAlone(String text, int start, int end) {
    var gluedBefore =
        start > 0
            && Character.isLetterOrDigit(text.codePointBefore(start))
            && Character.isLetterOrDigit(text.codePointAt(start));
    var gluedAfter =
        end < text.length()
            && Character.isLetterOrDigit(text.codePointAt(end))
            && Character.isLetterOrDigit(text.codePointBefore(end));
    return !gluedBefore && !gluedAfter;
  }
}
