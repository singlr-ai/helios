/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.standardapplied.helios.core.common.CostEstimate;
import com.standardapplied.helios.core.common.ValidationResult;
import com.standardapplied.helios.core.model.Response.Usage;
import com.standardapplied.helios.core.model.TransientStreamException;
import com.standardapplied.helios.core.schema.OutputSchema;
import com.standardapplied.helios.core.schema.StructuredOutputParseException;
import com.standardapplied.helios.core.schema.SubmitValidationException;
import com.standardapplied.helios.core.test.Await;
import com.standardapplied.helios.testing.ModelStreams;
import com.standardapplied.helios.testing.ScriptedModel;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link AgentSession#runStructured}: every way a typed run ends is a value that keeps its
 * terminal, and the typed {@code runBlocking} is that value, unwrapped.
 */
final class RunStructuredTest {

  public record Answer(String kind, String body) {}

  public record Other(String name) {}

  private static final OutputSchema<Answer> SCHEMA = OutputSchema.of(Answer.class);
  private static final OutputSchema<Answer> PEOPLE_ONLY =
      OutputSchema.of(Answer.class)
          .withSubmitValidator(
              answer ->
                  "people".equals(answer.kind())
                      ? ValidationResult.success()
                      : ValidationResult.failure("kind must be 'people'"));
  private static final String PEOPLE = "{\"kind\":\"people\",\"body\":\"b\"}";
  private static final String EVENTS = "{\"kind\":\"events\",\"body\":\"b\"}";
  private static final UserMessage ASK = UserMessage.text("go");

  private static SessionOptions.Builder options(ScriptedModel model) {
    return SessionOptions.newBuilder().withModel(model).withSessionId("sess-structured-result");
  }

  private static SessionOptions.Builder withoutStreamRetry(SessionOptions.Builder options) {
    return options.withLimits(
        SessionLimits.newBuilder().withStreamRetryPolicy(StreamRetryPolicy.disabled()).build());
  }

  private static StructuredResult<Answer> run(ScriptedModel model, OutputSchema<Answer> schema) {
    try (var session = AgentSession.open(options(model).build())) {
      return session.runStructured(ASK, schema);
    }
  }

  private static ResultMessage.ErrorTransientStream transientEnding(
      TransientStreamException failure) {
    var model = ScriptedModel.newBuilder().withStreamTurn(ModelStreams.failing(failure)).build();
    try (var session = AgentSession.open(withoutStreamRetry(options(model)).build())) {
      var ended =
          assertInstanceOf(StructuredResult.Ended.class, session.runStructured(ASK, SCHEMA));
      return assertInstanceOf(ResultMessage.ErrorTransientStream.class, ended.terminal());
    }
  }

  @Test
  void aParsedAnswerIsAValueWithItsTerminal() {
    var parsed =
        assertInstanceOf(
            StructuredResult.Parsed.class,
            run(ScriptedModel.newBuilder().withTextTurn(PEOPLE).build(), SCHEMA));

    assertEquals(new Answer("people", "b"), parsed.value());
    assertEquals(PEOPLE, parsed.terminal().result());
    assertEquals("sess-structured-result", parsed.terminal().sessionId());
    assertFalse(parsed.terminal().runId().isBlank());
  }

  @Test
  void textThatIsNotJsonIsUnparsedWithItsTerminal() {
    var unparsed =
        assertInstanceOf(
            StructuredResult.Unparsed.class,
            run(ScriptedModel.newBuilder().withTextTurn("no json here").build(), SCHEMA));

    assertEquals("no json here", unparsed.terminal().result());
    assertTrue(unparsed.failure().errors().get(0).startsWith("JSON syntax error: "));
    assertEquals("no json here", unparsed.failure().rawContent());
  }

