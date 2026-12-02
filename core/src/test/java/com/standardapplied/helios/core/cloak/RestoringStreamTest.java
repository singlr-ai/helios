/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.standardapplied.helios.core.model.ChunkDrain;
import com.standardapplied.helios.core.model.Citation;
import com.standardapplied.helios.core.model.CloseableIterator;
import com.standardapplied.helios.core.model.ModelChunk;
import com.standardapplied.helios.core.model.ModelChunk.KeepAlive;
import com.standardapplied.helios.core.model.ModelChunk.MessageStop;
import com.standardapplied.helios.core.model.ModelChunk.TextDelta;
import com.standardapplied.helios.core.model.ModelChunk.ThinkingDelta;
import com.standardapplied.helios.core.model.ModelChunk.ToolUseDelta;
import com.standardapplied.helios.core.model.ModelChunk.ToolUseStart;
import com.standardapplied.helios.core.model.ModelChunk.ToolUseStop;
import com.standardapplied.helios.core.model.ModelChunk.UsageDelta;
import com.standardapplied.helios.core.model.Response.Usage;
import com.standardapplied.helios.core.model.ToolCall;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

class RestoringStreamTest {

  private static final Map<String, String> VALUES =
      Map.of("[EMAIL_1]", "ann@x.io", "[NAME_2]", "Dr \"X\"");

  private static final Usage USAGE = Usage.of(1, 2);
  private static final MessageStop STOP =
      new MessageStop("STOP", USAGE, Map.of("sig", "[EMAIL_1]"));

  private static final class Scripted implements CloseableIterator<ModelChunk> {
    private final java.util.Iterator<ModelChunk> chunks;
    private final Runnable afterChunks;
    private final boolean failInNext;
    int closes;

    Scripted(List<ModelChunk> chunks, Runnable afterChunks, boolean failInNext) {
      this.chunks = chunks.iterator();
      this.afterChunks = afterChunks;
      this.failInNext = failInNext;
    }

    @Override
    public boolean hasNext() {
      if (chunks.hasNext()) {
        return true;
      }
      if (failInNext) {
        return true;
      }
      afterChunks.run();
      return false;
    }

    @Override
    public ModelChunk next() {
      if (chunks.hasNext()) {
        return chunks.next();
      }
      afterChunks.run();
      throw new NoSuchElementException();
    }

    @Override
    public void close() {
      closes++;
    }
  }

  private static Scripted upstream(ModelChunk... chunks) {
    return new Scripted(Arrays.asList(chunks), () -> {}, false);
  }

  private static Scripted failing(Runnable failure, boolean inNext, ModelChunk... chunks) {
    return new Scripted(Arrays.asList(chunks), failure, inNext);
  }

  private static RestoringStream restoring(Scripted upstream) {
    return new RestoringStream(upstream, VALUES, false);
  }

  private static List<ModelChunk> read(CloseableIterator<ModelChunk> stream) {
    var chunks = new ArrayList<ModelChunk>();
    while (stream.hasNext()) {
      chunks.add(stream.next());
    }
    return chunks;
  }

  private static List<ModelChunk> run(ModelChunk... chunks) {
    return read(restoring(upstream(chunks)));
  }

  private static TextDelta text(String text) {
    return new TextDelta(text);
  }

  private static ThinkingDelta thinking(String text) {
    return new ThinkingDelta(text);
  }

  private static ToolUseDelta delta(String id, String fragment) {
    return new ToolUseDelta(id, fragment);
  }

  private static ToolUseStop stop(String id, Map<String, Object> arguments) {
    return new ToolUseStop(new ToolCall(id, "lookup", arguments));
  }

  @Test
  void placeholderSplitAcrossThreeTextDeltasIsRestored() {
    assertEquals(
        List.of(text("see "), text(""), text("ann@x.io ok"), STOP),
        run(text("see [EM"), text("AIL"), text("_1] ok"), STOP));
  }

