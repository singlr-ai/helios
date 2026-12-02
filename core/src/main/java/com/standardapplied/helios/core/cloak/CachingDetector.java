/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import com.standardapplied.helios.core.common.Validate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/**
 * Remembers what a slow {@link Detector} found in each text, so a text scanned once is not scanned
 * again. A {@link Cloak} scans the whole history on every call; in front of a model-backed detector
 * this makes each turn cost only its new messages.
 *
 * <p>It keeps the texts it has seen, least recently used first out, up to a bound on their total
 * length, and so holds sensitive text in memory for as long as it lives. A text longer than the
 * bound is scanned every time. Safe to call from several threads at once; two threads that ask
 * about the same new text may both scan it. What the detector throws is not remembered.
 */
public final class CachingDetector implements Detector {

  private final Detector detector;
  private final long maxCharacters;
  private final LinkedHashMap<String, List<Detection>> found = new LinkedHashMap<>(16, 0.75f, true);
  private long characters;

  /**
   * Creates a cache in front of {@code detector}.
   *
   * @param detector the detector whose findings are remembered; non-null
   * @param maxCharacters the most characters of text to keep, in total; at least 1
   * @throws NullPointerException if {@code detector} is null
   * @throws IllegalArgumentException if {@code maxCharacters} is less than 1
   */
  public CachingDetector(Detector detector, int maxCharacters) {
    this.detector = Objects.requireNonNull(detector, "detector must not be null");
    this.maxCharacters = Validate.positive("maxCharacters", maxCharacters);
  }

  @Override
  public List<Detection> detect(String text) {
    var remembered = remembered(text);
    if (remembered != null) {
      return remembered;
    }
    var detections = List.copyOf(detector.detect(text));
    remember(text, detections);
    return detections;
  }

  private synchronized List<Detection> remembered(String text) {
    return found.get(text);
  }

  private synchronized void remember(String text, List<Detection> detections) {
    if (text.length() > maxCharacters || found.put(text, detections) != null) {
      return;
    }
    characters += text.length();
    var eldest = found.entrySet().iterator();
    while (characters > maxCharacters) {
      characters -= eldest.next().getKey().length();
      eldest.remove();
    }
  }
}
