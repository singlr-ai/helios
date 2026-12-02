/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Resolves overlapping scored spans the way the GLiNER reference does for one label: of every set
 * of spans that do not overlap, it keeps the one with the greatest total score, preferring on a tie
 * the set with more spans and then the one whose spans rank first by score, start and end.
 */
final class SpanResolver {

  /**
   * A half-open range of word or character positions and the score its model gave it.
   *
   * @param start first position
   * @param end position after the last
   * @param score the model's confidence in the span
   */
  record Span(int start, int end, double score) {}

  private static final Comparator<Span> BY_RANK =
      Comparator.comparingDouble(Span::score)
          .reversed()
          .thenComparingInt(Span::start)
          .thenComparingInt(Span::end);

  private static final Comparator<Span> BY_END =
      Comparator.comparingInt(Span::end).thenComparingInt(Span::start).thenComparing(BY_RANK);

  private SpanResolver() {}

  /**
   * The non-overlapping subset of {@code spans} with the greatest total score, best span first.
   *
   * @param spans candidate spans, each with a positive score; two spans overlap when each starts
   *     before the other ends
   * @return the chosen spans ordered by score, then start, then end
   */
  static List<Span> resolve(List<Span> spans) {
    var byEnd = distinct(spans).stream().sorted(BY_END).toList();
    var best = new ArrayList<Selection>();
    best.add(Selection.EMPTY);
    for (var i = 0; i < byEnd.size(); i++) {
      var span = byEnd.get(i);
      var with = best.get(compatiblePrefix(byEnd, i, span.start())).plus(span);
      var without = best.get(i);
      best.add(with.beats(without) ? with : without);
    }
    return best.getLast().spans().stream().sorted(BY_RANK).toList();
  }

  private static List<Span> distinct(List<Span> spans) {
    var byPosition = new LinkedHashMap<Long, Span>();
    for (var span : spans.stream().sorted(BY_RANK).toList()) {
      byPosition.putIfAbsent(((long) span.start() << Integer.SIZE) | span.end(), span);
    }
    return List.copyOf(byPosition.values());
  }

  private static int compatiblePrefix(List<Span> byEnd, int before, int start) {
    var low = 0;
    var high = before;
    while (low < high) {
      var middle = (low + high) >>> 1;
      if (byEnd.get(middle).end() <= start) {
        low = middle + 1;
      } else {
        high = middle;
      }
    }
    return low;
  }

  private record Selection(List<Span> spans, double score) {

    static final Selection EMPTY = new Selection(List.of(), 0);

    Selection plus(Span span) {
      var extended = new ArrayList<>(spans);
      extended.add(span);
      return new Selection(extended, score + span.score());
    }

    boolean beats(Selection other) {
      if (score != other.score) {
        return score > other.score;
      }
      if (spans.size() != other.spans.size()) {
        return spans.size() > other.spans.size();
      }
      return ranksBefore(other);
    }

    private boolean ranksBefore(Selection other) {
      var mine = spans.stream().sorted(BY_RANK).toList();
      var theirs = other.spans.stream().sorted(BY_RANK).toList();
      return IntStream.range(0, mine.size())
              .map(i -> BY_RANK.compare(mine.get(i), theirs.get(i)))
              .filter(order -> order != 0)
              .findFirst()
              .orElse(0)
          < 0;
    }
  }
}
