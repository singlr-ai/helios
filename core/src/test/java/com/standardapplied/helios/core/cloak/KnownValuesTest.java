/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class KnownValuesTest {

  @Test
  void everyStandAloneOccurrenceOfEachValueIsFoundUnderItsLabel() {
    var known = new LinkedHashMap<String, String>();
    known.put("Acme", "PARTY");
    known.put("a@x.io", "EMAIL");

    assertEquals(
        List.of(
            new Detection(0, 4, "PARTY"),
            new Detection(20, 24, "PARTY"),
            new Detection(5, 11, "EMAIL")),
        KnownValues.in("Acme a@x.io Acmes x-Acme", known));
  }

  @Test
  void aValueEdgedWithPunctuationIsNeverPartOfALongerWord() {
    assertEquals(
        List.of(
            new Detection(1, 5, "CODE"),
            new Detection(7, 11, "CODE"),
            new Detection(14, 18, "CODE")),
        KnownValues.in("x(US)1 (US)\u00e9 A(US)", Map.of("(US)", "CODE")));
  }

  @Test
  void aValueBesideAnAccentedLetterOrADigitIsPartOfALongerWord() {
    assertEquals(
        List.of(new Detection(12, 16, "PARTY")),
        KnownValues.in("\u00e9Acme Acme1 Acme", Map.of("Acme", "PARTY")));
  }

  @Test
  void aLetterOutsideTheBasicPlaneGluesLikeAnyOther() {
    assertEquals(List.of(), KnownValues.in("𝐀Acme Acme𝐀", Map.of("Acme", "PARTY")));
  }

  @Test
  void aValueShorterThanFourCharactersIsNotLookedFor() {
    assertEquals(List.of(), KnownValues.in("Bob and Bob", Map.of("Bob", "NAME")));
  }

  @Test
  void overlappingOccurrencesOfAValueAreEachReported() {
    assertEquals(
        List.of(new Detection(0, 4, "CODE"), new Detection(2, 6, "CODE")),
        KnownValues.in("-=-=-=", Map.of("-=-=", "CODE")));
  }
}
