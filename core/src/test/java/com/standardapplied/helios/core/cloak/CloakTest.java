/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.model.CloseableIterator;
import com.standardapplied.helios.core.model.FinishReason;
import com.standardapplied.helios.core.model.InlineFile;
import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.MessageEncodings;
import com.standardapplied.helios.core.model.Model;
import com.standardapplied.helios.core.model.ModelChunk;
import com.standardapplied.helios.core.model.ModelChunk.MessageStop;
import com.standardapplied.helios.core.model.ModelChunk.TextDelta;
import com.standardapplied.helios.core.model.ModelChunk.ThinkingDelta;
import com.standardapplied.helios.core.model.ModelChunk.ToolUseStop;
import com.standardapplied.helios.core.model.Response;
import com.standardapplied.helios.core.model.Response.Usage;
import com.standardapplied.helios.core.model.ToolCall;
import com.standardapplied.helios.core.schema.OutputSchema;
import com.standardapplied.helios.core.schema.RawOutputCapturePolicy;
import com.standardapplied.helios.core.tool.Tool;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class CloakTest {

  private static final MessageStop STOP = new MessageStop("STOP", Usage.of(1, 2), Map.of());
  private static final OutputSchema<Answer> SCHEMA = OutputSchema.of(Answer.class);

  private static final Detector NAMES =
      PatternDetector.newBuilder().withPattern("NAME", Pattern.compile("Ann \"A\" Lee|Bo")).build();

  private record Answer(String who) {}

  /** A model that records each request and answers every one with the same chunks. */
  private static final class Recording implements Model {
    private final List<ModelChunk> answer;
    final List<List<Message>> requests = new ArrayList<>();
    final List<OutputSchema<?>> schemas = new ArrayList<>();
    final List<MessageEncodings> encodings = new ArrayList<>();
    int closes;

    Recording(ModelChunk... answer) {
      this.answer = List.of(answer);
    }

    @Override
    public CloseableIterator<ModelChunk> chatStream(List<Message> messages, List<Tool> tools) {
      requests.add(messages);
      return CloseableIterator.of(answer.iterator());
    }

    @Override
    public CloseableIterator<ModelChunk> chatStream(
        List<Message> messages, List<Tool> tools, OutputSchema<?> outputSchema) {
      schemas.add(outputSchema);
      return chatStream(messages, tools);
    }

    @Override
    public CloseableIterator<ModelChunk> chatStream(
        List<Message> messages, List<Tool> tools, MessageEncodings encodings) {
      this.encodings.add(encodings);
      return chatStream(messages, tools);
    }

    @Override
    public CloseableIterator<ModelChunk> chatStream(
        List<Message> messages,
        List<Tool> tools,
        OutputSchema<?> outputSchema,
        MessageEncodings encodings) {
      this.encodings.add(encodings);
      return chatStream(messages, tools, outputSchema);
    }

    @Override
    public <T> Response<T> structured(Response<Void> response, OutputSchema<T> outputSchema) {
      return Response.newBuilder(outputSchema.type())
          .withContent(response.content())
          .withParsed(outputSchema.type().cast(new Answer(response.content())))
          .build();
    }

    @Override
    public String id() {
      return "recording-1";
    }

    @Override
    public String provider() {
      return "test";
    }

    @Override
    public int contextWindow() {
      return 1000;
    }

    @Override
    public int maxOutputTokens() {
      return 100;
    }

    @Override
    public RawOutputCapturePolicy rawOutputCapturePolicy() {
      return RawOutputCapturePolicy.DISABLED;
    }

    @Override
    public void close() {
      closes++;
    }
  }

  private static Cloak cloak() {
    return Cloak.newBuilder().withDetector(NAMES).build();
  }

  private static List<ModelChunk> read(CloseableIterator<ModelChunk> stream) {
    var chunks = new ArrayList<ModelChunk>();
    try (stream) {
      while (stream.hasNext()) {
        chunks.add(stream.next());
      }
    }
    return chunks;
  }

  @Test
  void theModelIsSentPlaceholdersAndItsAnswerComesBackWithTheValues() {
    var model =
        new Recording(
            new ThinkingDelta("[NAME_2] asks about [NAME_1]"),
            new TextDelta("Dear [NA"),
            new TextDelta("ME_1], "),
            new ToolUseStop(new ToolCall("c1", "mail", Map.of("to", "[NAME_2]"))),
            STOP);
    var system = Message.system("Be brief.");

    var chunks =
        read(
            cloak()
                .wrap(model)
                .chatStream(List.of(system, Message.user("Ann \"A\" Lee wrote to Bo")), List.of()));

    assertEquals(
        List.of(List.of(system, Message.user("[NAME_1] wrote to [NAME_2]"))), model.requests);
    assertSame(system, model.requests.getFirst().getFirst());
    assertEquals(
        List.of(
            new ThinkingDelta("Bo asks about Ann \"A\" Lee"),
            new TextDelta("Dear "),
            new TextDelta("Ann \"A\" Lee, "),
            new ToolUseStop(new ToolCall("c1", "mail", Map.of("to", "Bo"))),
            STOP),
        chunks);
  }

  @Test
  void aStructuredTurnIsRestoredAsJsonTextAndCarriesItsSchema() {
    var model = new Recording(new TextDelta("{\"who\":\"[NAME_1]\"}"), STOP);

    var chunks =
        read(
            cloak()
                .wrap(model)
                .chatStream(List.of(Message.user("Ann \"A\" Lee")), List.of(), SCHEMA));

    assertEquals(List.of(new TextDelta("{\"who\":\"Ann \\\"A\\\" Lee\"}"), STOP), chunks);
    assertEquals(List.of(SCHEMA), model.schemas);
    assertEquals(List.of(List.of(Message.user("[NAME_1]"))), model.requests);
  }

  @Test
  void theConversationsEncodingsReachTheWrappedModelWithTheCloakedMessages() {
    var model = new Recording(new TextDelta("Hello [NAME_1]"), STOP);
    var cloaked = cloak().wrap(model);
    var encodings = new MessageEncodings();
    var asked = Message.user("I am Bo");

    var text = read(cloaked.chatStream(List.of(asked), List.of(), encodings));
    var structured = read(cloaked.chatStream(List.of(asked), List.of(), SCHEMA, encodings));

    assertEquals(List.of(new TextDelta("Hello Bo"), STOP), text);
    assertEquals(List.of(new TextDelta("Hello Bo"), STOP), structured);
    assertEquals(List.of(encodings, encodings), model.encodings);
    assertEquals(List.of(SCHEMA), model.schemas);
    assertEquals(List.of(Message.user("I am [NAME_1]")), model.requests.getFirst());
  }

  @Test
  void aGrowingHistoryCloaksToEqualMessagesSoTheirEncodingsAreReused() {
    var model = new Recording(new TextDelta("Noted."), STOP);
    var cloaked = cloak().wrap(model);
    var encodings = new MessageEncodings();
    var first = List.of(Message.user("Ann \"A\" Lee wrote to Bo"));
    var grown = List.of(first.getFirst(), Message.assistant("Noted."), Message.user("Bo again"));

    read(cloaked.chatStream(first, List.of(), encodings));
    read(cloaked.chatStream(grown, List.of(), encodings));

    assertEquals(model.requests.getFirst(), model.requests.getLast().subList(0, 1));
    assertEquals(Message.user("[NAME_2] again"), model.requests.getLast().getLast());
  }

  @Test
  void theEncodingsOverloadsRejectNullEncodings() {
    var cloaked = cloak().wrap(new Recording(STOP));
    var messages = List.of(Message.user("Bo"));

    assertThrows(
        NullPointerException.class,
        () -> cloaked.chatStream(messages, List.of(), (MessageEncodings) null));
    assertThrows(
        NullPointerException.class, () -> cloaked.chatStream(messages, List.of(), SCHEMA, null));
  }

  @Test
  void theBlockingChatDrainsTheRestoredStream() {
    var model = new Recording(new TextDelta("Hello [NAME_1]"), STOP);

    var response = cloak().wrap(model).chat(List.of(Message.user("I am Bo")), List.of());

    assertEquals("Hello Bo", response.content());
    assertEquals(FinishReason.STOP, response.finishReason());
  }

  @Test
  void theBlockingStructuredChatHasTheWrappedModelParseTheRestoredAnswer() {
    var model = new Recording(new TextDelta("{\"who\":\"[NAME_1]\"}"), STOP);

    var response = cloak().wrap(model).chat(List.of(Message.user("Bo")), List.of(), SCHEMA);

    assertEquals(new Answer("{\"who\":\"Bo\"}"), response.parsed());
    assertEquals("{\"who\":\"Bo\"}", response.content());
    assertEquals(List.of(SCHEMA), model.schemas);
    assertEquals(List.of(List.of(Message.user("[NAME_1]"))), model.requests);
  }

  @Test
  void aModelWithoutStructuredOutputRefusesTheStructuredFormOfAnAnswer() {
    var response = Response.newBuilder().withContent("{}").build();

    assertThrows(
        UnsupportedOperationException.class,
        () -> cloak().wrap(new Echo()).structured(response, SCHEMA));
  }

  @Test
  void eachCallNumbersItsOwnPlaceholdersAndRestoresOnlyThose() {
    var model = new Recording(new TextDelta("[NAME_1] and [NAME_2]"), STOP);
    var wrapped = cloak().wrap(model);

    var first = read(wrapped.chatStream(List.of(Message.user("Bo then Ann \"A\" Lee")), List.of()));
    var second = read(wrapped.chatStream(List.of(Message.user("Ann \"A\" Lee")), List.of()));

    assertEquals(List.of(new TextDelta("Bo and Ann \"A\" Lee"), STOP), first);
    assertEquals(List.of(new TextDelta("Ann \"A\" Lee and [NAME_2]"), STOP), second);
  }

  @Test
  void theObserverIsToldTheDistinctValuesPerLabelBeforeTheRequestIsSent() {
    var model = new Recording(STOP);
    var seen = new ArrayList<Object>();
    var cloak =
        Cloak.newBuilder()
            .withDetector(NAMES)
            .withDetector(
                PatternDetector.newBuilder().withStandardPattern(StandardPattern.EMAIL).build())
            .withObserver(
                counts -> {
                  seen.add(counts);
                  seen.add(model.requests.size());
                })
            .build();

    read(
        cloak
            .wrap(model)
            .chatStream(List.of(Message.user("Bo, Bo, bo@x.io, Ann \"A\" Lee")), List.of()));

    assertEquals(List.of(Map.of("NAME", 2, "EMAIL", 1), 0), seen);
  }

  @Test
  void anObserverThatThrowsFailsTheCallBeforeAnythingIsSent() {
    var model = new Recording(STOP);
    var failure = new IllegalStateException("audit log is down");
    var wrapped =
        Cloak.newBuilder()
            .withDetector(NAMES)
            .withObserver(
                counts -> {
                  throw failure;
                })
            .build()
            .wrap(model);

    var thrown =
        assertThrows(
            IllegalStateException.class,
            () -> wrapped.chatStream(List.of(Message.user("Bo")), List.of()));

    assertSame(failure, thrown);
    assertEquals(List.of(), model.requests);
  }

  @Test
  void aDetectorThatThrowsFailsTheCallBeforeAnythingIsSent() {
    var model = new Recording(STOP);
    Detector broken =
        text -> {
          throw new IllegalStateException("model file missing");
        };
    var wrapped = Cloak.newBuilder().withDetector(broken).build().wrap(model);

    assertThrows(
        CloakException.class,
        () -> wrapped.chatStream(List.of(Message.user("Bo")), List.of(), SCHEMA));

    assertEquals(List.of(), model.requests);
  }

  @Test
  void anAttachmentIsRefusedUnlessThePolicySendsItUncloaked() {
    var withFile = Message.user("Bo's scan", List.of(InlineFile.of(new byte[] {1}, "image/png")));
    var refused = new Recording(STOP);
    var sent = new Recording(STOP);

    assertThrows(
        CloakException.class, () -> cloak().wrap(refused).chatStream(List.of(withFile), List.of()));
    read(
        Cloak.newBuilder()
            .withDetector(NAMES)
            .withAttachmentPolicy(AttachmentPolicy.SEND_UNCLOAKED)
            .build()
            .wrap(sent)
            .chatStream(List.of(withFile), List.of()));

    assertEquals(List.of(), refused.requests);
    assertEquals(
        List.of(List.of(Message.user("[NAME_1]'s scan", withFile.inlineFiles()))), sent.requests);
  }

  @Test
  void theWrappedModelAnswersForTheModelItWrapsAndClosesIt() {
    var model = new Recording(STOP);

    var wrapped = cloak().wrap(model);
    wrapped.close();

    assertEquals("recording-1", wrapped.id());
    assertEquals("test", wrapped.provider());
    assertEquals(1000, wrapped.contextWindow());
    assertEquals(100, wrapped.maxOutputTokens());
    assertEquals(RawOutputCapturePolicy.DISABLED, wrapped.rawOutputCapturePolicy());
    assertEquals(1, model.closes);
  }

  @Test
  void aCloakNeedsADetector() {
    var ex = assertThrows(IllegalStateException.class, () -> Cloak.newBuilder().build());
    assertEquals("A cloak needs at least one detector", ex.getMessage());
  }

  @Test
  void nullsAreRefusedByName() {
    var builder = Cloak.newBuilder();
    var cloak = cloak();

    assertEquals(
        "detector must not be null",
        assertThrows(NullPointerException.class, () -> builder.withDetector(null)).getMessage());
    assertEquals(
        "attachmentPolicy must not be null",
        assertThrows(NullPointerException.class, () -> builder.withAttachmentPolicy(null))
            .getMessage());
    assertEquals(
        "observer must not be null",
        assertThrows(NullPointerException.class, () -> builder.withObserver(null)).getMessage());
    assertEquals(
        "model must not be null",
        assertThrows(NullPointerException.class, () -> cloak.wrap(null)).getMessage());
  }

  /** A model that answers each request with its last message's text, one character a chunk. */
  private static final class Echo implements Model {
    @Override
    public CloseableIterator<ModelChunk> chatStream(List<Message> messages, List<Tool> tools) {
      var chunks = new ArrayList<ModelChunk>();
      messages.getLast().content().chars().forEach(c -> chunks.add(new TextDelta("" + (char) c)));
      chunks.add(STOP);
      return CloseableIterator.of(chunks.iterator());
    }

    @Override
    public String id() {
      return "echo";
    }

    @Override
    public String provider() {
      return "test";
    }
  }

  @Test
  void whateverTheTextAnEchoedRequestComesBackAsItWasWritten() {
    var alphabet = "[]_A1Bo ";
    var random = new Random(42);
    var echo =
        Cloak.newBuilder()
            .withDetector(
                PatternDetector.newBuilder()
                    .withPattern("A", Pattern.compile("Bo|A1|\\[A"))
                    .build())
            .build()
            .wrap(new Echo());
    for (var round = 0; round < 20_000; round++) {
      var text = new StringBuilder();
      for (var length = 1 + random.nextInt(14); length > 0; length--) {
        text.append(alphabet.charAt(random.nextInt(alphabet.length())));
      }
      var written = text.toString();

      var answer = echo.chat(List.of(Message.user(written)), List.of());

      assertEquals(written, answer.content());
    }
  }

  @Test
  void aShortFormOfANameIsCloakedWhereItStandsAndInLaterMessagesAndRestored() {
    var model = new Recording(new TextDelta("[PERSON_2] is [PERSON_1]"), STOP);
    var fullNames =
        PatternDetector.newBuilder()
            .withPattern("PERSON", Pattern.compile("Alan Whitfield"))
            .build();
    var cloak =
        Cloak.newBuilder().withDetector(new NamePartsDetector(fullNames, Set.of("PERSON"))).build();
    var messages =
        List.of(
            Message.user("Alan Whitfield called. Whitfield will call again."),
            Message.user("Who is Whitfield?"));

    var chunks = read(cloak.wrap(model).chatStream(messages, List.of()));

    assertEquals(
        List.of(
            List.of(
                Message.user("[PERSON_1] called. [PERSON_2] will call again."),
                Message.user("Who is [PERSON_2]?"))),
        model.requests);
    assertEquals(List.of(new TextDelta("Whitfield is Alan Whitfield"), STOP), chunks);
  }
}
