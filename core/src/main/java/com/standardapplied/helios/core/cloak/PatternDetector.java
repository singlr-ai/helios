/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import com.standardapplied.helios.core.common.Validate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A {@link Detector} for values that a pattern, often with a checksum, identifies exactly: email
 * addresses, phone numbers, national identifiers, payment cards, bank accounts, IP addresses, web
 * addresses and tax numbers, for identifiers that follow a cue phrase such as {@code MRN} or {@code
 * Case No.}, and for any pattern the caller adds. It is immutable and safe to call from several
 * threads.
 *
 * <p>Each pattern is scanned independently, so detections of different patterns may overlap. When a
 * match fails its check, the longest shorter match from the same start that passes is taken, so a
 * card number followed by its expiry is still found; when none passes, scanning for that pattern
 * resumes one character after that start.
 */
public final class PatternDetector implements Detector {

  private static final Comparator<Detection> BY_POSITION =
      Comparator.comparingInt(Detection::start).thenComparingInt(Detection::end);

  private final List<Rule> rules;

  private PatternDetector(List<Rule> rules) {
    this.rules = rules;
  }

  /**
   * A detector for every {@link StandardPattern} except {@link StandardPattern#DATE}, and every
   * {@link StandardIdentifier}. Dates are left out because a model often has to reason about them,
   * such as deadlines, ages and notice periods, and a cloaked date cannot be reasoned about; add
   * them with {@link Builder#withStandardPattern(StandardPattern)} when the dates themselves
   * identify a person.
   *
   * @return the detector
   */
  public static PatternDetector standard() {
    var builder = newBuilder();
    for (var pattern : StandardPattern.values()) {
      if (pattern != StandardPattern.DATE) {
        builder.withStandardPattern(pattern);
      }
    }
    for (var identifier : StandardIdentifier.values()) {
      builder.withStandardIdentifier(identifier);
    }
    return builder.build();
  }

  /**
   * A builder with no patterns.
   *
   * @return the builder
   */
  public static Builder newBuilder() {
    return new Builder();
  }

  /**
   * The values of every pattern found in {@code text}.
   *
   * @param text the text to scan
   * @return the detections ordered by start, then end; unmodifiable
   * @throws NullPointerException if {@code text} is null
   */
  @Override
  public List<Detection> detect(String text) {
    Objects.requireNonNull(text, "text must not be null");
    var found = new ArrayList<Detection>();
    for (var rule : rules) {
      rule.collect(text, found);
    }
    found.sort(BY_POSITION);
    return List.copyOf(found);
  }

  private record Rule(String label, Pattern pattern, int group, Predicate<String> accepts) {

    Rule {
      new Detection(0, 1, label);
      Objects.requireNonNull(pattern, "pattern must not be null");
      Objects.requireNonNull(accepts, "accepts must not be null");
    }

    void collect(String text, List<Detection> found) {
      var matcher = pattern.matcher(text).useTransparentBounds(true).useAnchoringBounds(false);
      var from = 0;
      while (from <= text.length() && matcher.region(from, text.length()).find()) {
        var matchStart = matcher.start();
        var start = matcher.start(group);
        var end = acceptedEnd(matcher, start, matcher.end(group));
        if (end > start) {
          found.add(new Detection(start, end, label));
        }
        from = end > start ? end : matchStart + 1;
      }
    }

    private int acceptedEnd(Matcher matcher, int start, int end) {
      if (group > 0) {
        return accepts.test(matcher.group(group)) ? end : start;
      }
      for (var limit = end; limit > start; limit--) {
        if (matcher.region(start, limit).lookingAt() && accepts.test(matcher.group())) {
          return matcher.end();
        }
      }
      return start;
    }
  }

  /** Builds a {@link PatternDetector}. */
  public static final class Builder {

    private static final String NOT_AFTER_WORD = "(?<![\\p{L}\\p{N}])";
    private static final String NOT_BEFORE_WORD = "(?![\\p{L}\\p{N}])";
    private static final Pattern CUE_CHARACTERS =
        Pattern.compile("[ /'.\\-]*+[\\p{L}\\p{N}][\\p{L}\\p{N} /'.\\-]*+");

    private final List<Rule> rules = new ArrayList<>();

    private Builder() {}

    /**
     * Adds a built-in pattern, labelled with the constant's name.
     *
     * @param pattern the built-in pattern
     * @return this builder
     * @throws NullPointerException if {@code pattern} is null
     */
    public Builder withStandardPattern(StandardPattern pattern) {
      Objects.requireNonNull(pattern, "pattern must not be null");
      for (var shape : pattern.shapes) {
        withPattern(pattern.name(), shape.pattern(), shape.accepts());
      }
      return this;
    }

