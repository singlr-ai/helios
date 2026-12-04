/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.anthropic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.anthropic.api.AnthropicJson;
import com.standardapplied.helios.anthropic.api.MessagesRequest;
import com.standardapplied.helios.anthropic.api.MessagesRequest.EncodedEntry;
import com.standardapplied.helios.anthropic.api.MessagesRequest.MessageEntry;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class RequestJsonTest {

  private static final MessageEntry HI = MessageEntry.user("hi");
  private static final EncodedEntry HELLO =
      new EncodedEntry(
          "{\"role\":\"assistant\",\"content\":\"hello\"}".getBytes(StandardCharsets.UTF_8));

  @Test
  void theRequestsFieldsComeFirstAndItsMessagesLast() {
    var request =
        MessagesRequest.newBuilder()
            .withModel("m")
            .withMaxTokens(5)
            .withMessages(List.of(HI, HELLO))
            .build();

    assertEquals(
        "{\"model\":\"m\",\"max_tokens\":5,\"messages\":["
            + "{\"role\":\"user\",\"content\":\"hi\"},"
            + "{\"role\":\"assistant\",\"content\":\"hello\"}]}",
        text(RequestJson.of(request)));
  }

  @Test
  void aRequestWithNoOtherFieldIsItsMessagesAlone() {
    var request = MessagesRequest.newBuilder().withMessages(List.of(HELLO)).build();

    assertEquals(
        "{\"messages\":[{\"role\":\"assistant\",\"content\":\"hello\"}]}",
        text(RequestJson.of(request)));
  }

  @Test
  void noMessagesAreLeftOutAndAnEmptyListIsSentEmpty() {
    var without = MessagesRequest.newBuilder().withModel("m").build();
    var empty = MessagesRequest.newBuilder().withModel("m").withMessages(List.of()).build();

    assertEquals("{\"model\":\"m\"}", text(RequestJson.of(without)));
    assertEquals("{\"model\":\"m\",\"messages\":[]}", text(RequestJson.of(empty)));
  }

  @Test
  void anEncodedEntryWrittenByJacksonIsItsJsonAsItIs() {
    var request =
        MessagesRequest.newBuilder().withModel("m").withMessages(List.of(HI, HELLO)).build();

    assertEquals(
        AnthropicJson.LENIENT.readTree(RequestJson.of(request)),
        AnthropicJson.LENIENT.readTree(AnthropicJson.LENIENT.writeValueAsString(request)));
  }

  @Test
  void anEncodedEntryWritesItsJsonWhetherOrNotTypeInformationIsAsked() {
    var plain = new StringWriter();
    var typed = new StringWriter();
    try (var generator = AnthropicJson.LENIENT.createGenerator(plain)) {
      HELLO.serialize(generator, null);
    }
    try (var generator = AnthropicJson.LENIENT.createGenerator(typed)) {
      HELLO.serializeWithType(generator, null, null);
    }

    assertEquals("{\"role\":\"assistant\",\"content\":\"hello\"}", plain.toString());
    assertEquals(plain.toString(), typed.toString());
  }

  @Test
  void aValueThatCannotBeWrittenFailsAsTheProvidersException() {
    var request =
        MessagesRequest.newBuilder()
            .withMessages(List.of(new MessageEntry("user", new Unwritable())))
            .build();

    var thrown = assertThrows(AnthropicException.class, () -> RequestJson.of(request));

    assertEquals("Failed to serialize request", thrown.getMessage());
    assertInstanceOf(RuntimeException.class, thrown.getCause());
  }

  /** A value whose only property cannot be read. */
  public static final class Unwritable {

    /** Throws, as a value that cannot be written does. */
    public String getValue() {
      throw new IllegalStateException("unreadable");
    }
  }

  private static String text(byte[] json) {
    return new String(json, StandardCharsets.UTF_8);
  }
}
