/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.test.Await;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StandardIdentifierTest {

  private static final int ONE_MEGABYTE = 1 << 20;
  private static final long SMALL_STACK_BYTES = 256 * 1024;

  private static List<String> found(String text) {
    return PatternDetector.standard().detect(text).stream()
        .map(d -> d.label() + "=" + text.substring(d.start(), d.end()))
        .toList();
  }

  private static void assertFinds(String label, String value, String text) {
    assertEquals(List.of(label + "=" + value), found(text));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "MRN: 00481726",
        "mrn #00481726",
        "Medical Record No. 00481726",
        "Patient ID is 00481726",
        "chart 00481726",
        "Encounter number: 00481726",
        "Accession - 00481726"
      })
  void medicalRecordNumbersFollowTheirCues(String text) {
    assertFinds("MEDICAL_RECORD_NUMBER", "00481726", text);
  }

  @Test
  void aMedicalRecordNumberMayHaveInnerDashesAndSpaces() {
    assertFinds("MEDICAL_RECORD_NUMBER", "MR-2231 8890/A", "MRN: MR-2231 8890/A.");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Member ID: XJH123456789",
        "Subscriber No. XJH123456789",
        "policy number is XJH123456789",
        "Group: XJH123456789",
        "Beneficiary XJH123456789",
        "Plan ID XJH123456789",
        "insurance id: XJH123456789",
        "Medicare ID: XJH123456789",
        "MBI XJH123456789"
      })
  void healthPlanIdsFollowTheirCues(String text) {
    assertFinds("HEALTH_PLAN_ID", "XJH123456789", text);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Case No. 2024-CV-00123",
        "Docket: 2024-CV-00123",
        "claim # 2024-CV-00123",
        "Matter number 2024-CV-00123",
        "file 2024-CV-00123",
        "Civil Action No. 2024-CV-00123",
        "Index No: 2024-CV-00123",
        "Authorization: 2024-CV-00123",
        "Ref. 2024-CV-00123"
      })
  void caseNumbersFollowTheirCues(String text) {
    assertFinds("CASE_NUMBER", "2024-CV-00123", text);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "License No. D1234567",
        "licence: D1234567",
        "NPI: D1234567",
        "DEA D1234567",
        "Bar No. D1234567",
        "Passport D1234567",
        "driver's license D1234567",
        "DL: D1234567",
        "Registration number D1234567"
      })
  void licenseNumbersFollowTheirCues(String text) {
    assertFinds("LICENSE_NUMBER", "D1234567", text);
  }

  @ParameterizedTest
  @ValueSource(strings = {"Account No. 4400112233", "acct: 4400112233", "IBAN 4400112233"})
  void accountNumbersFollowTheirCues(String text) {
    assertFinds("ACCOUNT_NUMBER", "4400112233", text);
  }

  @ParameterizedTest
  @ValueSource(strings = {"TIN: 9988776655", "Tax ID 9988776655", "VAT No. 9988776655"})
  void taxIdsFollowTheirCues(String text) {
    assertFinds("TAX_ID", "9988776655", text);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Serial: SN8841ZK",
        "S/N SN8841ZK",
        "VIN SN8841ZK",
        "plate: SN8841ZK",
        "IMEI SN8841ZK",
        "Device ID SN8841ZK",
        "Lot # SN8841ZK"
      })
  void deviceIdsFollowTheirCues(String text) {
    assertFinds("DEVICE_ID", "SN8841ZK", text);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "password: hunter2!x",
        "Password is hunter2!x",
        "pwd=hunter2!x",
        "API key: hunter2!x",
        "token hunter2!x",
        "Bearer hunter2!x",
        "secret: \"hunter2!x\""
      })
  void secretsFollowTheirCues(String text) {
    assertFinds("SECRET", "hunter2!x", text);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "the token expired yesterday",
        "password required to continue",
        "password: correcthorse.",
        "our secret santa list",
        "the API key rotation policy"
      })
  void aWordWithoutADigitAfterASecretCueIsProseNotASecret(String text) {
    assertEquals(
        List.of(),
        PatternDetector.newBuilder()
            .withStandardIdentifier(StandardIdentifier.SECRET)
            .build()
            .detect(text));
  }

  @Test
  void aSecretStopsAtEightyCharacters() {
    assertFinds("SECRET", "7" + "a".repeat(79), "token: 7" + "a".repeat(100));
  }

  @Test
  void theCueItselfIsNotDetected() {
    assertEquals(
        List.of(new Detection(5, 13, "CASE_NUMBER")),
        PatternDetector.standard().detect("Case 12345678"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Case closed on Friday",
        "case 123",
        "case12345678",
        "the file is large",
        "Member Smith-Jones",
        "chart: 123456789012345678901234567890123",
        "Ref: ABCDEFGH"
      })
  void identifiersWithoutADigitOrACueAreIgnored(String text) {
    assertEquals(List.of(), found(text));
  }

  @Test
  void anIdentifierWithoutACueIsIgnored() {
    assertEquals(List.of(), found("The value D1234567 is unrelated."));
  }

  @Test
  void cuesMatchOnlyAtAWordBoundary() {
    assertEquals(List.of(), found("lowercase 12345678 and showcase: 12345678"));
  }

  @Test
  void theStandardPatternsStayInForce() {
    assertFinds("EMAIL", "a@b.io", "mail a@b.io now");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "client_secret=hunter2!x",
        "api.key: hunter2!x",
        "X-Api-Key=hunter2!x",
        "api_key = hunter2!x",
        "apikey: hunter2!x",
        "DB_PASSWORD=hunter2!x"
      })
  void aCueInAConfigurationKeyIsFound(String text) {
    assertFinds("SECRET", "hunter2!x", text);
  }

  @Test
  void aFederalDocketKeepsItsColon() {
    assertFinds("CASE_NUMBER", "1:26-cv-00412-GBW", "Case No. 1:26-cv-00412-GBW was filed");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"MRN code: 00481726", "MRN report 00481726", "MRN no. number id 00481726"})
  void fillerWordsMayStandBetweenCueAndIdentifier(String text) {
    assertFinds("MEDICAL_RECORD_NUMBER", "00481726", text);
  }

  @ParameterizedTest
  @ValueSource(strings = {"MRN ref no 00481726", "MRN reference number: 00481726"})
  void refAndReferenceAreFillerWords(String text) {
    var detector =
        PatternDetector.newBuilder()
            .withStandardIdentifier(StandardIdentifier.MEDICAL_RECORD_NUMBER)
            .build();
    var start = text.indexOf("00481726");
    assertEquals(
        List.of(new Detection(start, start + 8, "MEDICAL_RECORD_NUMBER")), detector.detect(text));
  }

  @Test
  void fourFillerWordsAreTooMany() {
    assertEquals(List.of(), found("MRN no number id code 00481726"));
  }

  @Test
  void aClaimNumberFollowsClm() {
    assertFinds("CASE_NUMBER", "88441120", "CLM 88441120");
  }

  @Test
  void anIdentifierMayBeTheWholeOfItsLine() {
    assertFinds("DEVICE_ID", "SN8841ZK", "Serial: SN8841ZK");
  }

  @Test
  void withStandardIdentifierAddsOnlyThatIdentifier() {
    var detector =
        PatternDetector.newBuilder().withStandardIdentifier(StandardIdentifier.TAX_ID).build();
    assertEquals(
        List.of(new Detection(7, 17, "TAX_ID")),
        detector.detect("EIN is 9988776655, MRN 12345678"));
  }

  @Test
  void withStandardIdentifierRejectsNull() {
    var builder = PatternDetector.newBuilder();
    assertEquals(
        "identifier must not be null",
        assertThrows(NullPointerException.class, () -> builder.withStandardIdentifier(null))
            .getMessage());
  }

  @Test
  void withIdentifierAfterFindsTheIdentifierOnly() {
    var detector =
        PatternDetector.newBuilder().withIdentifierAfter("BOOKING", "booking ref", "pnr").build();
    assertEquals(
        List.of(new Detection(13, 19, "BOOKING"), new Detection(33, 39, "BOOKING")),
        detector.detect("Booking ref: AB12CD and then PNR=XY98ZW."));
  }

  @Test
  void withIdentifierAfterMatchesCuesWhateverTheirCase() {
    var detector = PatternDetector.newBuilder().withIdentifierAfter("BOOKING", "Booking").build();
    assertEquals(List.of(new Detection(8, 14, "BOOKING")), detector.detect("BOOKING ab12cd"));
  }

  @Test
  void aSpaceInACueMatchesAnUnderscoreAndAnApostropheMatchesATypographicOne() {
    var detector =
        PatternDetector.newBuilder().withIdentifierAfter("PASS", "driver's pass", "my id").build();
    assertEquals(
        List.of(new Detection(14, 20, "PASS"), new Detection(27, 33, "PASS")),
        detector.detect("Driver\u2019s pass AB12CD my_id=XY98ZW"));
  }

  @Test
  void aCueIsQuotedNotInterpretedAsAPattern() {
    var detector = PatternDetector.newBuilder().withIdentifierAfter("REF", "a.b").build();
    assertEquals(List.of(), detector.detect("axb 12345678"));
  }

  @Test
  void withIdentifierAfterNeedsADigitInTheIdentifier() {
    var detector = PatternDetector.newBuilder().withIdentifierAfter("BOOKING", "booking").build();
    assertEquals(List.of(), detector.detect("booking: abcdef"));
  }

  @Test
  void withIdentifierAfterRejectsAnInvalidLabel() {
    var builder = PatternDetector.newBuilder();
    assertThrows(IllegalArgumentException.class, () -> builder.withIdentifierAfter("a b", "x"));
  }

  @Test
  void withIdentifierAfterRejectsMissingCues() {
    var builder = PatternDetector.newBuilder();
    assertEquals(
        "at least one cue is required",
        assertThrows(IllegalArgumentException.class, () -> builder.withIdentifierAfter("REF"))
            .getMessage());
    assertThrows(
        NullPointerException.class, () -> builder.withIdentifierAfter("REF", (String[]) null));
    assertThrows(
        NullPointerException.class, () -> builder.withIdentifierAfter("REF", (String) null));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "  ", "a(b", "a|b", "a\\b", "a*", "a_b", ".", " - "})
  void withIdentifierAfterRejectsAnUnsafeCue(String cue) {
    var builder = PatternDetector.newBuilder();
    assertThrows(IllegalArgumentException.class, () -> builder.withIdentifierAfter("REF", cue));
  }

  @Test
  void withIdentifierAfterRejectsACueOfFortyOneCharacters() {
    var builder = PatternDetector.newBuilder();
    var cue = "x".repeat(41);
    assertThrows(IllegalArgumentException.class, () -> builder.withIdentifierAfter("REF", cue));
  }

  @Test
  void withIdentifierAfterAcceptsACueOfFortyCharacters() {
    var cue = "x".repeat(40);
    var detector = PatternDetector.newBuilder().withIdentifierAfter("REF", cue).build();
    assertEquals(List.of(new Detection(41, 49, "REF")), detector.detect(cue + " 12345678"));
  }

  private static List<String> hostileTexts() {
    return List.of(
        "a1 ".repeat(ONE_MEGABYTE / 3),
        "case: " + "1".repeat(ONE_MEGABYTE),
        "mrn - no. is of # ".repeat(ONE_MEGABYTE / 18),
        "mrn no number id code ref report ".repeat(ONE_MEGABYTE / 33),
        "password: ".repeat(ONE_MEGABYTE / 10),
        "client_secret=".repeat(ONE_MEGABYTE / 14),
        "Case No. 1:2:3:4:5:6:".repeat(ONE_MEGABYTE / 21),
        "1/".repeat(ONE_MEGABYTE / 2),
        "http://" + "a".repeat(ONE_MEGABYTE),
        "www.".repeat(ONE_MEGABYTE / 4),
        "12-".repeat(ONE_MEGABYTE / 3),
        "12345678".repeat(ONE_MEGABYTE / 8));
  }

  @Test
  void standardScansHostileMegabytesOnASmallStack() {
    var failure = new AtomicReference<Throwable>();
    var thread =
        new Thread(
            null,
            () -> {
              try {
                for (var text : hostileTexts()) {
                  PatternDetector.standard().detect(text);
                }
              } catch (Throwable thrown) {
                failure.set(thrown);
              }
            },
            "small-stack-detect",
            SMALL_STACK_BYTES);
    thread.start();
    Await.termination("detect on a small stack", thread);
    assertNull(failure.get(), () -> "detect failed: " + failure.get());
  }
}
