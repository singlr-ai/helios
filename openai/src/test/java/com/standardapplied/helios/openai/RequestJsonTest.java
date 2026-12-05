/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.openai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.openai.api.InputItem;
import com.standardapplied.helios.openai.api.OpenAIJson;
import com.standardapplied.helios.openai.api.ResponsesRequest;
import com.standardapplied.helios.openai.api.ResponsesRequest.EncodedItems;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class RequestJsonTest {

  private static final InputItem HI = InputItem.userMessage("hi");
  private static final String CALL_AND_RESULT =
      "{\"type\":\"function_call\",\"call_id\":\"c1\",\"name\":\"t\",\"arguments\":\"{}\"},"
          + "{\"type\":\"function_call_output\",\"call_id\":\"c1\",\"output\":\"ok\"}";
  private static final EncodedItems ENCODED =
      new EncodedItems(CALL_AND_RESULT.getBytes(StandardCharsets.UTF_8));

  @Test
  void theRequestsFieldsComeFirstAndItsInputLast() {
    var request =
        ResponsesRequest.newBuilder()
            .withModel("m")
            .withStream(true)
            .withInput(List.of(HI, ENCODED))
            .build();

    assertEquals(
        "{\"model\":\"m\",\"stream\":true,\"input\":["
            + "{\"type\":\"message\",\"role\":\"user\",\"content\":\"hi\"},"
            + CALL_AND_RESULT
            + "]}",
        text(RequestJson.of(request)));
  }

  @Test
  void noInputIsLeftOutAndAnEmptyListIsSentEmpty() {
    var without = ResponsesRequest.newBuilder().withModel("m").build();
    var empty = ResponsesRequest.newBuilder().withModel("m").withInput(List.of()).build();

    assertEquals("{\"model\":\"m\"}", text(RequestJson.of(without)));
    assertEquals("{\"model\":\"m\",\"input\":[]}", text(RequestJson.of(empty)));
  }

  @Test
  void itemsJoinedAreTheirJsonSeparatedByCommas() {
    var items =
        List.of(InputItem.functionCall("c1", "t", "{}"), InputItem.functionCallOutput("c1", "ok"));

    assertEquals(CALL_AND_RESULT, text(RequestJson.joined(items)));
  }

  @Test
  void encodedItemsWrittenByJacksonAreTheirJsonAsItIs() {
    var request =
        ResponsesRequest.newBuilder().withModel("m").withInput(List.of(HI, ENCODED)).build();
    var plain = new StringWriter();
    var typed = new StringWriter();
    try (var generator = OpenAIJson.LENIENT.createGenerator(plain)) {
      ENCODED.serialize(generator, null);
    }
    try (var generator = OpenAIJson.LENIENT.createGenerator(typed)) {
      ENCODED.serializeWithType(generator, null, null);
    }

    assertEquals(
        OpenAIJson.LENIENT.readTree(RequestJson.of(request)),
        OpenAIJson.LENIENT.readTree(OpenAIJson.LENIENT.writeValueAsString(request)));
    assertEquals(CALL_AND_RESULT, plain.toString());
    assertEquals(CALL_AND_RESULT, typed.toString());
  }

  @Test
  void aValueThatCannotBeWrittenFailsAsTheProvidersException() {
    var request =
        ResponsesRequest.newBuilder()
            .withInput(
                List.of(new InputItem("message", "user", new Unwritable(), null, null, null, null)))
            .build();

    var thrown = assertThrows(OpenAIException.class, () -> RequestJson.of(request));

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
