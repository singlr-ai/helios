/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.standardapplied.helios.onnx.SpanResolver.Span;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpanResolverTest {

  @Test
  void noSpansResolveToNone() {
    assertEquals(List.of(), SpanResolver.resolve(List.of()));
  }

  @Test
  void spansThatOnlyTouchAreAllKeptBestFirst() {
    var low = new Span(0, 2, 0.5);
    var high = new Span(2, 4, 0.75);

    assertEquals(List.of(high, low), SpanResolver.resolve(List.of(low, high)));
  }

  @Test
  void theGreatestTotalScoreWinsOverTheBestSingleSpan() {
    var whole = new Span(0, 4, 0.75);
    var left = new Span(0, 2, 0.5);
    var right = new Span(2, 4, 0.5);

    assertEquals(List.of(left, right), SpanResolver.resolve(List.of(whole, left, right)));
  }

  @Test
  void aSingleSpanWinsWhenItScoresMoreThanTheSumOfItsParts() {
    var whole = new Span(0, 4, 1.0);
    var left = new Span(0, 2, 0.25);
    var right = new Span(2, 4, 0.25);

    assertEquals(List.of(whole), SpanResolver.resolve(List.of(left, whole, right)));
  }

  @Test
  void anEqualTotalGoesToTheSetWithMoreSpans() {
    var whole = new Span(0, 4, 1.0);
    var left = new Span(0, 2, 0.5);
    var right = new Span(2, 4, 0.5);

    assertEquals(List.of(left, right), SpanResolver.resolve(List.of(whole, left, right)));
  }

  @Test
  void anEqualTotalAndSizeGoesToTheSetThatRanksFirstByStart() {
    var earlier = new Span(0, 3, 0.5);
    var later = new Span(2, 4, 0.5);

    assertEquals(List.of(earlier), SpanResolver.resolve(List.of(later, earlier)));
  }

  @Test
  void anEqualTotalAndSizeGoesToTheSetThatRanksFirstWhenItEndsLater() {
    var later = new Span(1, 3, 0.5);
    var earlier = new Span(0, 4, 0.5);

    assertEquals(List.of(earlier), SpanResolver.resolve(List.of(later, earlier)));
  }

  @Test
  void anEqualTotalAndSizeGoesToTheShorterSpanWhenTheyStartTogether() {
    var shorter = new Span(0, 2, 0.5);
    var longer = new Span(0, 3, 0.5);

    assertEquals(List.of(shorter), SpanResolver.resolve(List.of(longer, shorter)));
  }

  @Test
  void ofTwoSpansInTheSamePlaceTheBetterScoredIsKept() {
    var better = new Span(0, 2, 0.75);
    var worse = new Span(0, 2, 0.5);

    assertEquals(List.of(better), SpanResolver.resolve(List.of(worse, better, worse)));
  }

  @Test
  void aChainOfOverlapsKeepsTheBestAlternatingPair() {
    var a = new Span(0, 3, 0.75);
    var b = new Span(2, 5, 0.875);
    var c = new Span(4, 7, 0.75);

    assertEquals(List.of(a, c), SpanResolver.resolve(List.of(a, b, c)));
  }
}
