/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.standardapplied.helios.core.cloak.Detection;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ExtendedPatternsTest {

  private static final int ONE_MEGABYTE = 1 << 20;
  private static final long SMALL_STACK_BYTES = 256 * 1024;

  private static List<String> found(String text) {
    return ExtendedPatterns.detector().detect(text).stream()
        .map(d -> d.label() + "=" + text.substring(d.start(), d.end()))
        .toList();
  }

  private static void assertFinds(String label, String value, String text) {
    assertEquals(List.of(label + "=" + value), found(text));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "03/14/1987",
        "3/4/87",
        "14.03.1987",
        "1987-03-14",
        "03-14-1987",
        "19870314",
        "31/12/2020"
      })
  void numericDatesAreFound(String date) {
    assertFinds("DATE", date, "born " + date + " in town");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "13/13/2020",
        "00/05/2020",
        "1987-13-14",
        "3/4/1850",
        "19871314",
        "20230231",
        "10.1.2.2024",
        "12/05/2020/7",
        "1987",
        "March"
      })
  void implausibleNumericDatesAreIgnored(String text) {
    assertEquals(List.of(), found("see " + text + " here"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "March 14, 1987",
        "14 March 1987",
        "Mar 14, 1987",
        "Mar. 14 1987",
        "14th of March 1987",
        "MARCH 14, 1987",
        "march 14, 1987",
        "14 de marzo de 1987",
        "14 de Marzo",
        "marzo de 1987",
        "August 2026",
        "May 5",
        "Sept 3, 2019"
      })
  void dateWordsAreFound(String date) {
    assertFinds("DATE", date, "on " + date + ".");
  }

  @ParameterizedTest
  @ValueSource(strings = {"March 32, 1987", "may 2026 is", "I may 5 times", "Marketing 5", "Mar"})
  void notDatesAreIgnored(String text) {
    assertEquals(List.of(), found("x " + text));
  }

  @Test
  void aMonthAloneOrABareYearIsNotADate() {
    assertEquals(List.of(), found("In 1987 the March was long, said enero."));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"https://portal.example.com/a?b=c&d=e", "http://x.io/p", "www.example.org/page"})
  void urlsAreFoundWithoutTrailingPunctuation(String url) {
    assertFinds("URL", url, "see " + url + ").");
  }

  @Test
  void aUrlInsideAnEmailIsNotSeparatelyFound() {
    assertEquals(List.of("EMAIL=a@www.example.org"), found("a@www.example.org"));
  }

  @Test
  void anEinIsFound() {
    assertFinds("TAX_ID", "12-3456789", "EIN holder 12-3456789 filed");
  }

  @ParameterizedTest
  @ValueSource(strings = {"1-23456789", "123-4567890", "12-345678", "12-34567890", "x12-3456789"})
  void notEinsAreIgnored(String text) {
    assertEquals(List.of(), found("see " + text + " ok"));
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

  @Test
  void aSecretNeedsNoDigit() {
    assertFinds("SECRET", "correcthorse", "password: correcthorse.");
  }

  @Test
  void aSecretStopsAtEightyCharacters() {
    assertFinds("SECRET", "a".repeat(80), "token: " + "a".repeat(100));
  }

  @Test
  void theCueItselfIsNotDetected() {
    assertEquals(
        List.of(new Detection(5, 13, "CASE_NUMBER")),
        ExtendedPatterns.detector().detect("Case 12345678"));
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

  @Test
  void everyPatternIsSafeOnOneMegabyteOnASmallStack() throws InterruptedException {
    var failure = new AtomicReference<Throwable>();
    var thread =
        new Thread(
            null,
            () -> {
              try {
                for (var text : hostileTexts()) {
                  ExtendedPatterns.detector().detect(text);
                }
              } catch (Throwable thrown) {
                failure.set(thrown);
              }
            },
            "small-stack-detect",
            SMALL_STACK_BYTES);
    thread.start();
    thread.join();
    assertNull(failure.get(), () -> "detect failed: " + failure.get());
  }

  private static List<String> hostileTexts() {
    return List.of(
        "a1 ".repeat(ONE_MEGABYTE / 3),
        "case: " + "1".repeat(ONE_MEGABYTE),
        "mrn - no. is of # ".repeat(ONE_MEGABYTE / 18),
        "password: ".repeat(ONE_MEGABYTE / 10),
        "1/".repeat(ONE_MEGABYTE / 2),
        "March ".repeat(ONE_MEGABYTE / 6),
        "14 de ".repeat(ONE_MEGABYTE / 6),
        "http://" + "a".repeat(ONE_MEGABYTE),
        "www.".repeat(ONE_MEGABYTE / 4),
        "12-".repeat(ONE_MEGABYTE / 3),
        "12345678".repeat(ONE_MEGABYTE / 8));
  }
}
