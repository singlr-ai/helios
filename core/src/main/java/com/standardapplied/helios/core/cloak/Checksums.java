/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

/**
 * The check-digit algorithms behind structured identifiers. Each method takes text already shaped
 * by a pattern: ASCII digits, or for an IBAN ASCII digits and upper-case letters.
 */
final class Checksums {

  private static final int[] ROUTING_WEIGHTS = {3, 7, 1};
  private static final int IBAN_MODULUS = 97;
  private static final int IBAN_REARRANGED_PREFIX = 4;

  private Checksums() {}

  static boolean luhn(String digits) {
    var sum = 0;
    var doubled = false;
    for (var i = digits.length() - 1; i >= 0; i--) {
      var digit = digits.charAt(i) - '0';
      if (doubled) {
        digit = digit * 2 > 9 ? digit * 2 - 9 : digit * 2;
      }
      sum += digit;
      doubled = !doubled;
    }
    return sum % 10 == 0;
  }

  static boolean ibanMod97(String iban) {
    var remainder = 0;
    for (var i = 0; i < iban.length(); i++) {
      var c = iban.charAt((i + IBAN_REARRANGED_PREFIX) % iban.length());
      remainder =
          c <= '9'
              ? (remainder * 10 + c - '0') % IBAN_MODULUS
              : (remainder * 100 + c - 'A' + 10) % IBAN_MODULUS;
    }
    return remainder == 1;
  }

  static boolean abaRouting(String digits) {
    var sum = 0;
    for (var i = 0; i < digits.length(); i++) {
      sum += ROUTING_WEIGHTS[i % ROUTING_WEIGHTS.length] * (digits.charAt(i) - '0');
    }
    return sum % 10 == 0;
  }
}
