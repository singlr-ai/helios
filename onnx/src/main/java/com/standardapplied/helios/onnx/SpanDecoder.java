/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.onnx.GlinerModel.Candidate;
import com.standardapplied.helios.onnx.GlinerModel.LabelScores;
import com.standardapplied.helios.onnx.SpanResolver.Span;
import java.util.List;

/**
 * Turns what the model scored for one label into the word spans it found: nothing when the model
 * abstains for the label, otherwise the candidates whose probability reaches the threshold, with
 * overlaps resolved.
 */
final class SpanDecoder {

  private static final double ABSTENTION = 0.5;

  private SpanDecoder() {}

  /**
   * The word spans of one label.
   *
   * @param scores what the model scored for the label
   * @param threshold the probability a candidate must reach
   * @param wordCount how many words the model read; a candidate outside them is ignored
   * @return the spans, best first, none overlapping
   */
  static List<Span> decode(LabelScores scores, double threshold, int wordCount) {
    if (sigmoid(scores.nullLogit()) > ABSTENTION) {
      return List.of();
    }
    var kept =
        scores.candidates().stream()
            .filter(candidate -> isInside(candidate, wordCount))
            .map(
                candidate ->
                    new Span(candidate.start(), candidate.end(), sigmoid(candidate.logit())))
            .filter(span -> span.score() >= threshold)
            .toList();
    return SpanResolver.resolve(kept);
  }

  private static boolean isInside(Candidate candidate, int wordCount) {
    return 0 <= candidate.start()
        && candidate.start() < candidate.end()
        && candidate.end() <= wordCount;
  }

  private static double sigmoid(double logit) {
    if (logit >= 0) {
      return 1 / (1 + Math.exp(-logit));
    }
    var exp = Math.exp(logit);
    return exp / (1 + exp);
  }
}
