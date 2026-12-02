/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import com.standardapplied.helios.core.common.JsonSnapshot;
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
import com.standardapplied.helios.core.model.ToolCall;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Queue;
import java.util.function.UnaryOperator;

/**
 * A model's chunk stream with every placeholder the request issued turned back into its value: in
 * text, in thinking, in the argument fragments of each tool call and in the arguments of the
 * finished call. Text held back for a split placeholder is released in order, before the next chunk
 * of another kind, and before a failure or the end of the stream is reported. Read by one thread;
 * only {@link #close()} may be called from another.
 */
final class RestoringStream implements CloseableIterator<ModelChunk> {

  private final CloseableIterator<ModelChunk> upstream;
  private final Map<String, String> valuesByPlaceholder;
  private final PlaceholderRestorer text;
  private final PlaceholderRestorer thinking;
  private final Map<String, PlaceholderRestorer> toolArguments = new HashMap<>();
  private final Queue<ModelChunk> ready = new ArrayDeque<>();
  private boolean finished;
  private Runnable failure;

  /**
   * Wraps {@code upstream}.
   *
   * @param upstream the model's chunk stream
   * @param valuesByPlaceholder the value each issued placeholder stands for; copied
   * @param jsonText true when the turn's text is JSON, so restored values are JSON-escaped there
   */
  RestoringStream(
      CloseableIterator<ModelChunk> upstream,
      Map<String, String> valuesByPlaceholder,
      boolean jsonText) {
    this.upstream = Objects.requireNonNull(upstream, "upstream must not be null");
    this.valuesByPlaceholder =
        Map.copyOf(Objects.requireNonNull(valuesByPlaceholder, "values must not be null"));
    this.text = restorer(jsonText ? JsonSnapshot::escape : UnaryOperator.identity());
    this.thinking = restorer(UnaryOperator.identity());
  }

  @Override
  public boolean hasNext() {
    while (ready.isEmpty()) {
      if (finished) {
        failure.run();
        return false;
      }
      advance();
    }
    return true;
  }

  @Override
  public ModelChunk next() {
    if (!hasNext()) {
      throw new NoSuchElementException("the stream has no more chunks");
    }
    return ready.remove();
  }

  @Override
  public void close() {
    upstream.close();
  }

  private PlaceholderRestorer restorer(UnaryOperator<String> encode) {
    return new PlaceholderRestorer(valuesByPlaceholder, encode);
  }

  private void advance() {
    ModelChunk chunk;
    try {
      chunk = upstream.hasNext() ? upstream.next() : null;
    } catch (RuntimeException e) {
      end(
          () -> {
            throw e;
          });
      return;
    } catch (Error e) {
      end(
          () -> {
            throw e;
          });
      return;
    }
    if (chunk == null) {
      end(() -> {});
    } else {
      translate(chunk);
    }
  }

  private void end(Runnable report) {
    flushText();
    flushThinking();
    failure = report;
    finished = true;
  }

  private void translate(ModelChunk chunk) {
    switch (chunk) {
      case TextDelta(var fragment) -> {
        flushThinking();
        ready.add(new TextDelta(text.accept(fragment)));
      }
      case ThinkingDelta(var fragment) -> {
        flushText();
        ready.add(new ThinkingDelta(thinking.accept(fragment)));
      }
      case ToolUseDelta(var callId, var fragment) -> {
        flushText();
        flushThinking();
        ready.add(new ToolUseDelta(callId, argumentsOf(callId).accept(fragment)));
      }
      case ToolUseStop(var call) -> {
        flushText();
        flushThinking();
        flushArguments(call.id());
        ready.add(restored(chunk, call));
      }
      case ToolUseStart start -> passThroughAfterFlush(start);
      case MessageStop stop -> passThroughAfterFlush(stop);
      case UsageDelta usage -> ready.add(usage);
      case KeepAlive keepAlive -> ready.add(keepAlive);
    }
  }

  private void passThroughAfterFlush(ModelChunk chunk) {
    flushText();
    flushThinking();
    ready.add(chunk);
  }

  private void flushText() {
    var held = text.flush();
    if (!held.isEmpty()) {
      ready.add(new TextDelta(held));
    }
  }

  private void flushThinking() {
    var held = thinking.flush();
    if (!held.isEmpty()) {
      ready.add(new ThinkingDelta(held));
    }
  }

  private PlaceholderRestorer argumentsOf(String callId) {
    return toolArguments.computeIfAbsent(callId, id -> restorer(JsonSnapshot::escape));
  }

  private void flushArguments(String callId) {
    var arguments = toolArguments.remove(callId);
    var held = arguments == null ? "" : arguments.flush();
    if (!held.isEmpty()) {
      ready.add(new ToolUseDelta(callId, held));
    }
  }

  private ModelChunk restored(ModelChunk stop, ToolCall call) {
    var arguments = restoreMap(call.arguments());
    if (arguments.equals(call.arguments())) {
      return stop;
    }
    return new ToolUseStop(new ToolCall(call.id(), call.name(), arguments));
  }

  private Object restoreValue(Object value) {
    return switch (value) {
      case String string -> text.restore(string);
      case Map<?, ?> map -> restoreMap(map);
      case List<?> list -> list.stream().map(this::restoreValue).toList();
      case null, default -> value;
    };
  }

  private Map<String, Object> restoreMap(Map<?, ?> map) {
    var copy = new LinkedHashMap<String, Object>();
    map.forEach((key, value) -> copy.put((String) key, restoreValue(value)));
    return copy;
  }
}
