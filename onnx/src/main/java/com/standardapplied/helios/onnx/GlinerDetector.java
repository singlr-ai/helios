/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.core.cloak.Detection;
import com.standardapplied.helios.core.cloak.DetectorConfig;
import com.standardapplied.helios.core.cloak.LoadedDetector;
import com.standardapplied.helios.onnx.SpanResolver.Span;
import com.standardapplied.helios.onnx.TextChunker.Window;
import com.standardapplied.helios.onnx.WordSplitter.Word;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Finds the values of the configured labels in a text with a GLiNER model. A text of more words
 * than the model reads at once is cut into overlapping windows and each label's findings are merged
 * across them; a detection's label is the configured label upper-cased with underscores for spaces.
 * It is safe to call from several threads at once.
 */
final class GlinerDetector implements LoadedDetector {

  private final GlinerModel model;
  private final List<String> labels;
  private final Map<String, String> descriptions;
  private final List<String> detectionLabels;
  private final double threshold;

  GlinerDetector(GlinerModel model, DetectorConfig config) {
    this.model = model;
    this.labels = config.labels();
    this.descriptions = config.descriptions();
    this.detectionLabels =
        labels.stream().map(label -> label.toUpperCase(Locale.ROOT).replace(' ', '_')).toList();
    this.threshold = config.threshold();
  }

  /**
   * A detection and the probability the model gave it.
   *
   * @param detection where the value stands and what it is
   * @param score the model's confidence in it, at least the threshold
   */
  record Finding(Detection detection, double score) {}

  @Override
  public List<Detection> detect(String text) {
    return findings(text).stream().map(Finding::detection).toList();
  }

  List<Finding> findings(String text) {
    var found = new ArrayList<List<Span>>();
    labels.forEach(label -> found.add(new ArrayList<>()));
    for (var window : windows(text)) {
      var inWindow = findInWindow(text, window);
      for (var label = 0; label < labels.size(); label++) {
        found.get(label).addAll(inWindow.get(label));
      }
    }
    return IntStream.range(0, labels.size())
        .boxed()
        .flatMap(label -> findings(label, SpanResolver.resolve(found.get(label))))
        .toList();
  }

  @Override
  public void close() {
    model.close();
  }

  private static List<Window> windows(String text) {
    var words = WordSplitter.split(text);
    if (words.size() <= TextChunker.MAX_WORDS) {
      return List.of(new Window(0, text.length()));
    }
    return TextChunker.windows(words);
  }

  private List<List<Span>> findInWindow(String text, Window window) {
    var chunk = text.substring(window.start(), window.end());
    var words = WordSplitter.forModel(chunk, TextChunker.MAX_WORDS);
    if (words.size() < 2) {
      return labels.stream().map(label -> List.<Span>of()).toList();
    }
    var scores = model.run(Prompt.build(model.tokenizer(), labels, descriptions, words));
    return scores.stream()
        .map(label -> SpanDecoder.decode(label, threshold, words.size()))
        .map(spans -> characterSpans(window.start(), words, spans))
        .toList();
  }

  private static List<Span> characterSpans(int offset, List<Word> words, List<Span> wordSpans) {
    var characterSpans = new ArrayList<Span>();
    for (var span : wordSpans) {
      var start = offset + words.get(span.start()).start();
      var end = offset + words.get(span.end() - 1).end();
      if (start < end) {
        characterSpans.add(new Span(start, end, span.score()));
      }
    }
    return characterSpans;
  }

  private Stream<Finding> findings(int label, List<Span> spans) {
    return spans.stream()
        .map(
            span ->
                new Finding(
                    new Detection(span.start(), span.end(), detectionLabels.get(label)),
                    span.score()));
  }
}
