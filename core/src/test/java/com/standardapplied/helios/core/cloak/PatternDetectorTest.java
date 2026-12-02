/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.test.Await;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class PatternDetectorTest {

  private static final int ONE_MEGABYTE = 1 << 20;
  private static final long SMALL_STACK_BYTES = 256 * 1024;

  private static PatternDetector only(StandardPattern pattern) {
    return PatternDetector.newBuilder().withStandardPattern(pattern).build();
  }

  private static Detection span(String text, String value, StandardPattern pattern) {
    var start = text.indexOf(value);
    return new Detection(start, start + value.length(), pattern.name());
  }

  private static void assertDetectsWhole(StandardPattern pattern, String value) {
    assertEquals(
        List.of(new Detection(0, value.length(), pattern.name())), only(pattern).detect(value));
  }

  private static void assertDetectsNothing(StandardPattern pattern, String text) {
    assertEquals(List.of(), only(pattern).detect(text));
  }

  private static void assertDetectsOnlyValueIn(StandardPattern pattern, String text, String value) {
    assertEquals(List.of(span(text, value, pattern)), only(pattern).detect(text));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "john.doe+tag@example.co.uk",
        "a@bc.io",
        "first_last%x@sub.domain-1.example.org",
        "-a-@x.com"
      })
  void emailAcceptsCommonForms(String email) {
    assertDetectsWhole(StandardPattern.EMAIL, email);
  }

  @Test
  void emailAcceptsTheLongestLocalPart() {
    assertDetectsWhole(StandardPattern.EMAIL, "a".repeat(64) + "@example.com");
  }

  @Test
  void emailRejectsALocalPartOfSixtyFiveCharacters() {
    assertDetectsNothing(StandardPattern.EMAIL, "a".repeat(65) + "@example.com");
  }

  @Test
  void emailLeavesALeadingDotOutOfTheLocalPart() {
    assertDetectsOnlyValueIn(StandardPattern.EMAIL, ".john@example.com", "john@example.com");
  }

  @Test
  void emailLeavesATrailingDotOfTheLocalPartOutAndRejectsIt() {
    assertDetectsNothing(StandardPattern.EMAIL, "john.@example.com");
  }

  @Test
  void emailRejectsASingleLabelDomain() {
    assertDetectsNothing(StandardPattern.EMAIL, "john@localhost");
  }

  @Test
  void emailRejectsANumericTopLevelLabel() {
    assertDetectsNothing(StandardPattern.EMAIL, "john@example.123");
  }

  @Test
  void emailRejectsAOneLetterTopLevelLabel() {
    assertDetectsNothing(StandardPattern.EMAIL, "john@example.c");
  }

  @Test
  void emailRejectsAnOverlongDomainLabel() {
    assertDetectsNothing(StandardPattern.EMAIL, "john@" + "a".repeat(64) + ".com");
  }

  @ParameterizedTest
  @ValueSource(strings = {"Mail john@example.com.", "(john@example.com)", "john@example.com, ok"})
  void emailStopsBeforeTrailingPunctuation(String text) {
    assertDetectsOnlyValueIn(StandardPattern.EMAIL, text, "john@example.com");
  }

  @Test
  void emailIsNotGluedToALetterOrDigitOnEitherSide() {
    assertDetectsNothing(StandardPattern.EMAIL, "john@example.com1");
  }

  @Test
  void emailTakesTheLocalPartAfterAnEarlierAtSign() {
    assertDetectsOnlyValueIn(StandardPattern.EMAIL, "a@b@example.com", "b@example.com");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "(415) 555-2671",
        "(415)555-2671",
        "415-555-2671",
        "415.555.2671",
        "415 555 2671",
        "415555-2671",
        "415-555 2671",
        "1-415-555-2671",
        "1 (415) 555-2671",
        "+1 415 555 2671",
        "+1 (415) 555-2671",
        "+1-415-555-2671",
        "+14155552671",
        "+1(415)5552671"
      })
  void phoneAcceptsNorthAmericanForms(String phone) {
    assertDetectsWhole(StandardPattern.PHONE, phone);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "+44 20 7946 0958",
        "+442079460958",
        "+49-30-901820",
        "+12345678",
        "+123456789012345"
      })
  void phoneAcceptsInternationalE164(String phone) {
    assertDetectsWhole(StandardPattern.PHONE, phone);
  }

  @Test
  void phoneRejectsABareTenDigitRun() {
    assertDetectsNothing(StandardPattern.PHONE, "4155552671");
  }

  @Test
  void phoneRejectsABareElevenDigitRunWithOne() {
    assertDetectsNothing(StandardPattern.PHONE, "14155552671");
  }

  @ParameterizedTest
  @ValueSource(strings = {"115-555-2671", "(015) 555-2671", "415-155-2671", "415-055-2671"})
  void phoneRejectsAnAreaCodeOrExchangeStartingWithZeroOrOne(String text) {
    assertDetectsNothing(StandardPattern.PHONE, text);
  }

  @Test
  void phoneRejectsMixedSeparatorCharactersOnlyWhenNotASingleOne() {
    assertDetectsNothing(StandardPattern.PHONE, "415--555--2671");
  }

  @Test
  void phoneRejectsAnInternationalNumberStartingWithZero() {
    assertDetectsNothing(StandardPattern.PHONE, "+0442079460958");
  }

  @Test
  void phoneRejectsAnInternationalNumberOfSevenDigits() {
    assertDetectsNothing(StandardPattern.PHONE, "+1234567");
  }

  @Test
  void phoneRejectsAnInternationalNumberOfSixteenDigits() {
    assertDetectsNothing(StandardPattern.PHONE, "+1234567890123456");
  }

  @Test
  void phoneLeavesATrailingSeparatorOut() {
    assertDetectsOnlyValueIn(StandardPattern.PHONE, "call +442079460958- now", "+442079460958");
  }

  @ParameterizedTest
  @ValueSource(strings = {"Call 415-555-2671.", "(415-555-2671)", "tel:415-555-2671;"})
  void phoneIsFoundNextToPunctuation(String text) {
    assertDetectsOnlyValueIn(StandardPattern.PHONE, text, "415-555-2671");
  }

  @Test
  void phoneIsNotGluedToALetterOrDigitOnEitherSide() {
    assertDetectsNothing(StandardPattern.PHONE, "x415-555-2671");
    assertDetectsNothing(StandardPattern.PHONE, "415-555-2671x");
    assertDetectsNothing(StandardPattern.PHONE, "415-555-26713");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"078-05-1120", "078 05 1120", "899-99-9999", "001-01-0001", "665-12-3456"})
  void ssnAcceptsHyphenOrSpaceSeparatedForms(String ssn) {
    assertDetectsWhole(StandardPattern.SSN, ssn);
  }

  @Test
  void ssnRejectsNoSeparator() {
    assertDetectsNothing(StandardPattern.SSN, "078051120");
  }

  @Test
  void ssnRejectsMixedSeparators() {
    assertDetectsNothing(StandardPattern.SSN, "078-05 1120");
    assertDetectsNothing(StandardPattern.SSN, "078 05-1120");
  }

  @ParameterizedTest
  @ValueSource(strings = {"000-12-3456", "666-12-3456", "900-12-3456", "987-65-4321"})
  void ssnRejectsAreasZeroSixSixSixAndNines(String text) {
    assertDetectsNothing(StandardPattern.SSN, text);
  }

  @Test
  void ssnRejectsGroupZero() {
    assertDetectsNothing(StandardPattern.SSN, "123-00-4567");
  }

  @Test
  void ssnRejectsSerialZero() {
    assertDetectsNothing(StandardPattern.SSN, "123-45-0000");
  }

  @Test
  void ssnIsFoundNextToPunctuationAndTextEnds() {
    assertDetectsOnlyValueIn(StandardPattern.SSN, "SSN: 078-05-1120.", "078-05-1120");
    assertDetectsOnlyValueIn(StandardPattern.SSN, "(078-05-1120)", "078-05-1120");
  }

  @Test
  void ssnIsNotGluedToALetterOrDigitOnEitherSide() {
    assertDetectsNothing(StandardPattern.SSN, "9078-05-1120");
    assertDetectsNothing(StandardPattern.SSN, "078-05-11203");
    assertDetectsNothing(StandardPattern.SSN, "a078-05-1120");
    assertDetectsNothing(StandardPattern.SSN, "078-05-1120a");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "4111 1111 1111 1111",
        "4111-1111-1111-1111",
        "4111111111111111",
        "3782 822463 10005",
        "4222222222222",
        "6304000000000000000",
        "4111 1111-1111 1111"
      })
  void paymentCardAcceptsLuhnValidNumbersOfThirteenToNineteenDigits(String card) {
    assertDetectsWhole(StandardPattern.PAYMENT_CARD, card);
  }

  @Test
  void paymentCardRejectsALuhnFailure() {
    assertDetectsNothing(StandardPattern.PAYMENT_CARD, "4111 1111 1111 1112");
  }

  @Test
  void paymentCardRejectsARunOfIdenticalDigits() {
    assertDetectsNothing(StandardPattern.PAYMENT_CARD, "0000 0000 0000 0000");
    assertDetectsNothing(StandardPattern.PAYMENT_CARD, "0000000000000000");
  }

  @Test
  void paymentCardRejectsTwelveDigits() {
    assertDetectsNothing(StandardPattern.PAYMENT_CARD, "411111111111");
  }

  @Test
  void paymentCardRejectsTwentyDigits() {
    assertDetectsNothing(StandardPattern.PAYMENT_CARD, "41111111111111111111");
  }

  @Test
  void paymentCardRejectsDoubleSeparators() {
    assertDetectsNothing(StandardPattern.PAYMENT_CARD, "4111  1111  1111  1111");
  }

  @Test
  void paymentCardIsFoundAfterRejectedDigitGroups() {
    var text = "order 12 4111 1111 1111 1111";
    assertDetectsOnlyValueIn(StandardPattern.PAYMENT_CARD, text, "4111 1111 1111 1111");
  }

  @Test
  void paymentCardIsFoundNextToPunctuation() {
    assertDetectsOnlyValueIn(
        StandardPattern.PAYMENT_CARD, "card: 4111 1111 1111 1111.", "4111 1111 1111 1111");
  }

  @Test
  void paymentCardIsNotGluedToALetter() {
    assertDetectsNothing(StandardPattern.PAYMENT_CARD, "x4111111111111111");
    assertDetectsNothing(StandardPattern.PAYMENT_CARD, "4111111111111111x");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "GB82 WEST 1234 5698 7654 32",
        "GB82WEST12345698765432",
        "DE89 3704 0044 0532 0130 00",
        "AB88 1234 5678",
        "AB18 1234 5678 90"
      })
  void ibanAcceptsValidIbansGroupedOrCompact(String iban) {
    var length = iban.replace(" ", "").length();
    var expected =
        length >= 15 ? List.of(new Detection(0, iban.length(), "IBAN")) : List.<Detection>of();
    assertEquals(expected, only(StandardPattern.IBAN).detect(iban));
  }

  @Test
  void ibanAcceptsTheLongestLength() {
    assertDetectsWhole(StandardPattern.IBAN, "AB26 1234 5678 9012 3456 7890 1234 5678 90");
  }

  @Test
  void ibanRejectsAWrongCheckDigit() {
    assertDetectsNothing(StandardPattern.IBAN, "GB83 WEST 1234 5698 7654 32");
  }

  @Test
  void ibanRejectsMoreThanThirtyFourCharacters() {
    assertDetectsNothing(StandardPattern.IBAN, "AB70 1234 5678 9012 3456 7890 1234 5678 901");
  }

  @Test
  void ibanRejectsFewerThanFifteenCharacters() {
    assertDetectsNothing(StandardPattern.IBAN, "AB88 1234 5678");
    assertDetectsNothing(StandardPattern.IBAN, "AB18 1234 5678 90");
  }

  @Test
  void ibanRejectsLowerCase() {
    assertDetectsNothing(StandardPattern.IBAN, "gb82 west 1234 5698 7654 32");
  }

  @Test
  void ibanIsFoundNextToPunctuation() {
    assertDetectsOnlyValueIn(
        StandardPattern.IBAN, "IBAN: GB82 WEST 1234 5698 7654 32.", "GB82 WEST 1234 5698 7654 32");
  }

  @Test
  void ibanIsNotGluedToALetterOrDigit() {
    assertDetectsNothing(StandardPattern.IBAN, "XGB82WEST12345698765432");
    assertDetectsNothing(StandardPattern.IBAN, "GB82WEST123456987654321");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "021000021",
        "000000013",
        "010000003",
        "120000003",
        "210000007",
        "320000007",
        "610000005",
        "720000005",
        "800000006"
      })
  void routingNumberAcceptsEveryAllowedPrefixRange(String number) {
    assertDetectsWhole(StandardPattern.ROUTING_NUMBER, number);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "130000006",
        "200000004",
        "330000000",
        "600000002",
        "730000008",
        "810000009",
        "990000000"
      })
  void routingNumberRejectsPrefixesOutsideTheAllowedRanges(String number) {
    assertDetectsNothing(StandardPattern.ROUTING_NUMBER, number);
  }

  @Test
  void routingNumberRejectsAChecksumFailure() {
    assertDetectsNothing(StandardPattern.ROUTING_NUMBER, "021000022");
  }

  @Test
  void routingNumberRejectsAllZeros() {
    assertDetectsNothing(StandardPattern.ROUTING_NUMBER, "000000000");
  }

  @Test
  void routingNumberRejectsEightAndTenDigits() {
    assertDetectsNothing(StandardPattern.ROUTING_NUMBER, "02100002");
    assertDetectsNothing(StandardPattern.ROUTING_NUMBER, "0210000210");
  }

  @Test
  void routingNumberIsFoundNextToPunctuation() {
    assertDetectsOnlyValueIn(StandardPattern.ROUTING_NUMBER, "ABA 021000021.", "021000021");
    assertDetectsOnlyValueIn(StandardPattern.ROUTING_NUMBER, "(021000021)", "021000021");
  }

  @Test
  void routingNumberIsNotGluedToALetterOrDigit() {
    assertDetectsNothing(StandardPattern.ROUTING_NUMBER, "a021000021");
    assertDetectsNothing(StandardPattern.ROUTING_NUMBER, "021000021b");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"192.168.0.1", "255.255.255.255", "0.0.0.0", "10.20.30.40", "199.249.200.100"})
  void ipAddressAcceptsDottedQuads(String ip) {
    assertDetectsWhole(StandardPattern.IP_ADDRESS, ip);
  }

  @ParameterizedTest
  @ValueSource(strings = {"256.1.1.1", "1.1.1.256", "1.300.1.1", "1.1.1.999"})
  void ipAddressRejectsOctetsAbove255(String text) {
    assertDetectsNothing(StandardPattern.IP_ADDRESS, text);
  }

  @ParameterizedTest
  @ValueSource(strings = {"01.2.3.4", "1.2.3.04", "1.02.3.4", "001.2.3.4"})
  void ipAddressRejectsLeadingZeros(String text) {
    assertDetectsNothing(StandardPattern.IP_ADDRESS, text);
  }

  @ParameterizedTest
  @ValueSource(strings = {"1.2.3.4.5", "10.0.0.1.2", "1.2.3.4.5.6", "0.1.2.3.4"})
  void ipAddressRejectsLongerDottedRuns(String text) {
    assertDetectsNothing(StandardPattern.IP_ADDRESS, text);
  }

  @Test
  void ipAddressRejectsThreeOctets() {
    assertDetectsNothing(StandardPattern.IP_ADDRESS, "1.2.3");
  }

  @Test
  void ipAddressIsFoundNextToPunctuation() {
    assertDetectsOnlyValueIn(StandardPattern.IP_ADDRESS, "host 8.8.8.8.", "8.8.8.8");
    assertDetectsOnlyValueIn(StandardPattern.IP_ADDRESS, "(8.8.8.8)", "8.8.8.8");
    assertDetectsOnlyValueIn(StandardPattern.IP_ADDRESS, "8.8.8.8:53", "8.8.8.8");
  }

  @Test
  void ipAddressIsNotGluedToALetterOrDigit() {
    assertDetectsNothing(StandardPattern.IP_ADDRESS, "x8.8.8.8");
    assertDetectsNothing(StandardPattern.IP_ADDRESS, "8.8.8.8x");
    assertDetectsNothing(StandardPattern.IP_ADDRESS, "v1.2.3.4a");
  }

  @Test
  void standardFindsEveryKindInOneTextInOrder() {
    var text =
        "mail me@example.com, call +1 415 555 2671, ssn 078-05-1120, card 4111 1111 1111 1111,"
            + " iban GB82 WEST 1234 5698 7654 32, aba 021000021, host 8.8.8.8";
    var expected =
        List.of(
            span(text, "me@example.com", StandardPattern.EMAIL),
            span(text, "+1 415 555 2671", StandardPattern.PHONE),
            span(text, "078-05-1120", StandardPattern.SSN),
            span(text, "4111 1111 1111 1111", StandardPattern.PAYMENT_CARD),
            new Detection(91, 95, "ACCOUNT_NUMBER"),
            span(text, "GB82 WEST 1234 5698 7654 32", StandardPattern.IBAN),
            span(text, "021000021", StandardPattern.ROUTING_NUMBER),
            span(text, "8.8.8.8", StandardPattern.IP_ADDRESS));
    assertEquals(expected, PatternDetector.standard().detect(text));
  }

  @Test
  void standardFindsSeveralValuesOfOneKind() {
    var text = "a@b.com and c@d.org";
    assertEquals(
        List.of(
            span(text, "a@b.com", StandardPattern.EMAIL),
            span(text, "c@d.org", StandardPattern.EMAIL)),
        PatternDetector.standard().detect(text));
  }

  @Test
  void standardFindsNothingInPlainText() {
    assertEquals(List.of(), PatternDetector.standard().detect("Nothing sensitive here, 2026."));
  }

  @Test
  void detectionsOfDifferentPatternsOverlapAndAreOrderedByStartThenEnd() {
    var detector =
        PatternDetector.newBuilder()
            .withStandardPattern(StandardPattern.SSN)
            .withPattern("DIGITS", Pattern.compile("\\d{3}"))
            .build();
    assertEquals(
        List.of(
            new Detection(0, 3, "DIGITS"),
            new Detection(0, 11, "SSN"),
            new Detection(7, 10, "DIGITS")),
        detector.detect("078-05-1120"));
  }

  @Test
  void detectReturnsAnUnmodifiableList() {
    var detections = PatternDetector.standard().detect("8.8.8.8");
    assertThrows(UnsupportedOperationException.class, () -> detections.add(detections.get(0)));
  }

  @Test
  void detectRejectsNull() {
    var detector = PatternDetector.standard();
    assertEquals(
        "text must not be null",
        assertThrows(NullPointerException.class, () -> detector.detect(null)).getMessage());
  }

  @Test
  void customPatternReportsEveryMatchUnderItsLabel() {
    var detector =
        PatternDetector.newBuilder()
            .withPattern("MEDICAL_RECORD_NUMBER", Pattern.compile("MRN-\\d{6}+"))
            .build();
    var text = "MRN-123456 then MRN-654321";
    assertEquals(
        List.of(
            new Detection(0, 10, "MEDICAL_RECORD_NUMBER"),
            new Detection(16, 26, "MEDICAL_RECORD_NUMBER")),
        detector.detect(text));
  }

  @Test
  void customPatternCheckRejectsMatchesItDoesNotAccept() {
    var detector =
        PatternDetector.newBuilder()
            .withPattern("FOUR", Pattern.compile("\\d++"), text -> text.length() == 4)
            .build();
    assertEquals(List.of(new Detection(4, 8, "FOUR")), detector.detect("123 5678 90"));
  }

  @Test
  void aRejectedMatchGivesWayToTheLongestShorterMatchThatPasses() {
    var detector =
        PatternDetector.newBuilder()
            .withPattern("PAIR", Pattern.compile("\\d+"), text -> text.length() == 2)
            .build();
    assertEquals(
        List.of(new Detection(0, 2, "PAIR"), new Detection(2, 4, "PAIR")),
        detector.detect("12345"));
  }

  @Test
  void whenNoShorterMatchPassesScanningResumesOneCharacterAfterTheStart() {
    var detector =
        PatternDetector.newBuilder()
            .withPattern("TAIL", Pattern.compile("\\d+"), "23"::equals)
            .build();
    assertEquals(List.of(new Detection(1, 3, "TAIL")), detector.detect("123"));
  }

  @Test
  void aZeroLengthMatchIsIgnored() {
    var detector = PatternDetector.newBuilder().withPattern("X_RUN", Pattern.compile("x*")).build();
    assertEquals(List.of(new Detection(1, 3, "X_RUN")), detector.detect("axxb"));
  }

  @Test
  void aMatchEndingTheTextIsFound() {
    var detector = PatternDetector.newBuilder().withPattern("TAIL", Pattern.compile("b$")).build();
    assertEquals(List.of(new Detection(1, 2, "TAIL")), detector.detect("ab"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"email", "EMAIL_", "_EMAIL", "TWO__WORDS", "WITH1DIGIT", "", " "})
  void customPatternRejectsABadLabelWhenAdded(String label) {
    var builder = PatternDetector.newBuilder();
    var pattern = Pattern.compile("x");
    assertThrows(IllegalArgumentException.class, () -> builder.withPattern(label, pattern));
  }

  @Test
  void customPatternRejectsALabelOfMoreThanThirtyTwoCharacters() {
    var builder = PatternDetector.newBuilder();
    var pattern = Pattern.compile("x");
    var label = "A".repeat(Detection.MAX_LABEL_LENGTH + 1);
    assertThrows(IllegalArgumentException.class, () -> builder.withPattern(label, pattern));
  }

  @Test
  void customPatternAcceptsALabelOfThirtyTwoCharacters() {
    var label = "A".repeat(Detection.MAX_LABEL_LENGTH);
    var detector = PatternDetector.newBuilder().withPattern(label, Pattern.compile("x")).build();
    assertEquals(List.of(new Detection(0, 1, label)), detector.detect("x"));
  }

  @Test
  void builderRejectsNulls() {
    var builder = PatternDetector.newBuilder();
    var pattern = Pattern.compile("x");
    assertEquals(
        "label must not be null",
        assertThrows(NullPointerException.class, () -> builder.withPattern(null, pattern))
            .getMessage());
    assertEquals(
        "pattern must not be null",
        assertThrows(NullPointerException.class, () -> builder.withPattern("X", null))
            .getMessage());
    assertEquals(
        "accepts must not be null",
        assertThrows(NullPointerException.class, () -> builder.withPattern("X", pattern, null))
            .getMessage());
    assertEquals(
        "pattern must not be null",
        assertThrows(NullPointerException.class, () -> builder.withStandardPattern(null))
            .getMessage());
  }

  @Test
  void buildRejectsAnEmptyBuilder() {
    var builder = PatternDetector.newBuilder();
    assertEquals(
        "a PatternDetector needs at least one pattern",
        assertThrows(IllegalStateException.class, builder::build).getMessage());
  }

  @Test
  void aBuiltDetectorIsUnaffectedByLaterBuilderChanges() {
    var builder = PatternDetector.newBuilder().withPattern("A_KIND", Pattern.compile("a"));
    var detector = builder.build();
    builder.withPattern("B_KIND", Pattern.compile("b"));
    assertEquals(List.of(new Detection(0, 1, "A_KIND")), detector.detect("ab"));
  }

  static Stream<Arguments> hostileInputs() {
    return Stream.of(
        Arguments.of(StandardPattern.EMAIL, "a@a.", "me@example.com"),
        Arguments.of(StandardPattern.PHONE, "+1 555 ", "(415) 555-2671"),
        Arguments.of(StandardPattern.SSN, "078-05-", "078-05-1120"),
        Arguments.of(StandardPattern.PAYMENT_CARD, "1 ", "4111 1111 1111 1111"),
        Arguments.of(StandardPattern.IBAN, "AB12 ", "GB82 WEST 1234 5698 7654 32"),
        Arguments.of(StandardPattern.ROUTING_NUMBER, "021000022 ", "021000021"),
        Arguments.of(StandardPattern.IP_ADDRESS, "1.", "8.8.8.8"),
        Arguments.of(StandardPattern.URL, "www.", "https://portal.example.com/a"),
        Arguments.of(StandardPattern.TAX_ID, "12-", "12-3456789"),
        Arguments.of(StandardPattern.DATE, "March ", "March 14, 1987"));
  }

  @ParameterizedTest
  @MethodSource("hostileInputs")
  void everyBuiltInScansAMegabyteOnASmallStack(StandardPattern pattern, String unit, String value) {
    var hostile = unit.repeat(ONE_MEGABYTE / unit.length());
    var text = hostile + " x " + value;
    var detector = only(pattern);
    var result = new AtomicReference<List<Detection>>();
    var failure = new AtomicReference<Throwable>();
    var thread =
        new Thread(
            null,
            () -> {
              try {
                result.set(detector.detect(text));
              } catch (Throwable thrown) {
                failure.set(thrown);
              }
            },
            "small-stack-detect",
            SMALL_STACK_BYTES);
    thread.start();
    Await.termination("detect on a small stack", thread);
    assertNull(failure.get(), () -> "detect failed: " + failure.get());
    var detections = result.get();
    assertEquals(span(text, value, pattern).start(), detections.getLast().start());
    assertEquals(text.length(), detections.getLast().end());
  }

  @Test
  void aCardFollowedByItsExpiryAndSecurityCodeIsFound() {
    assertEquals(
        List.of(new Detection(5, 24, "PAYMENT_CARD")),
        PatternDetector.newBuilder()
            .withStandardPattern(StandardPattern.PAYMENT_CARD)
            .build()
            .detect("card 4111 1111 1111 1111 12/27 123"));
  }

  @Test
  void aCardFollowedByMoreDigitGroupsIsFound() {
    assertEquals(
        List.of(new Detection(0, 19, "PAYMENT_CARD")),
        PatternDetector.newBuilder()
            .withStandardPattern(StandardPattern.PAYMENT_CARD)
            .build()
            .detect("4111 1111 1111 1111 123"));
  }

  @Test
  void anIbanFollowedByAnUpperCaseWordIsFound() {
    assertEquals(
        List.of(new Detection(0, 27, "IBAN")),
        PatternDetector.newBuilder()
            .withStandardPattern(StandardPattern.IBAN)
            .build()
            .detect("GB82 WEST 1234 5698 7654 32 PAID"));
  }

  @Test
  void aCustomAnchorSeesTheWholeTextNotTheScanPosition() {
    assertEquals(
        List.of(new Detection(0, 2, "HEAD")),
        PatternDetector.newBuilder()
            .withPattern("HEAD", Pattern.compile("^ab"))
            .build()
            .detect("abab"));
  }

  @Test
  void aKnownValueIsFoundWhateverItsCaseAndWhiteSpace() {
    var detector = PatternDetector.newBuilder().withValue("PARTY", "  Acme Health,  Inc. ").build();

    assertEquals(
        List.of(new Detection(8, 25, "PARTY"), new Detection(30, 48, "PARTY")),
        detector.detect("between ACME HEALTH, INC. and acme health,\n inc."));
  }

  @Test
  void aKnownValueIsNotFoundInsideALongerWordOrNumber() {
    var detector =
        PatternDetector.newBuilder().withValue("PARTY", "Acme").withValue("PLAN", "88").build();

    assertEquals(
        List.of(new Detection(0, 4, "PARTY"), new Detection(27, 29, "PLAN")),
        detector.detect("Acme, Acmes, MacAcme, 188, 88."));
  }

  @Test
  void aKnownValueIsMatchedLiterallyNotAsAPattern() {
    var detector = PatternDetector.newBuilder().withValue("PARTY", "A.B (US)").build();

    assertEquals(
        List.of(new Detection(4, 12, "PARTY")), detector.detect("AxB A.B (US) and A.B  (us)x"));
  }

  @Test
  void aKnownValueNextToAnAccentedLetterIsPartOfALongerWord() {
    var detector = PatternDetector.newBuilder().withValue("PARTY", "Ren").build();

    assertEquals(List.of(new Detection(5, 8, "PARTY")), detector.detect("René REN"));
  }

  @Test
  void aBlankKnownValueIsRefused() {
    var builder = PatternDetector.newBuilder();

    assertThrows(IllegalArgumentException.class, () -> builder.withValue("PARTY", " "));
    assertThrows(NullPointerException.class, () -> builder.withValue("PARTY", null));
  }
}
