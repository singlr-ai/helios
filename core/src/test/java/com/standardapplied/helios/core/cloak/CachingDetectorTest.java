/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CachingDetectorTest {

  /** Reports the whole text as one value and records every text it was asked about. */
  private static final class Counting implements Detector {
    final List<String> scanned = new ArrayList<>();

    @Override
    public List<Detection> detect(String text) {
      scanned.add(text);
      return List.of(new Detection(0, text.length(), "TEXT"));
    }
  }

  @Test
  void aTextIsScannedOnceAndItsDetectionsAreRemembered() {
    var counting = new Counting();
    var caching = new CachingDetector(counting, 100);

    var first = caching.detect("abc");
    var second = caching.detect("abc");

    assertEquals(List.of(new Detection(0, 3, "TEXT")), first);
    assertSame(first, second);
    assertEquals(List.of("abc"), counting.scanned);
  }

  @Test
  void theLeastRecentlyUsedTextsAreForgottenOnceTheBoundIsPassed() {
    var counting = new Counting();
    var caching = new CachingDetector(counting, 6);
    caching.detect("aaa");
    caching.detect("bbb");
    caching.detect("aaa");

    caching.detect("cc");
    caching.detect("aaa");
    caching.detect("bbb");

    assertEquals(List.of("aaa", "bbb", "cc", "bbb"), counting.scanned);
  }

  @Test
  void aTextLongerThanTheBoundIsScannedEveryTimeAndForgetsNothing() {
    var counting = new Counting();
    var caching = new CachingDetector(counting, 3);
    caching.detect("abc");

    caching.detect("abcd");
    caching.detect("abcd");
    caching.detect("abc");

    assertEquals(List.of("abc", "abcd", "abcd"), counting.scanned);
  }

  @Test
  void aTextTwoCallersScannedAtOnceIsKeptAndCountedOnce() {
    var scans = new int[1];
    var caching = new CachingDetector[1];
    caching[0] =
        new CachingDetector(
            text -> {
              if (scans[0]++ == 0) {
                caching[0].detect(text);
              }
              return List.of();
            },
            3);

    caching[0].detect("abc");
    caching[0].detect("abc");

    assertEquals(2, scans[0]);
  }

  @Test
  void whatTheDetectorThrowsIsNotRemembered() {
    var failure = new IllegalStateException("down");
    var calls = new int[1];
    var caching =
        new CachingDetector(
            text -> {
              if (calls[0]++ == 0) {
                throw failure;
              }
              return List.of();
            },
            10);

    assertSame(failure, assertThrows(IllegalStateException.class, () -> caching.detect("abc")));
    assertEquals(List.of(), caching.detect("abc"));
    assertEquals(2, calls[0]);
  }

  @Test
  void theDetectorAndAPositiveBoundAreRequired() {
    assertEquals(
        "detector must not be null",
        assertThrows(NullPointerException.class, () -> new CachingDetector(null, 1)).getMessage());
    assertThrows(IllegalArgumentException.class, () -> new CachingDetector(text -> List.of(), 0));
  }
}
