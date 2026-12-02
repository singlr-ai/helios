/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ChecksumsTest {

  @ParameterizedTest
  @ValueSource(
      strings = {"4111111111111111", "378282246310005", "4222222222222", "6304000000000000000"})
  void luhnAcceptsValidNumbers(String digits) {
    assertTrue(Checksums.luhn(digits));
  }

  @ParameterizedTest
  @ValueSource(strings = {"4111111111111112", "378282246310006", "1234567890123456"})
  void luhnRejectsAWrongCheckDigit(String digits) {
    assertFalse(Checksums.luhn(digits));
  }

  @Test
  void luhnDoublesEverySecondDigitFromTheRightAndSubtractsNineFromAnyOverNine() {
    assertTrue(Checksums.luhn("59"));
    assertFalse(Checksums.luhn("95"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"GB82WEST12345698765432", "DE89370400440532013000", "AB8812345678"})
  void ibanMod97AcceptsValidIbans(String iban) {
    assertTrue(Checksums.ibanMod97(iban));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"GB83WEST12345698765432", "GB82WEST12345698765423", "DE89370400440532013001"})
  void ibanMod97RejectsAWrongCheckOrBban(String iban) {
    assertFalse(Checksums.ibanMod97(iban));
  }

  @Test
  void ibanMod97ReadsLettersAsTenToThirtyFive() {
    assertTrue(Checksums.ibanMod97("GB82WEST12345698765432"));
    assertFalse(Checksums.ibanMod97("GB82WEST12345698765432".replace('W', 'X')));
  }

  @ParameterizedTest
  @ValueSource(strings = {"021000021", "011000015", "026009593", "121000358", "322271627"})
  void abaRoutingAcceptsValidNumbers(String digits) {
    assertTrue(Checksums.abaRouting(digits));
  }

  @ParameterizedTest
  @ValueSource(strings = {"021000022", "021000020", "123456789"})
  void abaRoutingRejectsAWrongCheckDigit(String digits) {
    assertFalse(Checksums.abaRouting(digits));
  }

  @Test
  void abaRoutingWeightsPositionsThreeSevenOne() {
    assertTrue(Checksums.abaRouting("100000007"));
    assertTrue(Checksums.abaRouting("010000003"));
    assertTrue(Checksums.abaRouting("001000009"));
    assertFalse(Checksums.abaRouting("000000001"));
  }
}
