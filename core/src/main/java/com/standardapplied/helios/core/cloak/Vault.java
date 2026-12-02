/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Issues the placeholders of one request: the first time a value is seen it gets the next number of
 * its label, and every later sighting of the same value gets the same placeholder.
 */
final class Vault {

  /** A placeholder: {@code [LABEL_n]}, the label upper-case words, n a positive number. */
  static final Pattern PLACEHOLDER =
      Pattern.compile("\\[[A-Z]++(?:_[A-Z]++)*+_[1-9][0-9]{0,8}+\\]");

  private final Map<String, String> placeholdersByValue = new HashMap<>();
  private final Map<String, String> valuesByPlaceholder = new LinkedHashMap<>();
  private final Map<String, Integer> countsByLabel = new LinkedHashMap<>();

  String placeholderFor(String value, String label) {
    return placeholdersByValue.computeIfAbsent(value, v -> issue(v, label));
  }

  Map<String, String> valuesByPlaceholder() {
    return Collections.unmodifiableMap(new LinkedHashMap<>(valuesByPlaceholder));
  }

  Map<String, Integer> countsByLabel() {
    return Collections.unmodifiableMap(new LinkedHashMap<>(countsByLabel));
  }

  private String issue(String value, String label) {
    var placeholder = "[" + label + "_" + countsByLabel.merge(label, 1, Integer::sum) + "]";
    valuesByPlaceholder.put(placeholder, value);
    return placeholder;
  }
}
