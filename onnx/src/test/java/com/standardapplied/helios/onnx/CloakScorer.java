/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.onnx.CloakEvalDocument.GoldSpan;
import com.standardapplied.helios.onnx.CloakProbe.Cloaked;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Scores what a cloak did to a document. It aligns the original text with the cloaked one: the two
 * are equal except where a placeholder stands for a value the probe reported, so each placeholder
 * hides exactly that many characters at a known position of the original.
 */
final class CloakScorer {

  /** How much of a gold span the model can still read. */
  enum Outcome {
    CLOAKED,
    PARTLY,
    LEAKED
  }

  /**
   * One gold span's outcome.
   *
   * @param documentId the document it is in
   * @param label its gold label
   * @param value its text
   * @param outcome how much of it was cloaked
   */
  record SpanResult(String documentId, String label, String value, Outcome outcome) {}

  /**
   * One document's outcome.
   *
   * @param document the document
   * @param spans the outcome of each gold span
   * @param overCloaked characters hidden that lie outside every gold span
   * @param nonGold characters outside every gold span
   */
  record DocumentScore(
      CloakEvalDocument document, List<SpanResult> spans, int overCloaked, int nonGold) {}

  private CloakScorer() {}

  static DocumentScore score(CloakEvalDocument document, Cloaked cloaked) {
    var hidden = hiddenCharacters(document.text(), cloaked);
    var gold = new boolean[hidden.length];
    var spans = new ArrayList<SpanResult>();
    for (var span : document.spans()) {
      Arrays.fill(gold, span.start(), span.end(), true);
      spans.add(result(document, span, hidden));
    }
    var overCloaked = 0;
    var nonGold = 0;
    for (var i = 0; i < hidden.length; i++) {
      nonGold += gold[i] ? 0 : 1;
      overCloaked += !gold[i] && hidden[i] ? 1 : 0;
    }
    return new DocumentScore(document, List.copyOf(spans), overCloaked, nonGold);
  }

  private static SpanResult result(CloakEvalDocument document, GoldSpan span, boolean[] hidden) {
    var count = 0;
    for (var i = span.start(); i < span.end(); i++) {
      count += hidden[i] ? 1 : 0;
    }
    var length = span.end() - span.start();
    var outcome = count == length ? Outcome.CLOAKED : count == 0 ? Outcome.LEAKED : Outcome.PARTLY;
    return new SpanResult(document.id(), span.label(), document.value(span), outcome);
  }

  private static boolean[] hiddenCharacters(String original, Cloaked cloaked) {
    var hidden = new boolean[original.length()];
    var text = cloaked.text();
    var matcher = CloakProbe.PLACEHOLDER.matcher(text);
    var at = 0;
    var sent = 0;
    while (matcher.find()) {
      at = skipSame(original, at, text, sent, matcher.start() - sent);
      var value = cloaked.values().get(matcher.group());
      requireAligned(original.startsWith(value, at), matcher.group(), at);
      Arrays.fill(hidden, at, at + value.length(), true);
      at += value.length();
      sent = matcher.end();
    }
    requireAligned(original.length() - at == text.length() - sent, "the end", at);
    skipSame(original, at, text, sent, text.length() - sent);
    return hidden;
  }

  private static int skipSame(String original, int at, String text, int sent, int length) {
    requireAligned(original.regionMatches(at, text, sent, length), "text at " + sent, at);
    return at + length;
  }

  private static void requireAligned(boolean aligned, String what, int at) {
    if (!aligned) {
      throw new IllegalStateException(
          "The cloaked text does not line up with the original at %s (original offset %d)"
              .formatted(what, at));
    }
  }
}