  @Test
  void textWithoutPlaceholdersPassesThroughEqual() {
    assertEquals(List.of(text("plain"), STOP), run(text("plain"), STOP));
  }

  @Test
  void textHeldWhenAToolUseStartArrivesIsReleasedBeforeIt() {
    var start = new ToolUseStart("a", "lookup");
    assertEquals(List.of(text("x "), text("[EM"), start, STOP), run(text("x [EM"), start, STOP));
  }

  @Test
  void textHeldAtMessageStopIsReleasedBeforeIt() {
    assertEquals(List.of(text("x "), text("[EM"), STOP), run(text("x [EM"), STOP));
  }

  @Test
  void thinkingHeldAtMessageStopIsReleasedBeforeIt() {
    assertEquals(List.of(thinking("x "), thinking("[EM"), STOP), run(thinking("x [EM"), STOP));
  }

  @Test
  void thinkingIsRestoredWithoutJsonEscapingEvenForJsonText() {
    var stream =
        new RestoringStream(upstream(thinking("[NAME_2]"), text("[NAME_2]"), STOP), VALUES, true);
    assertEquals(List.of(thinking("Dr \"X\""), text("Dr \\\"X\\\""), STOP), read(stream));
  }

  @Test
  void textIsNotJsonEscapedWhenTheTurnIsNotJson() {
    assertEquals(List.of(text("Dr \"X\""), STOP), run(text("[NAME_2]"), STOP));
  }

  @Test
  void textHeldIsReleasedBeforeAThinkingDeltaAndThinkingBeforeATextDelta() {
    assertEquals(
        List.of(text("a "), text("[EM"), thinking("b "), thinking("[NA"), text("c"), STOP),
        run(text("a [EM"), thinking("b [NA"), text("c"), STOP));
  }

  @Test
  void keepAliveAndUsageInTheMiddleOfASplitPlaceholderDoNotFlushIt() {
    var keepAlive = new KeepAlive();
    var usage = new UsageDelta(USAGE);
    var chunks = run(text("[EM"), keepAlive, usage, text("AIL_1]"), STOP);
    assertEquals(List.of(text(""), keepAlive, usage, text("ann@x.io"), STOP), chunks);
    assertSame(keepAlive, chunks.get(1));
    assertSame(usage, chunks.get(2));
  }

  @Test
  void toolArgumentFragmentsOfTwoInterleavedCallsAreRestoredEachOnItsOwn() {
    var chunks =
        run(
            new ToolUseStart("a", "lookup"),
            new ToolUseStart("b", "lookup"),
            delta("a", "{\"q\":\"[EM"),
            delta("b", "{\"q\":\"[NA"),
            delta("a", "AIL_1]\"}"),
            delta("b", "ME_2]\"}"),
            stop("a", Map.of("q", "[EMAIL_1]")),
            stop("b", Map.of("q", "[NAME_2]")),
            STOP);
    assertEquals(
        List.of(
            new ToolUseStart("a", "lookup"),
            new ToolUseStart("b", "lookup"),
            delta("a", "{\"q\":\""),
            delta("b", "{\"q\":\""),
            delta("a", "ann@x.io\"}"),
            delta("b", "Dr \\\"X\\\"\"}"),
            stop("a", Map.of("q", "ann@x.io")),
            stop("b", Map.of("q", "Dr \"X\"")),
            STOP),
        chunks);
  }

  @Test
  void toolFragmentHeldAtToolUseStopIsReleasedBeforeTheStop() {
    var call = new ToolCall("a", "lookup", Map.of("q", "x"));
    var original = new ToolUseStop(call);
    var chunks = run(delta("a", "{\"q\":\"[EM"), original, STOP);
    assertEquals(List.of(delta("a", "{\"q\":\""), delta("a", "[EM"), original, STOP), chunks);
    assertSame(original, chunks.get(2));
  }

  @Test
  void toolUseStopWithoutAnyDeltaEmitsOnlyTheStop() {
    var original = stop("a", Map.of());
    var chunks = run(original, STOP);
    assertEquals(2, chunks.size());
    assertSame(original, chunks.get(0));
  }

