/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import java.util.List;

/**
 * One labelled evaluation document: its header fields, its plain text and the gold spans in it.
 *
 * @param id the document id
 * @param kind the kind of document
 * @param language the language code
 * @param difficulty easy, medium or hard
 * @param text the document with its markers stripped
 * @param spans the sensitive values, in order, by UTF-16 offset into {@code text}
 */
record CloakEvalDocument(
    String id, String kind, String language, String difficulty, String text, List<GoldSpan> spans) {

  private static final int SHORT_MAX_LINES = 10;
  private static final int MEDIUM_MAX_LINES = 50;

  /**
   * One sensitive value.
   *
   * @param label the gold label
   * @param start index of its first character
   * @param end index after its last character
   */
  record GoldSpan(String label, int start, int end) {}

  String value(GoldSpan span) {
    return text.substring(span.start(), span.end());
  }

  String lengthBand() {
    var lines = text.lines().count();
    if (lines <= SHORT_MAX_LINES) {
      return "short";
    }
    return lines <= MEDIUM_MAX_LINES ? "medium" : "long";
  }
}
