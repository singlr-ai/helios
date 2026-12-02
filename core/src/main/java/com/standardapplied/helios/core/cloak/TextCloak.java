/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Cloaks the texts of one message: pools what the detectors and the literal-placeholder rule find,
 * merges overlapping detections into spans and swaps each span for its placeholder.
 */
final class TextCloak implements UnaryOperator<String> {

  private static final String LITERAL = "LITERAL";

  private static final Comparator<Detection> BY_START_THEN_LONGEST =
      Comparator.comparingInt(Detection::start)
          .thenComparing(Comparator.comparingInt(Detection::end).reversed());

  private final List<Detector> detectors;
  private final Vault vault;
  private final int messageIndex;

  TextCloak(List<Detector> detectors, Vault vault, int messageIndex) {
    this.detectors = detectors;
    this.vault = vault;
    this.messageIndex = messageIndex;
  }

  @Override
  public String apply(String text) {
    if (text.isEmpty()) {
      return text;
    }
    var detections = pool(text);
    if (detections.isEmpty()) {
      return text;
    }
    detections.sort(BY_START_THEN_LONGEST);
    return replace(text, detections);
  }

  private List<Detection> pool(String text) {
    var pooled = new ArrayList<Detection>();
    for (var detector : detectors) {
      pooled.addAll(detect(detector, text));
    }
    var literals = PlaceholderGrammar.PLACEHOLDER.matcher(text);
    while (literals.find()) {
      pooled.add(new Detection(literals.start(), literals.end(), LITERAL));
    }
    return pooled;
  }

  private List<Detection> detect(Detector detector, String text) {
    List<Detection> found;
    try {
      found = detector.detect(text);
    } catch (RuntimeException e) {
      throw failure(detector, "threw", e);
    }
    if (found == null) {
      throw failure(detector, "returned null", null);
    }
    for (var detection : found) {
      if (detection == null || detection.end() > text.length()) {
        throw failure(detector, "returned a null or out-of-range detection", null);
      }
    }
    return found;
  }

  private CloakException failure(Detector detector, String what, RuntimeException cause) {
    var message =
        "detector %s %s on message %d; the request was not sent"
            .formatted(detector.getClass().getName(), what, messageIndex);
    return cause == null ? new CloakException(message) : new CloakException(message, cause);
  }

  private String replace(String text, List<Detection> sorted) {
    var out = new StringBuilder(text.length());
    var copiedTo = 0;
    var index = 0;
    while (index < sorted.size()) {
      var first = sorted.get(index);
      var end = first.end();
      index++;
      while (index < sorted.size() && sorted.get(index).start() < end) {
        end = Math.max(end, sorted.get(index).end());
        index++;
      }
      out.append(text, copiedTo, first.start());
      out.append(vault.placeholderFor(text.substring(first.start(), end), first.label()));
      copiedTo = end;
    }
    return out.append(text, copiedTo, text.length()).toString();
  }
}
