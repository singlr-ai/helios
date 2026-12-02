/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * The structured values {@link PatternDetector} recognises on its own. Each is found by a strict
 * shape and, where one exists, a checksum. None matches when glued to an adjacent letter or digit
 * (or, for an IP address, a dotted number). Identifiers that only a cue phrase before them reveals
 * are {@link StandardIdentifier}.
 */
public enum StandardPattern {

  /**
   * An email address: a local part of 1 to 64 characters from {@code A-Za-z0-9._%+-} that neither
   * starts nor ends with a dot, an {@code @}, and a domain of at least two dot-separated labels of
   * 1 to 63 letters, digits or hyphens whose last label is 2 to 63 letters. A trailing dot or other
   * punctuation is not part of the match.
   */
  EMAIL(
      Pattern.compile(
          "(?<![A-Za-z0-9])[A-Za-z0-9_%+-](?:[A-Za-z0-9._%+-]{0,62}[A-Za-z0-9_%+-])?"
              + "@(?:[A-Za-z0-9-]{1,63}+\\.){1,125}[A-Za-z]{2,63}+(?![A-Za-z0-9])")),

  /**
   * A telephone number: either a North American number, with an optional {@code +1} or {@code 1}
   * prefix, a three-digit area code (optionally in parentheses) and exchange that do not start with
   * 0 or 1, and four line digits, separated by single spaces, dots or hyphens, where at least one
   * separator, the parentheses or the {@code +1} prefix is present (a bare ten-digit run is not a
   * phone); or an international E.164 number, {@code +} followed by 8 to 15 digits, the first not
   * 0, optionally separated by single spaces or hyphens.
   */
  PHONE(phone()),

  /**
   * A US Social Security number written {@code AAA-GG-SSSS} with a hyphen or a space in both
   * positions, whose area is not {@code 000}, {@code 666} or {@code 9xx}, group not {@code 00} and
   * serial not {@code 0000}.
   */
  SSN(
      Pattern.compile(
          "(?<![A-Za-z0-9])(?!000|666|9\\d\\d)\\d{3}([- ])(?!00)\\d{2}\\1(?!0000)\\d{4}"
              + "(?![A-Za-z0-9])")),

  /**
   * A payment card number: 13 to 19 digits, optionally separated by single spaces or hyphens, that
   * pass the Luhn check and are not all the same digit.
   */
  PAYMENT_CARD(
      Pattern.compile("(?<![A-Za-z0-9])\\d(?:[ -]?\\d){12,18}+(?![A-Za-z0-9])"),
      StandardPattern::isPaymentCard),

  /**
   * An International Bank Account Number: two upper-case letters, two digits and 11 to 30
   * upper-case letters or digits, optionally written in space-separated groups of four, 15 to 34
   * characters without the spaces, that pass the ISO 13616 mod-97 check.
   */
  IBAN(
      Pattern.compile(
          "(?<![A-Za-z0-9])[A-Z]{2}\\d{2}(?: ?[A-Z0-9]{4}){2,7}+(?: ?[A-Z0-9]{1,3}+)?"
              + "(?![A-Za-z0-9])"),
      StandardPattern::isIban),

  /**
   * A US ABA bank routing number: exactly nine digits whose first two are 00 to 12, 21 to 32, 61 to
   * 72 or 80, not all zeros, that pass the ABA checksum.
   */
  ROUTING_NUMBER(
      Pattern.compile(
          "(?<![A-Za-z0-9])(?!0{9})(?:0\\d|1[0-2]|2[1-9]|3[0-2]|6[1-9]|7[0-2]|80)\\d{7}"
              + "(?![A-Za-z0-9])"),
      Checksums::abaRouting),

  /**
   * An IPv4 address: a dotted quad whose octets are 0 to 255 without leading zeros and that is not
   * part of a longer dotted run of digits, so {@code 1.2.3.4.5} does not match. IPv6 is not
   * recognised.
   */
  IP_ADDRESS(
      Pattern.compile(
          "(?<![A-Za-z0-9])(?<!\\d\\.)"
              + "(?:(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}"
              + "(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(?![A-Za-z0-9])(?!\\.\\d)")),

  /**
   * A web address: {@code http://}, {@code https://} or {@code www.} followed by up to 500
   * characters that are not white space, angle brackets or quotes, without the trailing punctuation
   * {@code . , ; : ! ? ) ] }}. It is not found inside an email address or glued to a letter, digit
   * or {@code .}.
   */
  URL(
      Pattern.compile(
          "(?<![\\p{L}\\p{N}@.])(?:https?://|www\\.)[^\\s<>\"']{1,500}(?<![.,;:!?)\\]}])",
          Pattern.CASE_INSENSITIVE)),

  /**
   * A US employer identification number written {@code NN-NNNNNNN}, not glued to a letter, digit or
   * hyphen.
   */
  TAX_ID(Pattern.compile("(?<![\\p{L}\\p{N}\\-])\\d{2}-\\d{7}(?![\\p{L}\\p{N}]|-\\d)")),

  /**
   * A calendar date: numeric ({@code 03/14/1987}, {@code 3/4/87}, {@code 14.03.1987}, {@code
   * 1987-03-14}, {@code 03-14-1987}, {@code 19870314}) or written out in English or Spanish ({@code
   * March 14, 1987}, {@code 14th of March 1987}, {@code 14 de marzo de 1987}, {@code August 2026}),
   * with a possible month and day and a plausible year (1900 to 2099) where one is given. A bare
   * year or month is not a date.
   *
   * <p>It is not part of {@link PatternDetector#standard()}: a model often has to reason about
   * dates, such as deadlines, ages and notice periods, and a cloaked date cannot be reasoned about.
   * Add it with {@link PatternDetector.Builder#withStandardPattern} when the dates themselves
   * identify a person.
   */
  DATE(DateShapes.all());

  final List<Shape> shapes;

  StandardPattern(Pattern pattern) {
    this(pattern, text -> true);
  }

  StandardPattern(Pattern pattern, Predicate<String> accepts) {
    this(List.of(new Shape(pattern, accepts)));
  }

  StandardPattern(List<Shape> shapes) {
    this.shapes = shapes;
  }

  record Shape(Pattern pattern, Predicate<String> accepts) {}

  private static Pattern phone() {
    var nxx = "[2-9]\\d{2}";
    var parenthesised = "\\(" + nxx + "\\)";
    var line = "\\d{4}";
    var plusOne =
        "\\+1[ .-]?+(?:" + parenthesised + "|" + nxx + ")[ .-]?+" + nxx + "[ .-]?+" + line;
    var withParentheses = "(?:1[ .-]?+)?" + parenthesised + "[ .-]?+" + nxx + "[ .-]?+" + line;
    var separated = "(?:1[ .-]?+)?" + nxx + "(?:[ .-]" + nxx + "[ .-]?+|" + nxx + "[ .-])" + line;
    var international = "\\+[1-9](?:[ -]?\\d){7,14}+";
    return Pattern.compile(
        "(?<![A-Za-z0-9])(?:"
            + String.join("|", plusOne, withParentheses, separated, international)
            + ")(?![A-Za-z0-9])");
  }

  private static boolean isPaymentCard(String text) {
    var digits = text.replace(" ", "").replace("-", "");
    return digits.chars().distinct().count() > 1 && Checksums.luhn(digits);
  }

  private static boolean isIban(String text) {
    var compact = text.replace(" ", "");
    return compact.length() >= 15 && compact.length() <= 34 && Checksums.ibanMod97(compact);
  }
}
