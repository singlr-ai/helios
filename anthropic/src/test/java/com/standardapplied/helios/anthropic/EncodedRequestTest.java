/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.anthropic;

import static com.standardapplied.helios.anthropic.AnthropicFixture.requests;
import static com.standardapplied.helios.anthropic.AnthropicFixture.underCurrentPrompt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.anthropic.api.AnthropicJson;
import com.standardapplied.helios.anthropic.api.MessagesRequest;
import com.standardapplied.helios.anthropic.api.MessagesRequest.EncodedEntry;
import com.standardapplied.helios.anthropic.api.MessagesRequest.Entry;
import com.standardapplied.helios.anthropic.api.MessagesRequest.MessageEntry;
import com.standardapplied.helios.core.model.InlineFile;
import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.MessageEncodings;
import com.standardapplied.helios.core.model.ModelConfig;
import com.standardapplied.helios.core.model.ToolCall;
import com.standardapplied.helios.core.tool.Tool;
import com.standardapplied.helios.core.tool.ToolResult;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * A request built with a conversation's {@link MessageEncodings} is sent as the same JSON as one
 * built without, on every call of a conversation, whatever the conversation holds and however it
 * changes; only its encoded messages are reused.
 */
class EncodedRequestTest {

  private static final String THINKING = "[{\"text\":\"Weighing it.\",\"signature\":\"sig-1\"}]";
  private static final String RAW =
      "[{\"type\":\"text\",\"text\":\"Found it.\"},"
          + "{\"type\":\"tool_use\",\"id\":\"toolu_9\",\"name\":\"lookup\",\"input\":{}}]";
  private static final List<Tool> TOOLS = List.of(tool("lookup"));
  private static final List<Tool> OTHER_TOOLS = List.of(tool("lookup"), tool("search"));
  private static final ModelConfig CONFIG = ModelConfig.of("k");

  @Test
  void everyCallOfAGrowingConversationSendsTheSameJsonAsWithoutEncodings() {
    for (var policy : List.of(CachePolicy.shortLived(), CachePolicy.disabled())) {
      for (var model :
          List.of(AnthropicModelId.CLAUDE_OPUS_5_5, AnthropicModelId.CLAUDE_SONNET_5_5)) {
        var requests = requests(model, CONFIG, policy);
        var conversation = conversation(requests);
        var encodings = new MessageEncodings();
        for (var size = 1; size <= conversation.size(); size++) {
          assertSameJson(requests, conversation.subList(0, size), TOOLS, encodings);
        }
      }
    }
  }

  @Test
  void theMessagesBeforeTheLastTwoAreReusedOnceEncoded() {
    var requests = requests(AnthropicModelId.CLAUDE_OPUS_5_5, CONFIG);
    var conversation = conversation(requests);
    var encodings = new MessageEncodings();

    var first = requests.build(conversation, TOOLS, null, encodings).body().messages();
    var second = requests.build(conversation, TOOLS, null, encodings).body().messages();

    for (var i = 0; i < first.size() - PromptCache.MARKED_MESSAGES; i++) {
      assertSame(json(first.get(i)), json(second.get(i)));
    }
    assertInstanceOf(MessageEntry.class, second.get(second.size() - 2));
    assertInstanceOf(MessageEntry.class, second.getLast());
  }

  @Test
  void aConversationOfTwoMessagesHasNothingToReuse() {
    var requests = requests(AnthropicModelId.CLAUDE_OPUS_5_5, CONFIG);
    var encodings = new MessageEncodings();
    var conversation = List.of(Message.user("Hi"), Message.assistant("Hello"));

    var messages = requests.build(conversation, TOOLS, null, encodings).body().messages();

    assertEquals(2, messages.size());
    messages.forEach(entry -> assertInstanceOf(MessageEntry.class, entry));
  }

  @Test
  void aChangedPromptSendsTheReasoningItStillAllowsAndNoMore() {
    var requests = requests(AnthropicModelId.CLAUDE_OPUS_5_5, CONFIG);
    var conversation = conversation(requests);
    var encodings = new MessageEncodings();

    assertSameJson(requests, conversation, TOOLS, encodings);
    assertSameJson(requests, conversation, OTHER_TOOLS, encodings);
    assertSameJson(requests, conversation, TOOLS, encodings);
  }

  @Test
  void aRewrittenHistoryIsSentAsItNowStands() {
    var requests = requests(AnthropicModelId.CLAUDE_OPUS_5_5, CONFIG);
    var conversation = conversation(requests);
    var encodings = new MessageEncodings();
    var compacted =
        new ArrayList<>(
            List.of(
                Message.system("Be brief."),
                Message.user("Summary: the user asked about profiles."),
                Message.assistant("Understood."),
                Message.user("Continue.")));

    assertSameJson(requests, conversation, TOOLS, encodings);
    assertSameJson(requests, compacted, TOOLS, encodings);
    compacted.addAll(List.of(Message.assistant("Continuing."), Message.user("More.")));
    assertSameJson(requests, compacted, TOOLS, encodings);
  }

