/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.standardapplied.helios.core.common.JsonSnapshot;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class PlaceholderRestorerTest {

  private static final String AWKWARD = "say \"hi\" \\ now\nbye";

  private static final Map<String, String> VALUES =
      Map.of(
          "[EMAIL_1]", "ann@x.io",
          "[NAME_2]", AWKWARD,
          "[MEDICAL_RECORD_NUMBER_12]", "MRN-7",
          "[BRACKETS_3]", "[x]",
          "[LOOP_4]", "[EMAIL_1]");

  private static PlaceholderRestorer identity() {
    return new PlaceholderRestorer(VALUES, UnaryOperator.identity());
  }

  private static PlaceholderRestorer escaping() {
    return new PlaceholderRestorer(VALUES, JsonSnapshot::escape);
  }

  private static String wholeThenFlush(PlaceholderRestorer restorer, String input) {
    return restorer.accept(input) + restorer.flush();
  }

  private static String restoreByFragments(PlaceholderRestorer restorer, List<String> fragments) {
    var out = new StringBuilder();
    fragments.forEach(fragment -> out.append(restorer.accept(fragment)));
    return out.append(restorer.flush()).toString();
  }

  private static final List<String> INPUTS =
      List.of(
          "[EMAIL_1] starts",
          "in the [EMAIL_1] middle",
          "ends [EMAIL_1]",
          "[EMAIL_1][NAME_2][EMAIL_1]",
          "unknown [PHONE_9] stays",
          "lone [",
          "[[EMAIL_1]",
          "[EMAIL_1]]",
          "over-long [AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA_1] candidate",
          "lower [email_1] case",
          "value [BRACKETS_3] with brackets",
          "single pass [LOOP_4] stays",
          "long [MEDICAL_RECORD_NUMBER_12] label",
          "[EMAIL_1",
          "[EMAIL_01] [EMAIL_0] [EMAIL_1234567890]",
          "plain text without any bracket",
          "");

  @Test
  void everyTwoWayAndCharacterSplitEqualsTheOnePieceResult() {
    for (var encoder :
        List.<UnaryOperator<String>>of(UnaryOperator.identity(), JsonSnapshot::escape)) {
      for (var input : INPUTS) {
        var expected = wholeThenFlush(new PlaceholderRestorer(VALUES, encoder), input);
        for (var cut = 0; cut <= input.length(); cut++) {
          var split = List.of(input.substring(0, cut), input.substring(cut));
          assertEquals(
              expected,
              restoreByFragments(new PlaceholderRestorer(VALUES, encoder), split),
              "input " + input + " cut at " + cut);
        }
        var characters = input.chars().mapToObj(c -> String.valueOf((char) c)).toList();
        assertEquals(
            expected,
            restoreByFragments(new PlaceholderRestorer(VALUES, encoder), characters),
            "input " + input + " by character");
      }
    }
  }

  @Test
  void issuedPlaceholderIsReplacedByItsValue() {
    assertEquals("mail ann@x.io!", identity().accept("mail [EMAIL_1]!"));
  }

  @Test
  void longLabelWithSeveralWordsIsReplaced() {
    assertEquals("MRN-7", identity().accept("[MEDICAL_RECORD_NUMBER_12]"));
  }

  @Test
  void grammarShapedPlaceholderThatWasNotIssuedIsLeftAsItIs() {
    assertEquals("a [PHONE_9] b", identity().accept("a [PHONE_9] b"));
  }

  @Test
  void textThatIsNotGrammarShapedIsLeftAsItIs() {
    var text =
        "[email_1] [EMAIL_01] [EMAIL_0] [EMAIL_] [_1] [EMAIL__1] [EMAIL_1234567890] [EMAIL1]";
    assertEquals(text, identity().accept(text));
  }

  @Test
  void labelOfThirtyTwoCharactersIsAPlaceholderAndOneOfThirtyThreeIsNot() {
    var label32 = "A".repeat(32);
    var label33 = "A".repeat(33);
    var restorer =
        new PlaceholderRestorer(
            Map.of("[" + label32 + "_1]", "yes", "[" + label33 + "_1]", "no"),
            UnaryOperator.identity());
    assertEquals(
        "yes [" + label33 + "_1]", restorer.accept("[" + label32 + "_1] [" + label33 + "_1]"));
  }

  @Test
  void nineDigitNumberIsAPlaceholderAndTenDigitsAreNot() {
    var restorer =
        new PlaceholderRestorer(
            Map.of("[A_123456789]", "yes", "[A_1234567890]", "no"), UnaryOperator.identity());
    assertEquals("yes [A_1234567890]", restorer.accept("[A_123456789] [A_1234567890]"));
  }

  @Test
  void restoredValueIsNeverScannedAgain() {
    assertEquals("[EMAIL_1]", identity().accept("[LOOP_4]"));
  }

  @Test
  void valueContainingBracketsIsRestoredAsIs() {
    assertEquals("a [x] b", identity().accept("a [BRACKETS_3] b"));
  }

  @Test
  void valueWithSpecialCharactersIsJsonEscapedByTheEscapingEncoder() {
    assertEquals("say \\\"hi\\\" \\\\ now\\nbye", escaping().accept("[NAME_2]"));
  }

  @Test
  void valueWithSpecialCharactersIsInsertedVerbatimByTheIdentityEncoder() {
    assertEquals(AWKWARD, identity().accept("[NAME_2]"));
  }

  @Test
  void valueWithRegexReplacementCharactersIsInsertedLiterally() {
    var restorer = new PlaceholderRestorer(Map.of("[A_1]", "$1\\n"), UnaryOperator.identity());
    assertEquals("$1\\n", restorer.accept("[A_1]"));
  }

  @Test
  void unfinishedCandidateAtTheEndIsHeldBack() {
    var restorer = identity();
    assertEquals("see ", restorer.accept("see [EMAI"));
    assertEquals("[EMAI", restorer.flush());
  }

  @Test
  void loneOpeningBracketIsHeldBack() {
    var restorer = identity();
    assertEquals("a", restorer.accept("a["));
    assertEquals("[", restorer.flush());
  }

  @Test
  void splitPlaceholderIsRestoredWhenItsEndArrives() {
    var restorer = identity();
    assertEquals("x ", restorer.accept("x [EMA"));
    assertEquals("", restorer.accept("IL_"));
    assertEquals("ann@x.io", restorer.accept("1]"));
    assertEquals("", restorer.flush());
  }

  @Test
  void candidateThatCannotGrowIsReleasedOnTheSameCall() {
    var restorer = identity();
    assertEquals("a [Email", restorer.accept("a [Email"));
    assertEquals("", restorer.flush());
  }

  @Test
  void candidateWithTwoOpeningBracketsHoldsOnlyTheLast() {
    var restorer = identity();
    assertEquals("[", restorer.accept("[[EMA"));
    assertEquals("[EMA", restorer.flush());
  }

  @Test
  void candidateLongerThanAnyPlaceholderIsReleased() {
    var restorer = identity();
    var forty3 = "[" + "A".repeat(42);
    var forty4 = "[" + "A".repeat(43);
    assertEquals("", restorer.accept(forty3));
    assertEquals(forty4, restorer.accept("A"));
    assertEquals("", restorer.flush());
  }

  @Test
  void flushReturnsWhatIsHeldAndThenNothing() {
    var restorer = identity();
    restorer.accept("[EM");
    assertEquals("[EM", restorer.flush());
    assertEquals("", restorer.flush());
  }

  @Test
  void restoreWorksOnAWholeTextWithoutHoldingAnything() {
    var restorer = identity();
    assertEquals("a ann@x.io [EM", restorer.restore("a [EMAIL_1] [EM"));
    assertEquals("", restorer.flush());
  }

  @Test
  void emptyMapLeavesEverythingAsItIs() {
    var restorer = new PlaceholderRestorer(Map.of(), UnaryOperator.identity());
    assertEquals("a [EMAIL_1] b", wholeThenFlush(restorer, "a [EMAIL_1] b"));
  }

  @Test
  void constructorRejectsNulls() {
    assertThrows(
        NullPointerException.class, () -> new PlaceholderRestorer(null, UnaryOperator.identity()));
    assertThrows(NullPointerException.class, () -> new PlaceholderRestorer(Map.of(), null));
  }

  @Test
  void constructorCopiesTheMap() {
    var values = new java.util.HashMap<>(Map.of("[A_1]", "one"));
    var restorer = new PlaceholderRestorer(values, UnaryOperator.identity());
    values.put("[B_2]", "two");
    assertEquals("one [B_2]", restorer.accept("[A_1] [B_2]"));
  }

  @Test
  void adversarialMegabyteInputsRunOnASmallStack() throws InterruptedException {
    var failure = new AtomicReference<Throwable>();
    var worker =
        new Thread(
            null,
            () -> {
              try {
                for (var unit :
                    List.of("[A_", "A_", "[", "[AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", "_1")) {
                  var input = unit.repeat(1_000_000 / unit.length());
                  var restorer = identity();
                  assertEquals(input, restorer.accept(input) + restorer.flush());
                }
              } catch (Throwable thrown) {
                failure.set(thrown);
              }
            },
            "small-stack",
            256 * 1024);
    worker.start();
    worker.join();
    assertNull(failure.get(), () -> String.valueOf(failure.get()));
    assertTrue(!worker.isAlive());
  }
}