  @Test
  void textHeldIsReleasedBeforeAToolUseDeltaAndBeforeAToolUseStop() {
    var original = stop("a", Map.of());
    assertEquals(
        List.of(
            text("x "),
            text("[EM"),
            delta("a", "{"),
            thinking("y "),
            thinking("[NA"),
            original,
            STOP),
        run(text("x [EM"), delta("a", "{"), thinking("y [NA"), original, STOP));
  }

  @Test
  void nestedToolArgumentsAreRestoredInEveryStringValueButNotInKeysOrOtherTypes() {
    var arguments = new LinkedHashMap<String, Object>();
    arguments.put("[EMAIL_1]", "kept key");
    arguments.put(
        "list",
        Arrays.asList(
            "[EMAIL_1]", Map.of("k", "hi [NAME_2]", "n", List.of("[EMAIL_1]")), 3, true, null));
    arguments.put("nothing", null);
    arguments.put("count", 7L);
    arguments.put("[unknown]", "[PHONE_9] [EM");
    var expected = new LinkedHashMap<String, Object>();
    expected.put("[EMAIL_1]", "kept key");
    expected.put(
        "list",
        Arrays.asList(
            "ann@x.io", Map.of("k", "hi Dr \"X\"", "n", List.of("ann@x.io")), 3, true, null));
    expected.put("nothing", null);
    expected.put("count", 7L);
    expected.put("[unknown]", "[PHONE_9] [EM");
    var chunks = run(stop("a", arguments), STOP);
    assertEquals(List.of(stop("a", expected), STOP), chunks);
    var restored = ((ToolUseStop) chunks.get(0)).toolCall();
    assertEquals("a", restored.id());
    assertEquals("lookup", restored.name());
  }

  @Test
  void toolCallWithNothingToRestoreIsTheSameInstance() {
    var original = stop("a", Map.of("q", "plain", "n", List.of(1, "x")));
    assertSame(original, run(original, STOP).get(0));
  }

  @Test
  void toolUseStartUsageAndMessageStopPassThroughAsTheSameInstances() {
    var start = new ToolUseStart("a", "lookup");
    var usage = new UsageDelta(USAGE);
    var stopWithCitations =
        new MessageStop(
            "STOP",
            USAGE,
            Map.of("anthropic.thinkingBlocks", "[EMAIL_1]"),
            List.of(Citation.of("[EMAIL_1]", "[NAME_2]")));
    var chunks = run(start, usage, stopWithCitations);
    assertSame(start, chunks.get(0));
    assertSame(usage, chunks.get(1));
    assertSame(stopWithCitations, chunks.get(2));
  }

  @Test
  void failureFromHasNextDeliversHeldTextThenRethrowsTheSameExceptionRepeatedly() {
    var boom = new IllegalStateException("boom");
    var stream =
        restoring(
            failing(
                () -> {
                  throw boom;
                },
                false,
                text("a [EM")));
    assertEquals(text("a "), stream.next());
    assertEquals(text("[EM"), stream.next());
    assertSame(boom, assertThrows(IllegalStateException.class, stream::hasNext));
    assertSame(boom, assertThrows(IllegalStateException.class, stream::hasNext));
    assertSame(boom, assertThrows(IllegalStateException.class, stream::next));
  }

  @Test
  void failureFromNextDeliversHeldThinkingThenRethrowsTheSameError() {
    var boom = new StackOverflowError("boom");
    var stream =
        restoring(
            failing(
                () -> {
                  throw boom;
                },
                true,
                thinking("a [EM")));
    assertEquals(thinking("a "), stream.next());
    assertEquals(thinking("[EM"), stream.next());
    assertSame(boom, assertThrows(StackOverflowError.class, stream::hasNext));
    assertSame(boom, assertThrows(StackOverflowError.class, stream::hasNext));
  }