  @Test
  void anAnswerTheSubmitValidatorRejectsIsUnparsedAsASubmitValidationFailure() {
    var unparsed =
        assertInstanceOf(
            StructuredResult.Unparsed.class,
            run(ScriptedModel.newBuilder().withTextTurn(EVENTS).build(), PEOPLE_ONLY));

    assertInstanceOf(SubmitValidationException.class, unparsed.failure());
    assertEquals(EVENTS, unparsed.terminal().result());
    assertTrue(unparsed.failure().correctionMessage().contains("kind must be 'people'"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " \n\t "})
  void aBlankAnswerIsUnparsedNamingTheTypeWithItsTerminal(String blank) {
    var unparsed =
        assertInstanceOf(
            StructuredResult.Unparsed.class,
            run(ScriptedModel.newBuilder().withTextTurn(blank).build(), SCHEMA));

    assertEquals(
        List.of("run ended with Success but produced no result to parse as Answer"),
        unparsed.failure().errors());
    assertEquals(blank, unparsed.terminal().result());
  }

  @Test
  void aRunThatNeverConvergesEndsAsMaxTurnsWithItsRunId() {
    var model = ScriptedModel.newBuilder().withTextTurn(EVENTS).withTextTurn(EVENTS).build();
    var options =
        options(model)
            .withOutputSchema(PEOPLE_ONLY)
            .withLimits(SessionLimits.newBuilder().withMaxTurns(2).build());

    try (var session = AgentSession.open(options.build())) {
      var ended =
          assertInstanceOf(StructuredResult.Ended.class, session.runStructured(ASK, PEOPLE_ONLY));

      var terminal = assertInstanceOf(ResultMessage.ErrorMaxTurns.class, ended.terminal());
      assertFalse(terminal.runId().isBlank());
    }
  }

  @Test
  void aCancelledRunEndsAsCancelledWithItsRunId() {
    var entered = new CountDownLatch(1);
    var model =
        ScriptedModel.newBuilder().withStreamTurn(ModelStreams.stalled(entered::countDown)).build();

    try (var session = AgentSession.open(options(model).build())) {
      var outcome = new CompletableFuture<StructuredResult<Answer>>();
      Thread.ofVirtual().start(() -> outcome.complete(session.runStructured(ASK, SCHEMA)));
      Await.latch("the model stream to be read", entered);
      session.interrupt();

      var ended =
          assertInstanceOf(StructuredResult.Ended.class, Await.value("the outcome", outcome));

      var terminal = assertInstanceOf(ResultMessage.Cancelled.class, ended.terminal());
      assertFalse(terminal.runId().isBlank());
    }
  }

  @Test
  void aTransientStreamFailureEndsWithTheProvidersWaitAndTheRunId() {
    var terminal =
        transientEnding(
            new TransientStreamException(
                "overloaded", null, "test", Optional.of(Duration.ofSeconds(30))));

    assertFalse(terminal.runId().isBlank());
    assertEquals(Optional.of(Duration.ofSeconds(30)), terminal.retryAfter());
  }

  @Test
  void aTransientStreamFailureWithoutAWaitEndsWithAnEmptyRetryAfter() {
    var terminal = transientEnding(new TransientStreamException("reset", null, "test"));

    assertEquals(Optional.empty(), terminal.retryAfter());
  }

  @Test
  void aSchemaThatDiffersFromTheSessionsIsRefusedBeforeAnythingIsSent() {
    var model = ScriptedModel.newBuilder().withTextTurn(PEOPLE).build();
    var other = OutputSchema.of(Other.class);

    try (var session = AgentSession.open(options(model).withOutputSchema(SCHEMA).build())) {
      var refused =
          assertThrows(IllegalArgumentException.class, () -> session.runStructured(ASK, other));

      assertEquals(
          "runBlocking schema "
              + Other.class.getName()
              + " differs from the session's output schema "
              + Answer.class.getName(),
          refused.getMessage());
      assertEquals(List.of(), model.calls());
    }
  }

  @Test
  void nullArgumentsAreRefused() {
    var model = ScriptedModel.newBuilder().withTextTurn(PEOPLE).build();
    try (var session = AgentSession.open(options(model).build())) {
      assertEquals(
          "message must not be null",
          assertThrows(NullPointerException.class, () -> session.runStructured(null, SCHEMA))
              .getMessage());
      assertEquals(
          "schema must not be null",
          assertThrows(NullPointerException.class, () -> session.runStructured(ASK, null))
              .getMessage());
    }
  }

  @Test
  void theTypedRunBlockingReturnsTheParsedValue() {
    var model = ScriptedModel.newBuilder().withTextTurn(PEOPLE).build();
    try (var session = AgentSession.open(options(model).build())) {
      assertEquals(new Answer("people", "b"), session.runBlocking(ASK, SCHEMA));
    }
  }

  @Test
  void theTypedRunBlockingThrowsTheUnparsedFailureItself() {
    var model = ScriptedModel.newBuilder().withTextTurn(EVENTS).build();
    try (var session = AgentSession.open(options(model).build())) {
      var thrown =
          assertThrows(
              StructuredOutputParseException.class, () -> session.runBlocking(ASK, PEOPLE_ONLY));

      assertInstanceOf(SubmitValidationException.class, thrown);
    }
  }

  private static ResultMessage.Success success() {
    return new ResultMessage.Success(
        "s", "r", "answer", Usage.of(1, 1), CostEstimate.ofUsd(0.0), Duration.ZERO, List.of());
  }

  private static ResultMessage.Cancelled cancelled() {
    return new ResultMessage.Cancelled(
        "s", "r", "stop", Usage.of(1, 1), CostEstimate.ofUsd(0.0), Duration.ZERO);
  }

  private static StructuredOutputParseException failure() {
    return new StructuredOutputParseException(List.of("bad"), "raw");
  }

  @Test
  void everyCaseExposesItsTerminal() {
    var success = success();
    var cancelled = cancelled();

    assertSame(success, new StructuredResult.Parsed<>(success, "v").terminal());
    assertSame(success, new StructuredResult.Unparsed<String>(success, failure()).terminal());
    assertSame(cancelled, new StructuredResult.Ended<String>(cancelled).terminal());
  }

  @Test
  void theCasesRefuseWhatTheyCannotHold() {
    var success = success();
    var failure = failure();

    assertEquals(
        "terminal must not be null",
        assertThrows(NullPointerException.class, () -> new StructuredResult.Parsed<>(null, "v"))
            .getMessage());
    assertEquals(
        "value must not be null",
        assertThrows(NullPointerException.class, () -> new StructuredResult.Parsed<>(success, null))
            .getMessage());
    assertEquals(
        "terminal must not be null",
        assertThrows(
                NullPointerException.class,
                () -> new StructuredResult.Unparsed<String>(null, failure))
            .getMessage());
    assertEquals(
        "failure must not be null",
        assertThrows(
                NullPointerException.class,
                () -> new StructuredResult.Unparsed<String>(success, null))
            .getMessage());
    assertEquals(
        "terminal must not be null",
        assertThrows(NullPointerException.class, () -> new StructuredResult.Ended<String>(null))
            .getMessage());
    assertEquals(
        "terminal must not be a Success; a successful run is Parsed or Unparsed",
        assertThrows(
                IllegalArgumentException.class, () -> new StructuredResult.Ended<String>(success))
            .getMessage());
  }
}
