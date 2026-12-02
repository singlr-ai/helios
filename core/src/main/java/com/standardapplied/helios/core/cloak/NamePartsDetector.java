/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds the short forms of the names another {@link Detector} found: once that detector reports
 * "Brightwater Medical Group, Inc." or "Alan Whitfield" under a name label, every stand-alone
 * "Brightwater", "Alan" and "Whitfield" in the same text is reported under that label too. A
 * model-backed detector often finds a full name and misses the surname or the short company name
 * used after it.
 *
 * <p>A word of a name counts when it has at least three letters, is not a generic word of English
 * names ("Medical", "Group", "University") and, in a name that holds a capital letter, is itself
 * capitalized, so the "van" of "Jan van Berg" is left. It is found whatever its letter case, except
 * that a word capitalized in the name is not found where it is written without a capital: after
 * "Will Grant", "Will" and "GRANT" are found and "will" and "grant" are not. A possessive or
 * contraction after the word ("Whitfield's") is left out of the detection.
 *
 * <p>It over-cloaks by design: a place or an ordinary word that is part of a name ("Delaware Valley
 * Health", "April Rose") is hidden wherever it stands capitalized. Names in other languages work
 * the same, but their generic words are not known and are hidden as well. It reads one text at a
 * time, so a short form is found only in a text that also holds the full name; a short form found
 * there is then cloaked in later messages by the {@link Cloak}.
 */
public final class NamePartsDetector implements Detector {

  private static final int MIN_LETTERS = 3;
  private static final Pattern WORD =
      Pattern.compile("(?<![\\p{L}\\p{N}])\\p{L}++(?:['’]\\p{L}++)*+(?!\\p{N})");
  private static final Set<String> GENERIC =
      Stream.of(
              "inc llc llp ltd corp corporation company group partners associates holdings",
              "services solutions systems health healthcare medical center centre clinic hospital",
              "regional general community memorial university college school foundation trust",
              "bank insurance plan law firm office offices department board commission agency",
              "authority association society institute church court county city state district",
              "saint north south east west new national american international first united",
              "the and for del mrs miss prof phd esq")
          .flatMap(line -> Stream.of(line.split(" ")))
          .collect(Collectors.toUnmodifiableSet());

  private final Detector detector;
  private final Set<String> nameLabels;

  private record Name(String label, boolean anyCase) {

    Name or(Name other) {
      return new Name(label, anyCase || other.anyCase);
    }
  }

  /**
   * Creates a detector that adds the short forms of the names {@code detector} finds.
   *
   * @param detector the detector whose names are taken apart; non-null
   * @param nameLabels the detection labels that mark a name, such as {@code PERSON} and {@code
   *     ORGANIZATION}; non-null and non-empty
   * @throws NullPointerException if {@code detector} or {@code nameLabels} is null, or a label is
   * @throws IllegalArgumentException if {@code nameLabels} is empty
   */
  public NamePartsDetector(Detector detector, Set<String> nameLabels) {
    this.detector = Objects.requireNonNull(detector, "detector must not be null");
    this.nameLabels = Set.copyOf(Objects.requireNonNull(nameLabels, "nameLabels must not be null"));
    if (this.nameLabels.isEmpty()) {
      throw new IllegalArgumentException("nameLabels must not be empty");
    }
  }

  @Override
  public List<Detection> detect(String text) {
    var found = detector.detect(text);
    var names = names(found, text);
    if (names.isEmpty()) {
      return found;
    }
    var all = new ArrayList<>(found);
    WORD.matcher(text).results().forEach(word -> collect(word, names, all));
    return all;
  }

  private Map<String, Name> names(List<Detection> found, String text) {
    var names = new LinkedHashMap<String, Name>();
    for (var detection : found) {
      if (nameLabels.contains(detection.label())) {
        var value = text.substring(detection.start(), detection.end());
        var cased = !value.equals(value.toLowerCase(Locale.ROOT));
        WORD.matcher(value)
            .results()
            .map(MatchResult::group)
            .filter(word -> word.length() >= MIN_LETTERS)
            .filter(word -> !cased || capitalized(word))
            .filter(word -> !GENERIC.contains(folded(word)))
            .forEach(
                word ->
                    names.merge(
                        folded(word), new Name(detection.label(), !capitalized(word)), Name::or));
      }
    }
    return names;
  }

  private static void collect(MatchResult word, Map<String, Name> names, List<Detection> into) {
    var token = word.group();
    var end = token.length();
    while (end > 0) {
      var name = names.get(folded(token.substring(0, end)));
      if (name != null && (name.anyCase() || capitalized(token))) {
        into.add(new Detection(word.start(), word.start() + end, name.label()));
        return;
      }
      end = Math.max(token.lastIndexOf('\'', end - 1), token.lastIndexOf('’', end - 1));
    }
  }

  private static boolean capitalized(String word) {
    return Character.isUpperCase(word.codePointAt(0));
  }

  private static String folded(String word) {
    return word.toLowerCase(Locale.ROOT).replace('’', '\'');
  }
}
