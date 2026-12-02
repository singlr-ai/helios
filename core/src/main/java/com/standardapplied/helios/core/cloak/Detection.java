/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * One sensitive value found in a text: the half-open range {@code [start, end)} of its characters
 * and the kind of value it is.
 *
 * @param start index of the value's first character; at least 0
 * @param end index after the value's last character; greater than {@code start}
 * @param label the kind of value, such as {@code EMAIL} or {@code MEDICAL_RECORD_NUMBER}:
 *     upper-case ASCII words joined by single underscores, at most {@value #MAX_LABEL_LENGTH}
 *     characters. It names the placeholder the model sees, {@code [EMAIL_1]}
 */
public record Detection(int start, int end, String label) {

  /** The longest label a detection may carry. */
  public static final int MAX_LABEL_LENGTH = 32;

  private static final Pattern LABEL = Pattern.compile("[A-Z]+(?:_[A-Z]+)*+");

  /**
   * Creates a detection.
   *
   * @throws NullPointerException if {@code label} is null
   * @throws IllegalArgumentException if {@code start} is negative, {@code end} is not greater than
   *     {@code start}, or {@code label} is not upper-case words joined by single underscores within
   *     {@value #MAX_LABEL_LENGTH} characters
   */
  public Detection {
    Objects.requireNonNull(label, "label must not be null");
    if (start < 0 || end <= start) {
      throw new IllegalArgumentException(
          "a detection covers at least one character: [%d, %d)".formatted(start, end));
    }
    if (label.length() > MAX_LABEL_LENGTH || !LABEL.matcher(label).matches()) {
      throw new IllegalArgumentException(
          "label must be upper-case words joined by single underscores, at most %d characters: %s"
              .formatted(MAX_LABEL_LENGTH, label));
    }
  }
}
