/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.List;

/**
 * Finds the sensitive values in one text. A detector is a pure function of the text, safe to call
 * from several threads at once, and reports each value where it stands; overlapping detections, its
 * own or another detector's, are merged by the {@link Cloak} that calls it.
 *
 * <p>A detector that cannot decide throws: the request it was asked about is then not sent.
 */
@FunctionalInterface
public interface Detector {

  /**
   * The sensitive values in {@code text}.
   *
   * @param text the text to scan; non-null and non-empty
   * @return the detections, in any order, each within {@code text}; empty when there are none
   * @throws RuntimeException if the text cannot be scanned
   */
  List<Detection> detect(String text);
}
