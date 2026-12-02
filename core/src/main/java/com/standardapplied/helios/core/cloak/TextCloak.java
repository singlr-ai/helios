/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Cloaks the texts of one message: pools what the detectors and the literal-placeholder rule find,
 * adds every other place a value found so far in the request stands, in this text or an earlier
 * one, merges overlapping detections into spans and swaps each span for its placeholder.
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
    var found = merged(pool(text));
    var known = new LinkedHashMap<>(vault.labelsByValue());
    found.forEach(
        span -> known.putIfAbsent(text.substring(span.start(), span.end()), span.label()));
    found.addAll(KnownValues.in(text, known));
    return found.isEmpty() ? text : replace(text, merged(found));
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

  private static List<Detection> merged(List<Detection> detections) {
    detections.sort(BY_START_THEN_LONGEST);
    var spans = new ArrayList<Detection>();
    var index = 0;
    while (index < detections.size()) {
      var first = detections.get(index);
      var end = first.end();
      index++;
      while (index < detections.size() && detections.get(index).start() < end) {
        end = Math.max(end, detections.get(index).end());
        index++;
      }
      spans.add(new Detection(first.start(), end, first.label()));
    }
    return spans;
  }

  private String replace(String text, List<Detection> spans) {
    var out = new StringBuilder(text.length());
    var copiedTo = 0;
    for (var span : spans) {
      out.append(text, copiedTo, span.start());
      out.append(vault.placeholderFor(text.substring(span.start(), span.end()), span.label()));
      copiedTo = span.end();
    }
    return out.append(text, copiedTo, text.length()).toString();
  }
}
