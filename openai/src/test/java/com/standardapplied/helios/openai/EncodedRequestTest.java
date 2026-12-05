/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.openai;

import static com.standardapplied.helios.openai.OpenAIFixture.requests;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.model.InlineFile;
import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.MessageEncodings;
import com.standardapplied.helios.core.model.ModelConfig;
import com.standardapplied.helios.core.model.ToolCall;
import com.standardapplied.helios.core.tool.Tool;
import com.standardapplied.helios.core.tool.ToolResult;
import com.standardapplied.helios.openai.api.OpenAIJson;
import com.standardapplied.helios.openai.api.ResponsesRequest;
import com.standardapplied.helios.openai.api.ResponsesRequest.EncodedItems;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * A request built with a conversation's {@link MessageEncodings} is sent as the same JSON as one
 * built without, on every call of a conversation, whatever the conversation holds and however it
 * changes; only each message's encoded items are reused.
 */
class EncodedRequestTest {

  private static final List<Tool> TOOLS = List.of(tool("lookup"));
  private static final OpenAIRequestBuilder REQUESTS =
      requests(OpenAIModelId.GPT_6_SOL, ModelConfig.of("k"));

  @Test
  void everyCallOfAGrowingConversationSendsTheSameJsonAsWithoutEncodings() {
    var conversation = conversation();
    var encodings = new MessageEncodings();

    for (var size = 1; size <= conversation.size(); size++) {
      assertSameJson(conversation.subList(0, size), null, encodings);
    }
  }

  @Test
  void eachMessagesItemsAreReusedOnceEncoded() {
    var conversation = conversation();
    var encodings = new MessageEncodings();

    var first = REQUESTS.build(conversation, TOOLS, null, encodings).input();
    var second = REQUESTS.build(conversation, TOOLS, null, encodings).input();

    assertEquals(conversation.size() - 1, second.size());
    for (var i = 0; i < first.size(); i++) {
      assertSame(((EncodedItems) first.get(i)).json(), ((EncodedItems) second.get(i)).json());
    }
  }

  @Test
  void aRewrittenHistoryIsSentAsItNowStands() {
    var encodings = new MessageEncodings();
    var compacted =
        new ArrayList<>(
            List.of(
                Message.system("Be brief."),
                Message.user("Summary: the user asked about profiles."),
                Message.assistant("Understood.")));

    assertSameJson(conversation(), null, encodings);
    assertSameJson(compacted, null, encodings);
    compacted.add(Message.user("More."));
    assertSameJson(compacted, null, encodings);
  }

  @Test
  void aStructuredRequestIsTheSameJsonAsWithoutEncodings() {
    assertSameJson(conversation(), Map.of("type", "object"), new MessageEncodings());
  }

  @Test
  void nullEncodingsAreRejected() {
    var conversation = List.of(Message.user("Hi"));

    assertThrows(NullPointerException.class, () -> REQUESTS.build(conversation, TOOLS, null, null));
  }

  private static void assertSameJson(
      List<Message> conversation, Map<String, Object> schema, MessageEncodings encodings) {
    var plain = REQUESTS.build(conversation, TOOLS, schema);
    var encoded = REQUESTS.build(conversation, TOOLS, schema, encodings);

    assertEquals(tree(plainJson(plain)), tree(RequestJson.of(encoded)));
  }

  /** The bytes a request was sent as before encodings: its whole JSON string in UTF-8. */
  private static byte[] plainJson(ResponsesRequest request) {
    return OpenAIJson.LENIENT.writeValueAsString(request).getBytes(StandardCharsets.UTF_8);
  }

  private static JsonNode tree(byte[] json) {
    return OpenAIJson.LENIENT.readTree(json);
  }

  /**
   * One of each kind of message: system text, a user turn with characters JSON escapes and a lone
   * surrogate, attachments, an assistant turn with text and two tool calls, one with only a call,
   * an empty one, the calls' results, and plain turns after them.
   */
  private static List<Message> conversation() {
    var png = InlineFile.of(new byte[] {(byte) 0x89, 'P', 'N', 'G', 1, 2}, "image/png");
    var pdf = InlineFile.of("%PDF-1.4".getBytes(StandardCharsets.UTF_8), "application/pdf");
    var first = call("call_1", Map.of("q", "café ☕"));
    var second = call("call_2", Map.of());
    var third = call("call_3", Map.of("id", "p012"));
    return List.of(
        Message.system("Be brief."),
        Message.user("Hello \"there\" \\ tab\t line\n emoji 😀 lone \uD800 end"),
        Message.assistant("Checking two.", List.of(first, second)),
        Message.tool("call_1", "lookup", "one"),
        Message.tool("call_2", "lookup", "two"),
        Message.user("Look at these.", List.of(png, pdf)),
        Message.assistant(List.of(third)),
        Message.tool("call_3", "lookup", "three"),
        Message.assistant(""),
        Message.user("Thanks."),
        Message.assistant("You're welcome."),
        Message.user("Bye."));
  }

  private static ToolCall call(String id, Map<String, Object> arguments) {
    return ToolCall.newBuilder().withId(id).withName("lookup").withArguments(arguments).build();
  }

  private static Tool tool(String name) {
    return Tool.newBuilder()
        .withName(name)
        .withDescription(name)
        .withExecutor((args, ctx) -> ToolResult.success("ok"))
        .build();
  }
}
