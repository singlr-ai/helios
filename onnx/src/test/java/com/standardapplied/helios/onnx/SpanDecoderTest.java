/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.standardapplied.helios.onnx.GlinerModel.Candidate;
import com.standardapplied.helios.onnx.GlinerModel.LabelScores;
import com.standardapplied.helios.onnx.SpanResolver.Span;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpanDecoderTest {

  private static final double SIGMOID_OF_TWO = 0.8807970779778823;
  private static final double SIGMOID_OF_MINUS_TWO = 0.11920292202211755;

  private static LabelScores present(Candidate... candidates) {
    return new LabelScores(-5f, List.of(candidates));
  }

  @Test
  void aCandidateIsScoredByTheSigmoidOfItsLogit() {
    var spans = SpanDecoder.decode(present(new Candidate(0, 1, 2f)), 0.5, 3);

    assertEquals(List.of(new Span(0, 1, SIGMOID_OF_TWO)), spans);
  }

  @Test
  void aNegativeLogitIsScoredWithoutLosingPrecision() {
    var spans = SpanDecoder.decode(present(new Candidate(0, 1, -2f)), 0.1, 3);

    assertEquals(List.of(new Span(0, 1, SIGMOID_OF_MINUS_TWO)), spans);
  }

  @Test
  void aCandidateExactlyAtTheThresholdIsKept() {
    var spans = SpanDecoder.decode(present(new Candidate(0, 1, 0f)), 0.5, 3);

    assertEquals(List.of(new Span(0, 1, 0.5)), spans);
  }

  @Test
  void aCandidateBelowTheThresholdIsDropped() {
    assertEquals(List.of(), SpanDecoder.decode(present(new Candidate(0, 1, -0.1f)), 0.5, 3));
  }

  @Test
  void aLabelTheModelIsMoreThanHalfSureIsAbsentYieldsNothing() {
    var scores = new LabelScores(0.1f, List.of(new Candidate(0, 1, 5f)));

    assertEquals(List.of(), SpanDecoder.decode(scores, 0.5, 3));
  }

  @Test
  void aLabelTheModelIsExactlyHalfSureIsAbsentIsStillDecoded() {
    var scores = new LabelScores(0f, List.of(new Candidate(0, 1, 0f)));

    assertEquals(List.of(new Span(0, 1, 0.5)), SpanDecoder.decode(scores, 0.5, 3));
  }

  @Test
  void candidatesOutsideTheWordsOrEmptyAreIgnored() {
    var scores =
        present(
            new Candidate(-1, 1, 5f),
            new Candidate(1, 1, 5f),
            new Candidate(2, 1, 5f),
            new Candidate(2, 4, 5f),
            new Candidate(2, 3, 2f));

    assertEquals(List.of(new Span(2, 3, SIGMOID_OF_TWO)), SpanDecoder.decode(scores, 0.5, 3));
  }

  @Test
  void overlappingCandidatesAreResolved() {
    var scores = present(new Candidate(0, 2, 2f), new Candidate(1, 3, 3f));

    var spans = SpanDecoder.decode(scores, 0.5, 3);

    assertEquals(1, spans.size());
    assertEquals(1, spans.getFirst().start());
  }
}