    /**
     * Adds a built-in identifier recognised by the cue phrase before it, labelled with the
     * constant's name.
     *
     * @param identifier the built-in identifier
     * @return this builder
     * @throws NullPointerException if {@code identifier} is null
     */
    public Builder withStandardIdentifier(StandardIdentifier identifier) {
      Objects.requireNonNull(identifier, "identifier must not be null");
      return addCued(identifier.name(), identifier.cues, identifier.token, identifier.accepts);
    }

    /**
     * Adds an identifier recognised by the cue phrase before it, such as {@code Booking ref} or
     * {@code Case No.}: the 4 to 30 letters and digits that follow a cue, with the filler words and
     * separators described at {@link StandardIdentifier}, containing at least one digit. Only the
     * identifier is detected, not the cue. A space in a cue matches one or two white space
     * characters, {@code _}, {@code .} or {@code -}; cues match case-insensitively.
     *
     * @param label the kind of value, as for {@link Detection#label()}
     * @param cues the cue phrases; at least one, each not blank, at most 40 characters, made of
     *     letters, digits, spaces and {@code / ' . -}, with at least one letter or digit
     * @return this builder
     * @throws NullPointerException if an argument is null
     * @throws IllegalArgumentException if {@code label} is not a valid detection label, no cue is
     *     given, or a cue is blank, too long or has another character
     */
    public Builder withIdentifierAfter(String label, String... cues) {
      new Detection(0, 1, label);
      Objects.requireNonNull(cues, "cues must not be null");
      if (cues.length == 0) {
        throw new IllegalArgumentException("at least one cue is required");
      }
      var checked = Arrays.stream(cues).map(Builder::checkedCue).toList();
      return addCued(label, checked, CuedIdentifier.IDENTIFIER, CuedIdentifier::hasDigit);
    }

    private Builder addCued(
        String label, List<String> cues, String token, Predicate<String> accepts) {
      rules.add(new Rule(label, CuedIdentifier.pattern(cues, token), 1, accepts));
      return this;
    }

    private static String checkedCue(String cue) {
      var stripped = Validate.notBlank("cue", cue).strip();
      if (stripped.length() > CuedIdentifier.MAX_CUE_LENGTH
          || !CUE_CHARACTERS.matcher(stripped).matches()) {
        throw new IllegalArgumentException(
            "cue must be at most "
                + CuedIdentifier.MAX_CUE_LENGTH
                + " letters, digits, spaces and / ' . - but was: "
                + cue);
      }
      return stripped;
    }

    /**
     * Adds a custom pattern: every non-empty match is a detection.
     *
     * @param label the kind of value, as for {@link Detection#label()}
     * @param pattern the pattern; it must be safe on large inputs, so bounded or possessive
     * @return this builder
     * @throws NullPointerException if an argument is null
     * @throws IllegalArgumentException if {@code label} is not a valid detection label
     */
    public Builder withPattern(String label, Pattern pattern) {
      return withPattern(label, pattern, text -> true);
    }

    /**
     * Adds a custom pattern whose matches must also pass a check on the matched text. When the
     * check rejects a match, the longest shorter match from the same start that passes is taken,
     * and failing that scanning resumes one character after that start.
     *
     * @param label the kind of value, as for {@link Detection#label()}
     * @param pattern the pattern; it must be safe on large inputs, so bounded or possessive
     * @param accepts the check; it must be thread-safe
     * @return this builder
     * @throws NullPointerException if an argument is null
     * @throws IllegalArgumentException if {@code label} is not a valid detection label
     */
    public Builder withPattern(String label, Pattern pattern, Predicate<String> accepts) {
      rules.add(new Rule(label, pattern, 0, accepts));
      return this;
    }

    /**
     * Adds a value known in advance, such as the name of a party to a contract: every occurrence of
     * it is a detection, whatever its case, with any run of white space where the value has white
     * space, and not as part of a longer word or number.
     *
     * @param label the kind of value, as for {@link Detection#label()}
     * @param value the value to find; not blank
     * @return this builder
     * @throws NullPointerException if an argument is null
     * @throws IllegalArgumentException if {@code label} is not a valid detection label or {@code
     *     value} is blank
     */
    public Builder withValue(String label, String value) {
      var words = Validate.notBlank("value", value).strip().split("\\s+");
      var body = Arrays.stream(words).map(Pattern::quote).collect(Collectors.joining("\\s+"));
      return withPattern(
          label,
          Pattern.compile(
              NOT_AFTER_WORD + body + NOT_BEFORE_WORD,
              Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
    }

    /**
     * Builds the detector.
     *
     * @return the detector
     * @throws IllegalStateException if no pattern was added
     */
    public PatternDetector build() {
      if (rules.isEmpty()) {
        throw new IllegalStateException("a PatternDetector needs at least one pattern");
      }
      return new PatternDetector(List.copyOf(rules));
    }
  }
}
