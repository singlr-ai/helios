/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.model;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class MessageEncodingsTest {

  private record Form(String name) {}

  private record OtherForm(String name) {}

  private static final Form PLAIN = new Form("plain");

  private final MessageEncodings encodings = new MessageEncodings();
  private final AtomicInteger encoded = new AtomicInteger();

  @Test
  void equalMessagesInAnEqualFormReuseTheBytesWithoutEncodingAgain() {
    var first = encodings.encoded(0, List.of(Message.user("hi")), PLAIN, encoder("A"));
    var second = encodings.encoded(0, List.of(Message.user("hi")), new Form("plain"), encoder("B"));

    assertSame(first, second);
    assertEquals(1, encoded.get());
  }

  @Test
  void aDifferentMessageAtAPositionIsEncodedAndReplacesWhatWasKept() {
    encodings.encoded(0, List.of(Message.user("hi")), PLAIN, encoder("A"));

    var changed = encodings.encoded(0, List.of(Message.user("bye")), PLAIN, encoder("B"));
    var again = encodings.encoded(0, List.of(Message.user("bye")), PLAIN, encoder("C"));

    assertArrayEquals(bytes("B"), changed);
    assertSame(changed, again);
    assertEquals(2, encoded.get());
  }

  @Test
  void aDifferentFormOrAFormOfAnotherTypeIsEncodedAgain() {
    var message = List.of(Message.user("hi"));
    encodings.encoded(0, message, PLAIN, encoder("A"));

    assertArrayEquals(bytes("B"), encodings.encoded(0, message, new Form("other"), encoder("B")));
    assertArrayEquals(
        bytes("C"), encodings.encoded(0, message, new OtherForm("other"), encoder("C")));
  }

  @Test
  void aSourceOfSeveralMessagesIsReusedOnlyWhileEveryOneIsEqual() {
    var run = List.of(Message.tool("c1", "t", "one"), Message.tool("c2", "t", "two"));
    var kept = encodings.encoded(0, run, PLAIN, encoder("A"));

    assertSame(kept, encodings.encoded(0, List.copyOf(run), PLAIN, encoder("B")));
    assertArrayEquals(bytes("C"), encodings.encoded(0, run.subList(0, 1), PLAIN, encoder("C")));
  }

  @Test
  void eachPositionIsKeptOnItsOwn() {
    var zero = encodings.encoded(0, List.of(Message.user("a")), PLAIN, encoder("A"));
    var one = encodings.encoded(1, List.of(Message.user("b")), PLAIN, encoder("B"));

    assertSame(zero, encodings.encoded(0, List.of(Message.user("a")), PLAIN, encoder("X")));
    assertSame(one, encodings.encoded(1, List.of(Message.user("b")), PLAIN, encoder("Y")));
    assertEquals(2, encoded.get());
  }

  @Test
  void metadataChangedInPlaceAfterEncodingIsEncodedAgain() {
    var metadata = new HashMap<String, String>(Map.of("k", "v"));
    var message = withParts(new ArrayList<>(), metadata, new ArrayList<>());
    encodings.encoded(0, List.of(message), PLAIN, encoder("A"));

    metadata.put("k", "changed");

    assertArrayEquals(bytes("B"), encodings.encoded(0, List.of(message), PLAIN, encoder("B")));
  }

  @Test
  void toolCallsChangedInPlaceAfterEncodingAreEncodedAgain() {
    var calls = new ArrayList<ToolCall>();
    var message = withParts(calls, new HashMap<>(), new ArrayList<>());
    encodings.encoded(0, List.of(message), PLAIN, encoder("A"));

    calls.add(ToolCall.newBuilder().withId("c1").withName("lookup").build());

    assertArrayEquals(bytes("B"), encodings.encoded(0, List.of(message), PLAIN, encoder("B")));
  }

  @Test
  void attachmentBytesChangedInPlaceAfterEncodingAreEncodedAgain() {
    var data = new byte[] {1, 2, 3};
    var files = new ArrayList<InlineFile>(List.of(InlineFile.of(data, "image/png")));
    var message = withParts(new ArrayList<>(), new HashMap<>(), files);
    encodings.encoded(0, List.of(message), PLAIN, encoder("A"));

    data[0] = 9;

    assertArrayEquals(bytes("B"), encodings.encoded(0, List.of(message), PLAIN, encoder("B")));
  }

  @Test
  void anAttachmentListChangedInPlaceAfterEncodingIsEncodedAgain() {
    var files = new ArrayList<InlineFile>();
    var message = withParts(new ArrayList<>(), new HashMap<>(), files);
    encodings.encoded(0, List.of(message), PLAIN, encoder("A"));

    files.add(InlineFile.of(new byte[] {1}, "image/png"));

    assertArrayEquals(bytes("B"), encodings.encoded(0, List.of(message), PLAIN, encoder("B")));
  }

  @Test
  void aMessageWithNullPartsIsKeptAndReused() {
    var message = new Message(Role.USER, null, null, null, null, null, null);
    var kept = encodings.encoded(0, List.of(message), PLAIN, encoder("A"));

    var again = new Message(Role.USER, null, null, null, null, null, null);

    assertSame(kept, encodings.encoded(0, List.of(again), PLAIN, encoder("B")));
  }

  @Test
  void aNullAttachmentIsKeptAsNullAndReused() {
    var files = new ArrayList<InlineFile>();
    files.add(null);
    var message = withParts(List.of(), Map.of(), files);
    var kept = encodings.encoded(0, List.of(message), PLAIN, encoder("A"));

    assertSame(kept, encodings.encoded(0, List.of(message), PLAIN, encoder("B")));
  }

  @Test
  void retainFirstDropsEveryLaterPosition() {
    encodings.encoded(0, List.of(Message.user("a")), PLAIN, encoder("A"));
    encodings.encoded(1, List.of(Message.user("b")), PLAIN, encoder("B"));

    encodings.retainFirst(1);

    assertThrows(
        IllegalArgumentException.class,
        () -> encodings.encoded(2, List.of(Message.user("c")), PLAIN, encoder("C")));
    assertArrayEquals(
        bytes("D"), encodings.encoded(1, List.of(Message.user("b")), PLAIN, encoder("D")));
  }

  @Test
  void retainFirstBeyondWhatIsKeptKeepsEverything() {
    var kept = encodings.encoded(0, List.of(Message.user("a")), PLAIN, encoder("A"));

    encodings.retainFirst(5);

    assertSame(kept, encodings.encoded(0, List.of(Message.user("a")), PLAIN, encoder("B")));
  }

  @Test
  void retainFirstRejectsANegativeCount() {
    var thrown = assertThrows(IllegalArgumentException.class, () -> encodings.retainFirst(-1));

    assertEquals("count must not be negative: -1", thrown.getMessage());
  }

  @Test
  void aPositionThatIsNegativeOrSkipsOneIsRejected() {
    var source = List.of(Message.user("a"));

    var skipped =
        assertThrows(
            IllegalArgumentException.class,
            () -> encodings.encoded(1, source, PLAIN, encoder("A")));
    var negative =
        assertThrows(
            IllegalArgumentException.class,
            () -> encodings.encoded(-1, source, PLAIN, encoder("A")));

    assertEquals("position 1 is not between 0 and 0", skipped.getMessage());
    assertEquals("position -1 is not between 0 and 0", negative.getMessage());
    assertEquals(0, encoded.get());
  }

  @Test
  void whatEncodingThrowsIsThrownAndNothingIsKept() {
    var failure = new IllegalStateException("cannot encode");
    var source = List.of(Message.user("a"));

    var thrown =
        assertThrows(
            IllegalStateException.class,
            () ->
                encodings.encoded(
                    0,
                    source,
                    PLAIN,
                    () -> {
                      throw failure;
                    }));

    assertSame(failure, thrown);
    assertArrayEquals(bytes("A"), encodings.encoded(0, source, PLAIN, encoder("A")));
  }

  @Test
  void nullArgumentsAndNullBytesAreRejected() {
    var source = List.of(Message.user("a"));

    assertThrows(NullPointerException.class, () -> encodings.encoded(0, null, PLAIN, encoder("A")));
    assertThrows(
        NullPointerException.class, () -> encodings.encoded(0, source, null, encoder("A")));
    assertThrows(NullPointerException.class, () -> encodings.encoded(0, source, PLAIN, () -> null));
  }

  @Test
  void theKeptCopyIsNotTheCallersMessage() {
    var metadata = new HashMap<String, String>(Map.of("k", "v"));
    var message = withParts(new ArrayList<>(), metadata, new ArrayList<>());
    var kept = encodings.encoded(0, List.of(message), PLAIN, encoder("A"));

    metadata.put("k", "changed");
    var reencoded = encodings.encoded(0, List.of(message), PLAIN, encoder("B"));

    assertNotSame(kept, reencoded);
    assertSame(reencoded, encodings.encoded(0, List.of(message), PLAIN, encoder("C")));
  }

  private Supplier<byte[]> encoder(String text) {
    return () -> {
      encoded.incrementAndGet();
      return bytes(text);
    };
  }

  private static byte[] bytes(String text) {
    return text.getBytes(StandardCharsets.UTF_8);
  }

  private static Message withParts(
      List<ToolCall> calls, Map<String, String> metadata, List<InlineFile> files) {
    return new Message(Role.ASSISTANT, "text", calls, null, null, metadata, files);
  }
}
