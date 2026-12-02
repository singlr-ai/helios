/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * The shapes of {@link StandardPattern#DATE}: numeric and written-out dates in English and Spanish,
 * each with the check that rejects an impossible month or day.
 */
final class DateShapes {

  private static final String BEFORE_DATE = "(?<![\\p{L}\\p{N}/])(?<!\\d[.\\-])";
  private static final String AFTER_DATE = "(?![\\p{L}\\p{N}/])(?![.\\-]\\d)";
  private static final String YEAR = "(?:1[89]\\d{2}|20\\d{2})";
  private static final String DAY = "\\d{1,2}(?:st|nd|rd|th)?";
  private static final String AFTER_DAY_ENGLISH = "(?<!\\d(?:st|nd|rd|th)?\\s{1,2}(?:of\\s{1,2})?)";
  private static final String AFTER_DAY_SPANISH = "(?<!\\d\\s{1,2}de\\s{1,2})";
  private static final String ENGLISH_MONTH =
      "(?:(?-i:May|MAY)|(?:January|February|March|April|June|July|August|September|October"
          + "|November|December|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sept|Sep|Oct|Nov|Dec)\\.?)";
  private static final String SPANISH_MONTH =
      "(?:enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre"
          + "|noviembre|diciembre)";
  private static final Pattern NUMBER = Pattern.compile("\\d+");
  private static final Pattern DAY_NUMBER = Pattern.compile("(?<!\\d)\\d{1,2}(?!\\d)");

  private DateShapes() {}

  static List<StandardPattern.Shape> all() {
    var shapes = new ArrayList<StandardPattern.Shape>();
    for (var numeric :
        List.of(
            "\\d{1,2}/\\d{1,2}/(?:\\d{4}|\\d{2})",
            "\\d{1,2}-\\d{1,2}-\\d{4}", "\\d{4}-\\d{2}-\\d{2}", "\\d{1,2}\\.\\d{1,2}\\.\\d{4}")) {
      shapes.add(shape(bounded(numeric, 0), DateShapes::isNumericDate));
    }
    shapes.add(shape(bounded("\\d{8}", 0), DateShapes::isCompactDate));
    for (var named :
        List.of(
            ENGLISH_MONTH + "\\s{1,2}" + DAY + "(?:,?\\s{1,2}" + YEAR + ")?",
            DAY + "\\s{1,2}(?:of\\s{1,2})?" + ENGLISH_MONTH + "(?:,?\\s{1,2}" + YEAR + ")?",
            AFTER_DAY_ENGLISH + ENGLISH_MONTH + ",?\\s{1,2}" + YEAR,
            DAY + "\\s{1,2}de\\s{1,2}" + SPANISH_MONTH + "(?:\\s{1,2}de\\s{1,2}" + YEAR + ")?",
            AFTER_DAY_SPANISH + SPANISH_MONTH + "\\s{1,2}de\\s{1,2}" + YEAR)) {
      shapes.add(
          shape(
              bounded(named, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
              DateShapes::hasValidDays));
    }
    return List.copyOf(shapes);
  }

  private static StandardPattern.Shape shape(Pattern pattern, Predicate<String> accepts) {
    return new StandardPattern.Shape(pattern, accepts);
  }

  private static Pattern bounded(String shape, int flags) {
    return Pattern.compile(BEFORE_DATE + shape + AFTER_DATE, flags);
  }

  private static boolean isNumericDate(String text) {
    var parts = NUMBER.matcher(text).results().map(r -> Integer.parseInt(r.group())).toList();
    var first = parts.get(0);
    var second = parts.get(1);
    var third = parts.get(2);
    if (first > 31) {
      return isYear(first) && isMonthDay(second, third);
    }
    var yearOk = third <= 99 || isYear(third);
    return yearOk && (isMonthDay(first, second) || isMonthDay(second, first));
  }

  private static boolean isYear(int year) {
    return year >= 1900 && year <= 2099;
  }

  private static boolean isMonthDay(int month, int day) {
    return month >= 1 && month <= 12 && day >= 1 && day <= 31;
  }

  private static boolean isCompactDate(String text) {
    var year = Integer.parseInt(text.substring(0, 4));
    if (!isYear(year)) {
      return false;
    }
    var month = Integer.parseInt(text.substring(4, 6));
    var day = Integer.parseInt(text.substring(6));
    return month >= 1
        && month <= 12
        && day >= 1
        && day <= YearMonth.of(year, month).lengthOfMonth();
  }

  private static boolean hasValidDays(String text) {
    return DAY_NUMBER
        .matcher(text)
        .results()
        .map(result -> Integer.parseInt(result.group()))
        .allMatch(day -> day >= 1 && day <= 31);
  }
}
