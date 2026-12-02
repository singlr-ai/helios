/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.standardapplied.helios.onnx.WordSplitter.Word;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class WordSplitterTest {

  private static String chars(int... codePoints) {
    return new String(codePoints, 0, codePoints.length);
  }

  private static List<String> texts(List<Word> words) {
    return words.stream().map(Word::text).toList();
  }

  @Test
  void aWordIsARunOfLettersDigitsAndMarksAndPunctuationStandsAlone() {
    var words = WordSplitter.split("Dr. Alan Whitfield (MRN 00482917), café");

    assertEquals(
        List.of("Dr", ".", "Alan", "Whitfield", "(", "MRN", "00482917", ")", ",", "café"),
        texts(words));
  }

  @Test
  void aSingleHyphenOrUnderscoreJoinsWordsButTwoDoNot() {
    assertEquals(
        List.of("well-known", "a_b", "x", "-", "-", "y"),
        texts(WordSplitter.split("well-known a_b x--y")));
  }

  @Test
  void aTrailingHyphenStaysApart() {
    assertEquals(List.of("abc", "-"), texts(WordSplitter.split("abc-")));
  }

  @Test
  void urlsKeepEverythingUpToWhiteSpace() {
    assertEquals(
        List.of("See", "https://example.com/a?b=c,", "or", "WWW.test.org/path!"),
        texts(WordSplitter.split("See https://example.com/a?b=c, or WWW.test.org/path!")));
  }

  @Test
  void anEmailAddressAndAHandleAreOneWordEach() {
    assertEquals(
        List.of("mail", "alice.johnson@example.com", ",", "@bob_smith", "now"),
        texts(WordSplitter.split("mail alice.johnson@example.com, @bob_smith now")));
  }

  @Test
  void anEmailAddressWithAnOverlongLocalPartIsSplitAfterTheLimit() {
    var local = "a".repeat(70);

    var words = WordSplitter.split(local + "@example.com");

    assertEquals(List.of(local, "@example", ".", "com"), texts(words));
  }

  @Test
  void pythonWhiteSpaceSeparatesWords() {
    var text =
        String.join(
            "",
            "Maria",
            chars(0x1c),
            "Gonzalez",
            chars(0x1f),
            "lives",
            chars(0x85),
            "in",
            chars(0xa0),
            "London",
            chars(0x2003),
            "today",
            chars(0x2028),
            "now",
            chars(0x3000),
            "ok");

    assertEquals(
        List.of("Maria", "Gonzalez", "lives", "in", "London", "today", "now", "ok"),
        texts(WordSplitter.split(text)));
  }

  @Test
  void zeroWidthJoinersStayInsideAWord() {
    var word = "Ma" + chars(0x200d) + "ria";

    assertEquals(List.of(word, "x"), texts(WordSplitter.split(word + " x")));
  }

  @Test
  void offsetsCountUtf16UnitsSoAnEmojiTakesTwo() {
    var words = WordSplitter.split("😀 Bob");

    assertEquals(List.of(new Word("😀", 0, 2), new Word("Bob", 3, 6)), words);
  }

  @Test
  void textWithoutWordsHasNone() {
    assertEquals(List.of(), WordSplitter.split(" \t\n"));
  }

  @Test
  void aFullStopIsAddedWhenTheTextDoesNotEndInOne() {
    var words = WordSplitter.forModel("Call Bob", 384);

    assertEquals(
        List.of(new Word("Call", 0, 4), new Word("Bob", 5, 8), new Word(".", 8, 8)), words);
  }

  @ParameterizedTest
  @ValueSource(strings = {"Call Bob.", "Call Bob!", "Call Bob?"})
  void noFullStopIsAddedAfterOneOfThree(String text) {
    var words = WordSplitter.forModel(text, 384);

    assertEquals(3, words.size());
    assertEquals(new Word(text.substring(8), 8, 9), words.getLast());
  }

  @Test
  void anEmptyTextBecomesALoneFullStop() {
    assertEquals(List.of(new Word(".", 0, 0)), WordSplitter.forModel("", 384));
  }

  @Test
  void aWordIsClampedToTheTextWhenTheFullStopJoinedAUrl() {
    var words = WordSplitter.forModel("see https://example.com", 384);

    assertEquals(List.of(new Word("see", 0, 3), new Word("https://example.com.", 4, 23)), words);
  }

  @Test
  void theWordsAreCutAfterTheFullStopWasAdded() {
    var text = "w ".repeat(384).trim();

    var words = WordSplitter.forModel(text, 384);

    assertEquals(384, words.size());
    assertEquals("w", words.getLast().text());
  }

  @Test
  void aTextThatIsExactlyTheLimitWithItsFullStopKeepsIt() {
    var text = "w ".repeat(383).trim();

    var words = WordSplitter.forModel(text, 384);

    assertEquals(".", words.getLast().text());
    assertEquals(384, words.size());
  }

  @ParameterizedTest
  @CsvSource({"hyphens,2", "dots,1048576", "letters,1", "ats,1048576", "url,1", "emailish,786432"})
  void splittingAMegabyteOnASmallStackNeitherOverflowsNorHangs(String shape, int expectedWords) {
    var text = megabyte(shape);

    assertEquals(expectedWords, onSmallStack(() -> WordSplitter.split(text).size()));
  }

  private static <T> T onSmallStack(Supplier<T> work) {
    var outcome = new AtomicReference<T>();
    var thread = new Thread(null, () -> outcome.set(work.get()), "small-stack", 256 * 1024);
    thread.start();
    try {
      thread.join();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
    return outcome.get();
  }

  private static String megabyte(String shape) {
    var unit =
        switch (shape) {
          case "hyphens" -> "a-";
          case "dots" -> "a.";
          case "letters" -> "a";
          case "ats" -> "@";
          case "spaces" -> " ";
          case "url" -> "http://x/";
          default -> "a@a.";
        };
    return unit.repeat((1 << 20) / unit.length());
  }
}
