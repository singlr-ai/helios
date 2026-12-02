/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.standardapplied.helios.core.model.FileReference;
import com.standardapplied.helios.core.model.InlineFile;
import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.Role;
import com.standardapplied.helios.core.model.ToolCall;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class RequestCloakTest {

  private static final String SECRET = "hunter2-secret";

  private record Word(String label, String word) implements Detector {
    @Override
    public List<Detection> detect(String text) {
      var found = new ArrayList<Detection>();
      for (var at = text.indexOf(word); at >= 0; at = text.indexOf(word, at + 1)) {
        found.add(new Detection(at, at + word.length(), label));
      }
      return found;
    }
  }

  private record Range(String label, int start, int end) implements Detector {
    @Override
    public List<Detection> detect(String text) {
      return List.of(new Detection(start, end, label));
    }
  }

  private record Fixed(List<Detection> detections) implements Detector {
    @Override
    public List<Detection> detect(String text) {
      return detections;
    }
  }

  private record Throwing(Throwable failure) implements Detector {
    @Override
    public List<Detection> detect(String text) {
      if (failure instanceof Error error) {
        throw error;
      }
      throw (RuntimeException) failure;
    }
  }

  private static RequestCloak cloak(Detector... detectors) {
    return new RequestCloak(List.of(detectors), AttachmentPolicy.REFUSE);
  }

  private static ToolCall call(String id, Map<String, Object> arguments) {
    return new ToolCall(id, "lookup", arguments);
  }

  @Test
  void sameValueGetsOnePlaceholderAcrossAMessage() {
    var result =
        cloak(new Word("EMAIL", "bob@x.io")).cloak(List.of(Message.user("bob@x.io, bob@x.io")));

    assertEquals("[EMAIL_1], [EMAIL_1]", result.messages().get(0).content());
    assertEquals(Map.of("[EMAIL_1]", "bob@x.io"), result.valuesByPlaceholder());
    assertEquals(Map.of("EMAIL", 1), result.countsByLabel());
  }

  @Test
  void numbersCountPerLabelInOrderOfFirstAppearance() {
    var result =
        cloak(new Word("NAME", "Ann"), new Word("NAME", "Bo"), new Word("CITY", "Rome"))
            .cloak(List.of(Message.user("Bo met Ann in Rome"), Message.user("Rome, Bo, Cy Ann")));

    assertEquals("[NAME_1] met [NAME_2] in [CITY_1]", result.messages().get(0).content());
    assertEquals("[CITY_1], [NAME_1], Cy [NAME_2]", result.messages().get(1).content());
    assertEquals(
        List.of("[NAME_1]", "[NAME_2]", "[CITY_1]"),
        List.copyOf(result.valuesByPlaceholder().keySet()));
    assertEquals(List.of("Bo", "Ann", "Rome"), List.copyOf(result.valuesByPlaceholder().values()));
    assertEquals(List.of("NAME", "CITY"), List.copyOf(result.countsByLabel().keySet()));
    assertEquals(Map.of("NAME", 2, "CITY", 1), result.countsByLabel());
  }

  @Test
  void sameValueKeepsItsFirstPlaceholderWhateverLabelALaterDetectionGives() {
    var result =
        cloak(new Word("NAME", "Ann"), new Word("CITY", "Ann"))
            .cloak(List.of(Message.user("Ann"), Message.user("Ann again")));

    assertEquals("[NAME_1]", result.messages().get(0).content());
    assertEquals("[NAME_1] again", result.messages().get(1).content());
    assertEquals(Map.of("NAME", 1), result.countsByLabel());
  }

  @Test
  void laterDetectionOfAKnownValueUnderAnotherLabelReusesThePlaceholder() {
    var result = cloak(new Word("NAME", "Ann")).cloak(List.of(Message.user("Ann")));
    var other =
        cloak(new Word("CITY", "Ann"), new Word("NAME", "Ann")).cloak(List.of(Message.user("Ann")));

    assertEquals("[NAME_1]", result.messages().get(0).content());
    assertEquals("[CITY_1]", other.messages().get(0).content());
  }

  @Test
  void overlapsChainAcrossDetectorsIntoOneSpanWithTheFirstLabel() {
    var result =
        cloak(
                new Fixed(List.of(new Detection(0, 3, "A"), new Detection(5, 8, "B"))),
                new Range("C", 2, 6))
            .cloak(List.of(Message.user("abcdefghij")));

    assertEquals("[A_1]ij", result.messages().get(0).content());
    assertEquals(Map.of("[A_1]", "abcdefgh"), result.valuesByPlaceholder());
  }

  @Test
  void adjacentDetectionsStaySeparate() {
    var result =
        cloak(new Range("X", 0, 3), new Range("Y", 3, 6)).cloak(List.of(Message.user("abcdef!")));

    assertEquals("[X_1][Y_1]!", result.messages().get(0).content());
    assertEquals(Map.of("[X_1]", "abc", "[Y_1]", "def"), result.valuesByPlaceholder());
  }

  @Test
  void detectionsSharingAStartMergeUnderTheLongestOnesLabel() {
    var result =
        cloak(new Range("SHORT", 0, 2), new Range("LONG", 0, 4))
            .cloak(List.of(Message.user("abcdef")));

    assertEquals("[LONG_1]ef", result.messages().get(0).content());
  }

  @Test
  void equalDetectionsKeepTheFirstDetectorsLabel() {
    var result =
        cloak(new Range("FIRST", 0, 2), new Range("SECOND", 0, 2))
            .cloak(List.of(Message.user("abcdef")));

    assertEquals("[FIRST_1]cdef", result.messages().get(0).content());
  }

  @Test
  void aDetectionInsideAnotherIsAbsorbed() {
    var result =
        cloak(new Range("INNER", 2, 3), new Range("OUTER", 1, 5))
            .cloak(List.of(Message.user("abcdef")));

    assertEquals("a[OUTER_1]f", result.messages().get(0).content());
    assertEquals(Map.of("[OUTER_1]", "bcde"), result.valuesByPlaceholder());
  }

  @Test
  void cloaksStringsInsideNestedToolCallArgumentsAfterTheContent() {
    var nested = new LinkedHashMap<String, Object>();
    nested.put("n", 7);
    nested.put("flag", true);
    nested.put("none", null);
    nested.put("Ann", "keys stay");
    nested.put("rows", List.of(Map.of("who", "Ann"), List.of("Bo", List.of("Ann")), 3));
    var arguments = new LinkedHashMap<String, Object>();
    arguments.put("first", "Bo");
    arguments.put("deep", nested);
    var message = Message.assistant("Ann", List.of(call("c1", arguments)));

    var result = cloak(new Word("NAME", "Ann"), new Word("NAME", "Bo")).cloak(List.of(message));

    var cloaked = result.messages().get(0);
    var expected = new LinkedHashMap<String, Object>();
    expected.put("first", "[NAME_2]");
    var expectedNested = new LinkedHashMap<String, Object>();
    expectedNested.put("n", 7);
    expectedNested.put("flag", true);
    expectedNested.put("none", null);
    expectedNested.put("Ann", "keys stay");
    expectedNested.put(
        "rows", List.of(Map.of("who", "[NAME_1]"), List.of("[NAME_2]", List.of("[NAME_1]")), 3));
    expected.put("deep", expectedNested);
    assertEquals("[NAME_1]", cloaked.content());
    assertEquals(List.of(new ToolCall("c1", "lookup", expected)), cloaked.toolCalls());
    assertEquals(Map.of("[NAME_1]", "Ann", "[NAME_2]", "Bo"), result.valuesByPlaceholder());
  }

  @Test
  void contentIsNumberedBeforeToolCallArguments() {
    var message =
        Message.assistant(
            "Zed", List.of(call("c1", Map.of("who", "Amy")), call("c2", Map.of("who", "Zed"))));

    var result = cloak(new Word("NAME", "Zed"), new Word("NAME", "Amy")).cloak(List.of(message));

    assertEquals(
        List.of("[NAME_2]", "[NAME_1]"),
        result.messages().get(0).toolCalls().stream()
            .map(c -> (String) c.arguments().get("who"))
            .toList());
    assertEquals(List.of("Zed", "Amy"), List.copyOf(result.valuesByPlaceholder().values()));
  }

  @Test
  void aToolCallKeepsItsIdAndNameAndUntouchedCallsStayTheSameInstance() {
    var untouched = call("c1", Map.of("who", "nobody"));
    var touched = new ToolCall("c2", "other", Map.of("who", "Ann"));

    var result =
        cloak(new Word("NAME", "Ann"))
            .cloak(List.of(Message.assistant(List.of(untouched, touched))));

    var calls = result.messages().get(0).toolCalls();
    assertSame(untouched, calls.get(0));
    assertEquals(new ToolCall("c2", "other", Map.of("who", "[NAME_1]")), calls.get(1));
  }

  @Test
  void everythingButTextPassesThroughUnchanged() {
    var metadata = Map.of("signature", "Ann-signed");
    var original =
        new Message(
            Role.TOOL, "Ann", List.of(), "Ann-id", "Ann-tool", metadata, List.of(), List.of());

    var cloaked =
        new RequestCloak(List.of(new Word("NAME", "Ann")), AttachmentPolicy.SEND_UNCLOAKED)
            .cloak(List.of(original))
            .messages()
            .get(0);

    assertEquals(
        new Message(
            Role.TOOL, "[NAME_1]", List.of(), "Ann-id", "Ann-tool", metadata, List.of(), List.of()),
        cloaked);
  }

  @Test
  void aMessageWithNullToolCallsIsCloakedAsHavingNone() {
    var original = new Message(Role.USER, "Ann", null, null, null, Map.of(), List.of(), List.of());

    var result = cloak(new Word("NAME", "Ann")).cloak(List.of(original));

    assertEquals("[NAME_1]", result.messages().get(0).content());
    assertTrue(result.messages().get(0).toolCalls().isEmpty());
  }

  @Test
  void aMessageWithNullToolCallsAndNothingToReplaceIsTheSameInstance() {
    var original =
        new Message(Role.USER, "clean", null, null, null, Map.of(), List.of(), List.of());

    var result = cloak(new Word("NAME", "Ann")).cloak(List.of(original));

    assertSame(original, result.messages().get(0));
  }

  @Test
  void aMessageWithNullContentKeepsItsNullContent() {
    var original = Message.assistant(List.of(call("c1", Map.of("who", "Ann"))));

    var result = cloak(new Word("NAME", "Ann")).cloak(List.of(original));

    assertNull(result.messages().get(0).content());
  }

  @Test
  void untouchedMessagesAreTheSameInstances() {
    var clean = Message.user("nothing here");
    var withCalls = Message.assistant("ok", List.of(call("c1", Map.of("k", List.of("v", 1)))));
    var dirty = Message.user("Ann");
    var messages = List.of(clean, dirty, withCalls);

    var result = cloak(new Word("NAME", "Ann")).cloak(messages);

    assertSame(clean, result.messages().get(0));
    assertEquals(Message.user("[NAME_1]"), result.messages().get(1));
    assertSame(withCalls, result.messages().get(2));
  }

  @Test
  void aRequestWithNothingReplacedReturnsTheSameElementsAndEmptyMaps() {
    var messages = List.of(Message.system("a"), Message.user("b"));

    var result = cloak(new Word("NAME", "Ann")).cloak(messages);

    assertSame(messages.get(0), result.messages().get(0));
    assertSame(messages.get(1), result.messages().get(1));
    assertEquals(Map.of(), result.valuesByPlaceholder());
    assertEquals(Map.of(), result.countsByLabel());
  }

  @Test
  void emptyStringsAreNeverSentToDetectors() {
    var calls = new AtomicInteger();
    Detector counting =
        text -> {
          calls.incrementAndGet();
          return List.of();
        };
    var message = Message.assistant("", List.of(call("c1", Map.of("a", "", "b", List.of("")))));

    var result = cloak(counting).cloak(List.of(message));

    assertEquals(0, calls.get());
    assertSame(message, result.messages().get(0));
  }

  @Test
  void aPlaceholderShapedTextIsCloakedAsALiteral() {
    var result = cloak(new Word("NAME", "Ann")).cloak(List.of(Message.user("see [EMAIL_1] now")));

    assertEquals("see [LITERAL_1] now", result.messages().get(0).content());
    assertEquals(Map.of("[LITERAL_1]", "[EMAIL_1]"), result.valuesByPlaceholder());
    assertEquals(Map.of("LITERAL", 1), result.countsByLabel());
  }

  @Test
  void literalPlaceholdersInToolCallArgumentsAreCloakedToo() {
    var message = Message.assistant(List.of(call("c1", Map.of("k", "[NAME_9]"))));

    var result = cloak(new Word("NAME", "Ann")).cloak(List.of(message));

    assertEquals(
        Map.of("k", "[LITERAL_1]"), result.messages().get(0).toolCalls().get(0).arguments());
  }

  @Test
  void aLiteralOverlappedByADetectionInsideItIsOneLiteralSpan() {
    var result = cloak(new Word("NAME", "EMAIL_1")).cloak(List.of(Message.user("x [EMAIL_1] y")));

    assertEquals("x [LITERAL_1] y", result.messages().get(0).content());
    assertEquals(Map.of("[LITERAL_1]", "[EMAIL_1]"), result.valuesByPlaceholder());
  }

  @Test
  void aDetectionStartingBeforeALiteralSwallowsItUnderTheDetectionsLabel() {
    var result =
        cloak(new Word("NAME", "x [EMAIL_1")).cloak(List.of(Message.user("x [EMAIL_1] y")));

    assertEquals("[NAME_1] y", result.messages().get(0).content());
    assertEquals(Map.of("[NAME_1]", "x [EMAIL_1]"), result.valuesByPlaceholder());
  }

  @Test
  void textThatIsNotThePlaceholderGrammarIsLeftAlone() {
    var message =
        Message.user(
            "[EMAIL_0] [EMAIL_01] [email_1] [EMAIL1] [_1] [EMAIL_1234567890] [EMAIL_1 EMAIL_2]");

    var result = cloak(new Word("NAME", "Ann")).cloak(List.of(message));

    assertSame(message, result.messages().get(0));
  }

  @Test
  void aNineDigitNumberIsAPlaceholderAndMultiWordLabelsAre() {
    var result =
        cloak(new Word("NAME", "Ann")).cloak(List.of(Message.user("[MEDICAL_RECORD_123456789]")));

    assertEquals("[LITERAL_1]", result.messages().get(0).content());
  }

  @Test
  void placeholderGrammarIsSafeOnAMegabyteOnASmallStack() throws InterruptedException {
    var failure = new AtomicReference<Throwable>();
    var lengths = new ArrayList<Integer>();
    var runner =
        new Thread(
            null,
            () -> {
              try {
                for (var text :
                    List.of(
                        "[" + "A_".repeat(500_000),
                        "[A".repeat(500_000),
                        "[" + "A".repeat(1_000_000))) {
                  var result = cloak(new Word("NAME", "Ann")).cloak(List.of(Message.user(text)));
                  lengths.add(result.messages().get(0).content().length());
                }
              } catch (Throwable t) {
                failure.set(t);
              }
            },
            "small-stack",
            256 * 1024);
    runner.start();
    runner.join();

    assertNull(failure.get());
    assertEquals(List.of(1_000_001, 1_000_000, 1_000_001), lengths);
  }

  @Test
  void aThrowingDetectorFailsClosedWithoutRequestText() {
    var cause = new IllegalStateException(SECRET);
    var cloak = cloak(new Throwing(cause));

    var thrown =
        assertThrows(
            CloakException.class,
            () -> cloak.cloak(List.of(Message.user("ok"), Message.user(SECRET))));

    assertEquals(
        "detector " + Throwing.class.getName() + " threw on message 0; the request was not sent",
        thrown.getMessage());
    assertSame(cause, thrown.getCause());
  }

  @Test
  void aDetectorReturningNullFailsClosed() {
    var cloak = cloak(text -> null);

    var thrown =
        assertThrows(
            CloakException.class,
            () -> cloak.cloak(List.of(Message.user("ok"), Message.user(SECRET))));

    assertTrue(thrown.getMessage().contains("returned null on message 0"));
    assertFalse(thrown.getMessage().contains(SECRET));
    assertNull(thrown.getCause());
  }

  @Test
  void aNullDetectionFailsClosedAndNamesTheMessageIndex() {
    var nullElement = new Fixed(Arrays.asList(new Detection(0, 1, "A"), null));
    var cloak = cloak(nullElement);

    var thrown =
        assertThrows(
            CloakException.class,
            () -> cloak.cloak(List.of(Message.system("x"), Message.user(SECRET))));

    assertEquals(
        "detector "
            + Fixed.class.getName()
            + " returned a null or out-of-range detection on message 0; the request was not sent",
        thrown.getMessage());
  }

  @Test
  void aDetectionBeyondTheTextFailsClosedAtTheIndexOfItsMessage() {
    var cloak = cloak(new Range("A", 0, 4));

    var thrown =
        assertThrows(
            CloakException.class,
            () -> cloak.cloak(List.of(Message.user(SECRET), Message.user("abc"))));

    assertEquals(
        "detector "
            + Range.class.getName()
            + " returned a null or out-of-range detection on message 1; the request was not sent",
        thrown.getMessage());
    assertFalse(thrown.getMessage().contains(SECRET));
  }

  @Test
  void aDetectionEndingExactlyAtTheEndOfTheTextIsAccepted() {
    var result = cloak(new Range("A", 0, 3)).cloak(List.of(Message.user("abc")));

    assertEquals("[A_1]", result.messages().get(0).content());
  }

  @Test
  void anErrorFromADetectorPropagatesAsItself() {
    var error = new StackOverflowError();
    var cloak = cloak(new Throwing(error));

    var thrown =
        assertThrows(StackOverflowError.class, () -> cloak.cloak(List.of(Message.user("x"))));

    assertSame(error, thrown);
  }

  @Test
  void refusedAttachmentsFailBeforeAnyDetectorRuns() {
    var calls = new AtomicInteger();
    Detector counting =
        text -> {
          calls.incrementAndGet();
          return List.of();
        };
    var cloak = cloak(counting);
    var withFile = Message.user(SECRET, List.of(InlineFile.of(new byte[] {1}, "image/png")));

    var thrown =
        assertThrows(
            CloakException.class, () -> cloak.cloak(List.of(Message.user("first"), withFile)));

    assertEquals(
        "message 1 (role USER) carries an attachment a cloak cannot scan; the request was not sent",
        thrown.getMessage());
    assertEquals(0, calls.get());
  }

  @Test
  void aRefusedFileReferenceFailsClosed() {
    var reference = FileReference.of("https://example.com/a.pdf", "application/pdf");
    var message =
        Message.newBuilder(Message.user(SECRET)).withFileReferences(List.of(reference)).build();
    var cloak = cloak(new Word("NAME", "Ann"));

    var thrown = assertThrows(CloakException.class, () -> cloak.cloak(List.of(message)));

    assertEquals(
        "message 0 (role USER) carries an attachment a cloak cannot scan; the request was not sent",
        thrown.getMessage());
  }

  @Test
  void sendUncloakedKeepsAttachmentsAndCloaksTheText() {
    var file = InlineFile.of(new byte[] {1, 2}, "image/png");
    var reference = FileReference.of("https://example.com/a.pdf", "application/pdf");
    var message =
        Message.newBuilder(Message.user("Ann", List.of(file)))
            .withFileReferences(List.of(reference))
            .build();

    var cloaked =
        new RequestCloak(List.of(new Word("NAME", "Ann")), AttachmentPolicy.SEND_UNCLOAKED)
            .cloak(List.of(message))
            .messages()
            .get(0);

    assertEquals("[NAME_1]", cloaked.content());
    assertEquals(List.of(file), cloaked.inlineFiles());
    assertEquals(List.of(reference), cloaked.fileReferences());
  }

  @Test
  void sendUncloakedReturnsAnAttachmentMessageWithNothingToReplaceAsTheSameInstance() {
    var message = Message.user("clean", List.of(InlineFile.of(new byte[] {1}, "image/png")));

    var result =
        new RequestCloak(List.of(new Word("NAME", "Ann")), AttachmentPolicy.SEND_UNCLOAKED)
            .cloak(List.of(message));

    assertSame(message, result.messages().get(0));
  }

  @Test
  void theResultIsUnmodifiable() {
    var result = cloak(new Word("NAME", "Ann")).cloak(List.of(Message.user("Ann")));

    assertThrows(UnsupportedOperationException.class, () -> result.messages().clear());
    assertThrows(UnsupportedOperationException.class, () -> result.valuesByPlaceholder().clear());
    assertThrows(UnsupportedOperationException.class, () -> result.countsByLabel().clear());
  }

  @Test
  void cloakingTheSameListTwiceGivesEqualResults() {
    var cloak = cloak(new Word("NAME", "Ann"));
    var messages = List.of(Message.user("Ann"), Message.assistant("hi Ann", List.of()));

    assertEquals(cloak.cloak(messages), cloak.cloak(messages));
  }

  @Test
  void anAppendedHistoryCloaksToTheSamePrefix() {
    var cloak = cloak(new Word("NAME", "Ann"), new Word("CITY", "Rome"));
    var prefix = List.of(Message.user("Ann"), Message.assistant("Rome"), Message.user("Ann"));
    var longer = new ArrayList<>(prefix);
    longer.add(Message.user("Bob? no, Rome and Ann"));

    var short_ = cloak.cloak(prefix);
    var long_ = cloak.cloak(longer);

    assertEquals(short_.messages(), long_.messages().subList(0, 3));
    assertEquals("[CITY_1] and [NAME_1]", long_.messages().get(3).content().substring(9));
  }

  @Test
  void aCloakKeepsNoStateBetweenRequests() {
    var cloak = cloak(new Word("NAME", "Ann"), new Word("NAME", "Bo"));

    cloak.cloak(List.of(Message.user("Ann")));
    var second = cloak.cloak(List.of(Message.user("Bo")));

    assertEquals("[NAME_1]", second.messages().get(0).content());
  }

  @Test
  void theConstructorCopiesItsDetectors() {
    var detectors = new ArrayList<Detector>(List.of(new Word("NAME", "Ann")));
    var cloak = new RequestCloak(detectors, AttachmentPolicy.REFUSE);

    detectors.clear();

    assertEquals("[NAME_1]", cloak.cloak(List.of(Message.user("Ann"))).messages().get(0).content());
  }

  @Test
  void theConstructorRejectsBadArguments() {
    assertThrows(
        IllegalArgumentException.class, () -> new RequestCloak(List.of(), AttachmentPolicy.REFUSE));
    assertThrows(NullPointerException.class, () -> new RequestCloak(null, AttachmentPolicy.REFUSE));
    assertThrows(
        NullPointerException.class, () -> new RequestCloak(List.of(new Word("A", "a")), null));
  }

  @Test
  void nullMessagesOrANullElementAreRejected() {
    var cloak = cloak(new Word("NAME", "Ann"));

    assertThrows(NullPointerException.class, () -> cloak.cloak(null));
    assertThrows(
        NullPointerException.class, () -> cloak.cloak(Arrays.asList(Message.user("a"), null)));
  }

  /** Finds {@code word} only where it follows {@code cue}, as a model that needs context does. */
  private record AfterCue(String label, String cue, String word) implements Detector {
    @Override
    public List<Detection> detect(String text) {
      var at = text.indexOf(cue + word);
      return at < 0
          ? List.of()
          : List.of(new Detection(at + cue.length(), at + cue.length() + word.length(), label));
    }
  }

  @Test
  void aValueFoundOnceIsCloakedWhereverElseItStandsInTheSameText() {
    var result =
        cloak(new AfterCue("PARTY", "between ", "Acme"))
            .cloak(
                List.of(Message.user("Acme pays. An agreement between Acme and Bo; Acme signs.")));

    assertEquals(
        "[PARTY_1] pays. An agreement between [PARTY_1] and Bo; [PARTY_1] signs.",
        result.messages().getFirst().content());
    assertEquals(Map.of("[PARTY_1]", "Acme"), result.valuesByPlaceholder());
    assertEquals(Map.of("PARTY", 1), result.countsByLabel());
  }

  @Test
  void aValueFoundInOneMessageIsCloakedInLaterMessagesAndToolArguments() {
    var result =
        cloak(new AfterCue("PARTY", "between ", "Acme"))
            .cloak(
                List.of(
                    Message.user("between Acme and Bo"),
                    Message.assistant(
                        "Acme it is", List.of(call("c1", Map.of("who", List.of("Acme", "Bo")))))));

    assertEquals("[PARTY_1] it is", result.messages().get(1).content());
    assertEquals(
        Map.of("who", List.of("[PARTY_1]", "Bo")),
        result.messages().get(1).toolCalls().getFirst().arguments());
  }

  @Test
  void aValueFoundLaterDoesNotChangeAnEarlierMessageSoAHistoryKeepsItsPrefix() {
    var cloak = cloak(new AfterCue("PARTY", "between ", "Acme"));
    var prefix = List.of(Message.user("Acme called"), Message.assistant("noted"));
    var longer = new ArrayList<>(prefix);
    longer.add(Message.user("between Acme and Bo; Acme signs"));

    var first = cloak.cloak(prefix);
    var second = cloak.cloak(longer);

    assertEquals(first.messages(), second.messages().subList(0, 2));
    assertSame(prefix.getFirst(), second.messages().getFirst());
    assertEquals("between [PARTY_1] and Bo; [PARTY_1] signs", second.messages().get(2).content());
  }

  @Test
  void aKnownValueInsideALongerWordIsLeftAndOneBesidePunctuationIsCloaked() {
    var result =
        cloak(new AfterCue("PARTY", "between ", "Acme"))
            .cloak(List.of(Message.user("between Acme and Acmeville, MacAcme, Acme2, (Acme)")));

    assertEquals(
        "between [PARTY_1] and Acmeville, MacAcme, Acme2, ([PARTY_1])",
        result.messages().getFirst().content());
  }

  @Test
  void aValueShorterThanFourCharactersIsCloakedOnlyWhereADetectorFindsIt() {
    var result =
        cloak(new AfterCue("NAME", "Dr ", "Bo"))
            .cloak(List.of(Message.user("Bo saw Dr Bo"), Message.user("Bo again")));

    assertEquals("Bo saw Dr [NAME_1]", result.messages().getFirst().content());
    assertEquals("Bo again", result.messages().get(1).content());
  }

  @Test
  void aKnownValueInsideALongerDetectionJoinsThatDetectionsSpan() {
    var result =
        cloak(new AfterCue("PARTY", "between ", "Acme"), new Word("SUFFIX", "Acme Inc"))
            .cloak(List.of(Message.user("between Acme and Bo"), Message.user("Acme Inc signs")));

    assertEquals("[SUFFIX_1] signs", result.messages().get(1).content());
    assertEquals(
        Map.of("[PARTY_1]", "Acme", "[SUFFIX_1]", "Acme Inc"), result.valuesByPlaceholder());
  }
}
