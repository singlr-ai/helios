/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DatePatternTest {

  private static List<String> found(String text) {
    var builder = PatternDetector.newBuilder();
    for (var pattern : StandardPattern.values()) {
      builder.withStandardPattern(pattern);
    }
    return builder.build().detect(text).stream()
        .map(d -> d.label() + "=" + text.substring(d.start(), d.end()))
        .toList();
  }

  private static void assertFinds(String label, String value, String text) {
    assertEquals(List.of(label + "=" + value), found(text));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "03/14/1987",
        "3/4/87",
        "14.03.1987",
        "1987-03-14",
        "03-14-1987",
        "19870314",
        "31/12/2020"
      })
  void numericDatesAreFound(String date) {
    assertFinds("DATE", date, "born " + date + " in town");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "1850-03-14",
        "2150-03-14",
        "1987-00-14",
        "1987-03-00",
        "1987-03-32",
        "03/14/2150",
        "05/00/2020",
        "05/32/2020",
        "32/05/2020",
        "18500314",
        "19870014",
        "19870300",
        "19870332",
        "13/13/2020",
        "00/05/2020",
        "1987-13-14",
        "3/4/1850",
        "19871314",
        "20230231",
        "10.1.2.2024",
        "12/05/2020/7",
        "1987",
        "March"
      })
  void implausibleNumericDatesAreIgnored(String text) {
    assertEquals(List.of(), found("see " + text + " here"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "March 14, 1987",
        "14 March 1987",
        "Mar 14, 1987",
        "Mar. 14 1987",
        "14th of March 1987",
        "MARCH 14, 1987",
        "march 14, 1987",
        "14 de marzo de 1987",
        "14 de Marzo",
        "marzo de 1987",
        "August 2026",
        "May 5",
        "Sept 3, 2019"
      })
  void dateWordsAreFound(String date) {
    assertFinds("DATE", date, "on " + date + ".");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "March 32, 1987",
        "March 0, 1987",
        "may 2026 is",
        "I may 5 times",
        "Marketing 5",
        "Mar"
      })
  void notDatesAreIgnored(String text) {
    assertEquals(List.of(), found("x " + text));
  }

  @Test
  void aMonthAloneOrABareYearIsNotADate() {
    assertEquals(List.of(), found("In 1987 the March was long, said enero."));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"https://portal.example.com/a?b=c&d=e", "http://x.io/p", "www.example.org/page"})
  void urlsAreFoundWithoutTrailingPunctuation(String url) {
    assertFinds("URL", url, "see " + url + ").");
  }

  @Test
  void aUrlInsideAnEmailIsNotSeparatelyFound() {
    assertEquals(List.of("EMAIL=a@www.example.org"), found("a@www.example.org"));
  }

  @Test
  void anEinIsFound() {
    assertFinds("TAX_ID", "12-3456789", "EIN holder 12-3456789 filed");
  }

  @ParameterizedTest
  @ValueSource(strings = {"1-23456789", "123-4567890", "12-345678", "12-34567890", "x12-3456789"})
  void notEinsAreIgnored(String text) {
    assertEquals(List.of(), found("see " + text + " ok"));
  }

  @Test
  void standardLeavesDatesToTheCaller() {
    assertEquals(List.of(), PatternDetector.standard().detect("born 03/14/1987"));
  }
}