  @Test
  void failureBeforeAnyChunkIsRethrownAtOnce() {
    var boom = new IllegalStateException("boom");
    var stream =
        restoring(
            failing(
                () -> {
                  throw boom;
                },
                false));
    assertSame(boom, assertThrows(IllegalStateException.class, stream::hasNext));
  }

  @Test
  void streamEndingWithoutMessageStopDeliversHeldTextThenEnds() {
    var stream = restoring(upstream(text("a [EM")));
    assertEquals(text("a "), stream.next());
    assertEquals(text("[EM"), stream.next());
    assertFalse(stream.hasNext());
    assertFalse(stream.hasNext());
  }

  @Test
  void nextWithoutARemainingElementThrowsNoSuchElement() {
    var stream = restoring(upstream(STOP));
    assertSame(STOP, stream.next());
    assertThrows(NoSuchElementException.class, stream::next);
  }

  @Test
  void hasNextIsIdempotent() {
    var stream = restoring(upstream(text("a"), STOP));
    assertTrue(stream.hasNext());
    assertTrue(stream.hasNext());
    assertEquals(text("a"), stream.next());
    assertSame(STOP, stream.next());
    assertFalse(stream.hasNext());
    assertFalse(stream.hasNext());
  }

  @Test
  void closeReachesUpstreamOncePerCallAndReadsNothing() {
    var upstream = upstream(text("a"));
    var stream = restoring(upstream);
    stream.close();
    assertEquals(1, upstream.closes);
    stream.close();
    assertEquals(2, upstream.closes);
  }

  @Test
  void emptyMapPassesEverythingThroughWithEqualContent() {
    var chunks =
        List.of(text("[EMAIL_1]"), thinking("[EM"), stop("a", Map.of("q", "[EMAIL_1]")), STOP);
    var stream = new RestoringStream(upstream(chunks.toArray(ModelChunk[]::new)), Map.of(), false);
    assertEquals(
        List.of(text("[EMAIL_1]"), thinking(""), thinking("[EM"), chunks.get(2), STOP),
        read(stream));
  }

  @Test
  void constructorRejectsNulls() {
    assertThrows(NullPointerException.class, () -> new RestoringStream(null, Map.of(), false));
    assertThrows(NullPointerException.class, () -> new RestoringStream(upstream(), null, false));
  }

  @Test
  void constructorCopiesTheMap() {
    var values = new HashMap<>(VALUES);
    var stream = new RestoringStream(upstream(text("[EMAIL_1] [PHONE_3]"), STOP), values, false);
    values.put("[PHONE_3]", "555");
    assertEquals(List.of(text("ann@x.io [PHONE_3]"), STOP), read(stream));
  }

  @Test
  void drainOverARestoringStreamGivesTheRestoredResponse() {
    var stream =
        restoring(
            upstream(
                thinking("think [EM"),
                thinking("AIL_1]"),
                text("hi [NA"),
                text("ME_2]"),
                new ToolUseStart("a", "lookup"),
                delta("a", "{\"q\":\"[EMAIL_1]\"}"),
                stop("a", Map.of("q", "[EMAIL_1]")),
                STOP));
    var response = ChunkDrain.drain(stream);
    assertEquals("hi Dr \"X\"", response.content());
    assertEquals("think ann@x.io", response.thinking());
    assertEquals(
        List.of(new ToolCall("a", "lookup", Map.of("q", "ann@x.io"))), response.toolCalls());
    assertEquals(Map.of("sig", "[EMAIL_1]"), response.metadata());
  }

  @Test
  void aFinishedCallsArgumentsAreParsedValuesNeverJsonEscapedEvenInAJsonTurn() {
    var call = new ToolCall("c1", "lookup", Map.of("who", "[NAME_2]"));
    var stream = new RestoringStream(upstream(new ToolUseStop(call), STOP), VALUES, true);

    assertEquals(
        List.of(new ToolUseStop(new ToolCall("c1", "lookup", Map.of("who", "Dr \"X\""))), STOP),
        read(stream));
  }
}