  @Test
  void aStructuredRequestIsTheSameJsonAsWithoutEncodings() {
    var requests = requests(AnthropicModelId.CLAUDE_SONNET_5_5, CONFIG);
    var schema = Map.<String, Object>of("type", "object");
    var conversation = conversation(requests);
    var encodings = new MessageEncodings();

    requests.build(conversation, TOOLS, schema, encodings);

    assertEquals(
        tree(plainJson(requests.build(conversation, TOOLS, schema).body())),
        tree(RequestJson.of(requests.build(conversation, TOOLS, schema, encodings).body())));
  }

  @Test
  void aContinuationOfAnEncodedRequestIsTheSameJsonAsOfAPlainOne() {
    var requests = requests(AnthropicModelId.CLAUDE_OPUS_5_5, CONFIG);
    var conversation = conversation(requests);
    var encodings = new MessageEncodings();
    requests.build(conversation, TOOLS, null, encodings);
    var paused = new MessageEntry("assistant", List.of(Map.of("type", "text", "text", "Paused.")));

    var plain = requests.build(conversation, TOOLS, null);
    var encoded = requests.build(conversation, TOOLS, null, encodings);

    assertEquals(
        tree(plainJson(continued(plain, paused).body())),
        tree(RequestJson.of(continued(encoded, paused).body())));
  }

  @Test
  void nullEncodingsAreRejected() {
    var requests = requests(AnthropicModelId.CLAUDE_OPUS_5_5, CONFIG);
    var conversation = List.of(Message.user("Hi"));

    assertThrows(NullPointerException.class, () -> requests.build(conversation, TOOLS, null, null));
  }

  private static StampedRequest continued(StampedRequest base, MessageEntry paused) {
    var messages = new ArrayList<Entry>(base.body().messages());
    messages.add(paused);
    return base.continuationWith(messages, null);
  }

  private static void assertSameJson(
      AnthropicRequestBuilder requests,
      List<Message> conversation,
      List<Tool> tools,
      MessageEncodings encodings) {
    var plain = requests.build(conversation, tools, null);
    var encoded = requests.build(conversation, tools, null, encodings);

    assertEquals(plain.promptStamp(), encoded.promptStamp());
    assertEquals(tree(plainJson(plain.body())), tree(RequestJson.of(encoded.body())));
  }

  /** The bytes a request was sent as before encodings: its whole JSON string in UTF-8. */
  private static byte[] plainJson(MessagesRequest request) {
    return AnthropicJson.LENIENT.writeValueAsString(request).getBytes(StandardCharsets.UTF_8);
  }

  private static JsonNode tree(byte[] json) {
    return AnthropicJson.LENIENT.readTree(json);
  }

  private static byte[] json(Entry entry) {
    return ((EncodedEntry) entry).json();
  }

  /**
   * One of each kind of message: system text, a user turn with characters JSON escapes and a lone
   * surrogate, a reasoning turn calling two tools, its two results, attachments, a turn echoed
   * verbatim, and plain turns after them.
   */
  private static List<Message> conversation(AnthropicRequestBuilder requests) {
    var png = InlineFile.of(new byte[] {(byte) 0x89, 'P', 'N', 'G', 1, 2}, "image/png");
    var pdf = InlineFile.of("%PDF-1.4".getBytes(StandardCharsets.UTF_8), "application/pdf");
    var text = InlineFile.of("notes".getBytes(StandardCharsets.UTF_8), "text/plain");
    var calls =
        List.of(
            ToolCall.newBuilder()
                .withId("toolu_1")
                .withName("lookup")
                .withArguments(Map.of("q", "café ☕"))
                .build(),
            ToolCall.newBuilder().withId("toolu_2").withName("lookup").build());
    var reasoning =
        Message.assistant(
            "Checking two.", calls, Map.of(ThinkingBlock.THINKING_BLOCKS_KEY, THINKING));
    var echoed =
        Message.assistant("Found it.", List.of(), Map.of(RawContentEcho.RAW_CONTENT_KEY, RAW));
    return List.of(
        Message.system("Be brief."),
        Message.user("Hello \"there\" \\ tab\t line\n emoji 😀 lone \uD800 end"),
        underCurrentPrompt(reasoning, requests, TOOLS),
        Message.tool("toolu_1", "lookup", "one"),
        Message.tool("toolu_2", "lookup", "two"),
        Message.user("Look at these.", List.of(png, pdf, text)),
        underCurrentPrompt(echoed, requests, TOOLS),
        Message.tool("toolu_9", "lookup", "nine"),
        Message.user("Thanks."),
        Message.assistant("You're welcome."),
        Message.user("Bye."));
  }

  private static Tool tool(String name) {
    return Tool.newBuilder()
        .withName(name)
        .withDescription(name)
        .withExecutor((args, ctx) -> ToolResult.success("ok"))
        .build();
  }
}
