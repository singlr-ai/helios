/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.common.HttpClientFactory;
import com.standardapplied.helios.core.model.CloseableIterator;
import com.standardapplied.helios.core.model.FinishReason;
import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.MessageEncodings;
import com.standardapplied.helios.core.model.ModelConfig;
import com.standardapplied.helios.core.model.Response;
import com.standardapplied.helios.core.model.StreamEvent;
import com.standardapplied.helios.core.model.ToolCall;
import com.standardapplied.helios.core.schema.OutputSchema;
import com.standardapplied.helios.core.schema.StructuredContentParser;
import com.standardapplied.helios.core.test.StreamRead;
import com.standardapplied.helios.core.tool.Tool;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/** A streaming model builds a conversation's request with the encodings its caller passes. */
class StreamingModelEncodingsTest {

  record Answer(String summary) {}

  private static final List<Message> MESSAGES = List.of(Message.user("hi"));
  private static final OutputSchema<Answer> SCHEMA = OutputSchema.of(Answer.class);
  private static final Response<Void> TOOL_TURN =
      Response.newBuilder()
          .withToolCalls(List.of(ToolCall.newBuilder().withId("c").withName("t").build()))
          .withFinishReason(FinishReason.TOOL_CALLS)
          .build();

  private final List<MessageEncodings> given = new CopyOnWriteArrayList<>();
  private final List<String> sent = new CopyOnWriteArrayList<>();

  @Test
  void bothStreamsBuildTheirRequestsWithTheCallersEncodings() {
    var model = model(new EncodingsRecorder());
    var encodings = new MessageEncodings();

    StreamRead.of(model.chatStream(MESSAGES, List.of(), encodings));
    StreamRead.of(model.chatStream(MESSAGES, List.of(), SCHEMA, encodings));

    assertEquals(List.of(encodings, encodings), given);
    assertEquals(List.of("text with encodings", "structured with encodings"), sent);
  }

  @Test
  void aFactoryThatIgnoresEncodingsBuildsItsPlainRequest() {
    var model = model((messages, tools, outputSchema) -> "plain");

    StreamRead.of(model.chatStream(MESSAGES, List.of(), new MessageEncodings()));

    assertEquals(List.of("plain"), sent);
  }

  @Test
  void nullEncodingsAreRejectedBeforeAnythingIsSent() {
    var model = model(new EncodingsRecorder());

    assertThrows(
        NullPointerException.class,
        () -> model.chatStream(MESSAGES, List.of(), (MessageEncodings) null));
    assertThrows(
        NullPointerException.class, () -> model.chatStream(MESSAGES, List.of(), SCHEMA, null));
    assertEquals(List.of(), sent);
  }

  private StreamingModel<String> model(RequestFactory<String> requests) {
    return StreamingModel.<String>newBuilder()
        .withId("acme-1")
        .withProvider("acme")
        .withConfig(ModelConfig.newBuilder().build())
        .withHttpClient(HttpClientFactory.create())
        .withRequests(requests)
        .withExchange(this::answer)
        .withFailure(
            (message, status, cause) ->
                new StreamingModelTest.AcmeException(message, status, cause))
        .withJson(new StructuredContentParser.JsonAdapter(json -> Map.of(), (map, type) -> null))
        .build();
  }

  private CloseableIterator<StreamEvent> answer(String request) {
    sent.add(request);
    return CloseableIterator.of(List.<StreamEvent>of(new StreamEvent.Done(TOOL_TURN)).iterator());
  }

  /** Builds a request naming its kind, recording the encodings it was built with. */
  private final class EncodingsRecorder implements RequestFactory<String> {

    @Override
    public String build(
        List<Message> messages, List<Tool> tools, Map<String, Object> outputSchema) {
      throw new AssertionError("built without the encodings");
    }

    @Override
    public String build(
        List<Message> messages,
        List<Tool> tools,
        Map<String, Object> outputSchema,
        MessageEncodings encodings) {
      given.add(encodings);
      return (outputSchema == null ? "text" : "structured") + " with encodings";
    }
  }
}
