/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.core.cloak.PatternDetector;
import com.standardapplied.helios.core.cloak.StandardPattern;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Deterministic patterns beyond the standard ones: dates, URLs, tax identifiers and identifiers
 * that follow a cue such as "MRN" or "docket". Built only on the public {@link PatternDetector}
 * builder so that the patterns that prove their worth can move into the product unchanged.
 */
final class ExtendedPatterns {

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

  private static final String SEPARATOR = "[\\s:#.=\\-\"'`]{0,4}";
  private static final String FILLER = SEPARATOR + "(?:no|number|num|id|is|of)\\b\\.?";
  private static final String AFTER_CUE =
      "\\b(?:" + FILLER + "(?:" + FILLER + "(?:" + FILLER + ")?)?)?" + SEPARATOR;
  private static final String INNER_JOINT = "[\\-/.](?=[A-Za-z0-9])|(?<=\\d) (?=\\d)";
  private static final String IDENTIFIER =
      "[A-Za-z0-9](?:[A-Za-z0-9]|" + INNER_JOINT + "){3,29}+(?![A-Za-z0-9])";
  private static final String SECRET_TOKEN = "[^\\s\"'`(\\[<]\\S{4,78}[^\\s.,;:)\"'`\\]>]";

  private static final Map<String, List<String>> CUES =
      Map.of(
          "MEDICAL_RECORD_NUMBER",
          List.of(
              "mrn",
              "medical\\s{1,2}record",
              "patient\\s{1,2}id",
              "chart",
              "encounter",
              "visit",
              "accession"),
          "HEALTH_PLAN_ID",
          List.of(
              "member",
              "subscriber",
              "policy",
              "group",
              "beneficiary",
              "plan\\s{1,2}id",
              "insurance\\s{1,2}id",
              "medicare\\s{1,2}id",
              "medicaid\\s{1,2}id",
              "mbi"),
          "CASE_NUMBER",
          List.of(
              "case",
              "docket",
              "claim",
              "matter",
              "file",
              "cause",
              "civil\\s{1,2}action",
              "index",
              "incident",
              "authorization",
              "auth",
              "reference",
              "ref"),
          "LICENSE_NUMBER",
          List.of(
              "licen[cs]e",
              "npi",
              "dea",
              "bar",
              "commission",
              "certificate",
              "passport",
              "driver[’']?s\\s{1,2}licen[cs]e",
              "dl",
              "registration"),
          "ACCOUNT_NUMBER",
          List.of("account", "acct", "iban"),
          "TAX_ID",
          List.of("ein", "tin", "tax\\s{1,2}id", "vat"),
          "DEVICE_ID",
          List.of("serial", "s/n", "vin", "plate", "imei", "device\\s{1,2}id", "lot"));

  private static final List<String> SECRET_CUES =
      List.of("password", "passwd", "pwd", "api\\s{0,2}key", "token", "secret", "bearer");

  private ExtendedPatterns() {}

  /**
   * A builder holding the standard patterns and every extended pattern, so that more patterns or
   * known values can be added.
   *
   * @return the builder
   */
  static PatternDetector.Builder builder() {
    var builder = PatternDetector.newBuilder();
    for (var pattern : StandardPattern.values()) {
      builder.withStandardPattern(pattern);
    }
    addDates(builder);
    builder.withPattern("URL", url(), url -> true);
    builder.withPattern(
        "TAX_ID", Pattern.compile("(?<![\\p{L}\\p{N}\\-])\\d{2}-\\d{7}(?![\\p{L}\\p{N}]|-\\d)"));
    CUES.forEach(
        (label, cues) ->
            builder.withPattern(label, cued(cues, IDENTIFIER), ExtendedPatterns::hasDigit));
    builder.withPattern("SECRET", cued(SECRET_CUES, SECRET_TOKEN));
    return builder;
  }

  /**
   * The standard patterns and every extended pattern.
   *
   * @return the detector
   */
  static PatternDetector detector() {
    return builder().build();
  }

  private static void addDates(PatternDetector.Builder builder) {
    var numeric =
        List.of(
            "\\d{1,2}/\\d{1,2}/(?:\\d{4}|\\d{2})",
            "\\d{1,2}-\\d{1,2}-\\d{4}", "\\d{4}-\\d{2}-\\d{2}", "\\d{1,2}\\.\\d{1,2}\\.\\d{4}");
    numeric.forEach(
        shape -> builder.withPattern("DATE", bounded(shape), ExtendedPatterns::isNumericDate));
    builder.withPattern("DATE", bounded("\\d{8}"), ExtendedPatterns::isCompactDate);
    var named =
        List.of(
            ENGLISH_MONTH + "\\s{1,2}" + DAY + "(?:,?\\s{1,2}" + YEAR + ")?",
            DAY + "\\s{1,2}(?:of\\s{1,2})?" + ENGLISH_MONTH + "(?:,?\\s{1,2}" + YEAR + ")?",
            AFTER_DAY_ENGLISH + ENGLISH_MONTH + ",?\\s{1,2}" + YEAR,
            DAY + "\\s{1,2}de\\s{1,2}" + SPANISH_MONTH + "(?:\\s{1,2}de\\s{1,2}" + YEAR + ")?",
            AFTER_DAY_SPANISH + SPANISH_MONTH + "\\s{1,2}de\\s{1,2}" + YEAR);
    named.forEach(
        shape ->
            builder.withPattern(
                "DATE",
                Pattern.compile(
                    BEFORE_DATE + shape + AFTER_DATE,
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
                ExtendedPatterns::hasValidDays));
  }

  private static Pattern bounded(String shape) {
    return Pattern.compile(BEFORE_DATE + shape + AFTER_DATE);
  }

  private static Pattern url() {
    return Pattern.compile(
        "(?<![\\p{L}\\p{N}@.])(?:https?://|www\\.)[^\\s<>\"']{1,500}(?<![.,;:!?)\\]}])",
        Pattern.CASE_INSENSITIVE);
  }

  private static Pattern cued(List<String> cues, String token) {
    return Pattern.compile(
        "(?<=[\\s:#.=\\-\"'`])(?=\\S)(?<=\\b(?:"
            + String.join("|", cues)
            + ")"
            + AFTER_CUE
            + ")"
            + token,
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
  }

  private static boolean hasDigit(String text) {
    return text.chars().anyMatch(Character::isDigit);
  }

  private static List<Integer> numbers(String text) {
    return Pattern.compile("\\d+")
        .matcher(text)
        .results()
        .map(result -> Integer.parseInt(result.group()))
        .toList();
  }

  private static boolean isNumericDate(String text) {
    var parts = numbers(text);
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
    var days = Pattern.compile("(?<!\\d)\\d{1,2}(?!\\d)").matcher(text).results();
    return days.map(result -> Integer.parseInt(result.group()))
        .allMatch(day -> day >= 1 && day <= 31);
  }
}
