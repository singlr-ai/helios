/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.core.cloak.Detection;
import com.standardapplied.helios.core.cloak.Detector;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * An experiment: a {@link Detector} that, besides what its delegate finds, reports every
 * stand-alone occurrence in the same text of each name-like word of a person or organization it
 * found, so that "Brightwater" is hidden after "Brightwater Medical Group, Inc." was found.
 */
final class NameParts implements Detector {

  private static final Set<String> NAME_LABELS = Set.of("PERSON", "ORGANIZATION");
  private static final int MIN_LETTERS = 3;
  private static final Pattern WORD = Pattern.compile("\\p{L}+(?:['’]\\p{L}+)*");
  private static final Set<String> GENERIC =
      Stream.of(
              "inc llc llp ltd corp corporation company co group partners associates holdings",
              "services solutions systems health healthcare medical center centre clinic hospital",
              "regional general community memorial university college school foundation trust",
              "bank insurance plan law firm office offices department the and of for de la del",
              "st saint north south east west new national american international first united",
              "dr mr mrs ms md rn phd esq jr sr")
          .flatMap(line -> Stream.of(line.split(" ")))
          .collect(Collectors.toUnmodifiableSet());

  private static final Comparator<Detection> BY_POSITION =
      Comparator.comparingInt(Detection::start).thenComparingInt(Detection::end);

  private final Detector delegate;

  NameParts(Detector delegate) {
    this.delegate = Objects.requireNonNull(delegate, "delegate must not be null");
  }

  @Override
  public List<Detection> detect(String text) {
    var found = delegate.detect(text);
    var all = new LinkedHashSet<>(found);
    nameWords(found, text).forEach((word, label) -> all.addAll(occurrences(word, label, text)));
    return all.stream().sorted(BY_POSITION).toList();
  }

  private static Map<String, String> nameWords(List<Detection> found, String text) {
    var words = new LinkedHashMap<String, String>();
    for (var detection : found) {
      if (NAME_LABELS.contains(detection.label())) {
        var value = text.substring(detection.start(), detection.end());
        nameLike(value).forEach(word -> words.putIfAbsent(word, detection.label()));
      }
    }
    return words;
  }

  private static List<String> nameLike(String value) {
    var uniform =
        value.equals(value.toLowerCase(Locale.ROOT))
            || value.equals(value.toUpperCase(Locale.ROOT));
    return WORD.matcher(value)
        .results()
        .map(result -> result.group())
        .filter(word -> word.length() >= MIN_LETTERS)
        .filter(word -> uniform || Character.isUpperCase(word.codePointAt(0)))
        .filter(word -> !GENERIC.contains(word.toLowerCase(Locale.ROOT)))
        .distinct()
        .toList();
  }

  private static List<Detection> occurrences(String word, String label, String text) {
    var forms =
        Stream.of(word, word.toLowerCase(Locale.ROOT), word.toUpperCase(Locale.ROOT))
            .distinct()
            .map(Pattern::quote)
            .collect(Collectors.joining("|"));
    var pattern = Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + forms + ")(?![\\p{L}\\p{N}])");
    return pattern
        .matcher(text)
        .results()
        .map(result -> new Detection(result.start(), result.end(), label))
        .toList();
  }
}
