/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Restores the values behind the placeholders in one channel of streamed text. It holds back the
 * tail that could still grow into a placeholder, so a placeholder split across fragments at any
 * character is restored in one piece; what it releases over a whole stream equals restoring the
 * stream in one piece.
 */
final class PlaceholderRestorer {

  private static final Pattern GROWING_TAIL = Pattern.compile("\\[[A-Z0-9_]{0,42}");

  private final Map<String, String> valuesByPlaceholder;
  private final UnaryOperator<String> encode;
  private String held = "";

  PlaceholderRestorer(Map<String, String> valuesByPlaceholder, UnaryOperator<String> encode) {
    this.valuesByPlaceholder = Map.copyOf(valuesByPlaceholder);
    this.encode = Objects.requireNonNull(encode, "encode must not be null");
  }

  String accept(String fragment) {
    var text = held + fragment;
    var cut = growingTailStart(text);
    held = text.substring(cut);
    return restore(text.substring(0, cut));
  }

  String flush() {
    var rest = held;
    held = "";
    return rest;
  }

  String restore(String text) {
    var matcher = PlaceholderGrammar.PLACEHOLDER.matcher(text);
    if (!matcher.find()) {
      return text;
    }
    return matcher.replaceAll(match -> Matcher.quoteReplacement(replacement(match.group())));
  }

  private String replacement(String placeholder) {
    var value = valuesByPlaceholder.get(placeholder);
    return value == null ? placeholder : encode.apply(value);
  }

  private static int growingTailStart(String text) {
    var open = text.lastIndexOf('[');
    if (open >= 0 && GROWING_TAIL.matcher(text).region(open, text.length()).matches()) {
      return open;
    }
    return text.length();
  }
}
