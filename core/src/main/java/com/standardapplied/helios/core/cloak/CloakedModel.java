/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import com.standardapplied.helios.core.model.ChunkDrain;
import com.standardapplied.helios.core.model.CloseableIterator;
import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.MessageEncodings;
import com.standardapplied.helios.core.model.Model;
import com.standardapplied.helios.core.model.ModelChunk;
import com.standardapplied.helios.core.model.Response;
import com.standardapplied.helios.core.schema.OutputSchema;
import com.standardapplied.helios.core.schema.RawOutputCapturePolicy;
import com.standardapplied.helios.core.tool.Tool;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A model that is sent each request cloaked and whose answer is restored as it streams. It keeps
 * nothing between calls, so one instance serves any number of sessions, and it is closed with the
 * model it wraps.
 */
final class CloakedModel implements Model {

  private final Model model;
  private final RequestCloak requests;
  private final Consumer<Map<String, Integer>> observer;

  CloakedModel(Model model, RequestCloak requests, Consumer<Map<String, Integer>> observer) {
    this.model = model;
    this.requests = requests;
    this.observer = observer;
  }

  @Override
  public CloseableIterator<ModelChunk> chatStream(List<Message> messages, List<Tool> tools) {
    return restored(messages, false, cloaked -> model.chatStream(cloaked, tools));
  }

  @Override
  public CloseableIterator<ModelChunk> chatStream(
      List<Message> messages, List<Tool> tools, MessageEncodings encodings) {
    Objects.requireNonNull(encodings, "encodings must not be null");
    return restored(messages, false, cloaked -> model.chatStream(cloaked, tools, encodings));
  }

  @Override
  public CloseableIterator<ModelChunk> chatStream(
      List<Message> messages, List<Tool> tools, OutputSchema<?> outputSchema) {
    return restored(messages, true, cloaked -> model.chatStream(cloaked, tools, outputSchema));
  }

  @Override
  public CloseableIterator<ModelChunk> chatStream(
      List<Message> messages,
      List<Tool> tools,
      OutputSchema<?> outputSchema,
      MessageEncodings encodings) {
    Objects.requireNonNull(encodings, "encodings must not be null");
    return restored(
        messages, true, cloaked -> model.chatStream(cloaked, tools, outputSchema, encodings));
  }

  @Override
  public <T> Response<T> chat(
      List<Message> messages, List<Tool> tools, OutputSchema<T> outputSchema) {
    try (var stream = chatStream(messages, tools, outputSchema)) {
      return structured(ChunkDrain.drain(stream), outputSchema);
    }
  }

  @Override
  public <T> Response<T> structured(Response<Void> response, OutputSchema<T> outputSchema) {
    return model.structured(response, outputSchema);
  }

  @Override
  public String id() {
    return model.id();
  }

  @Override
  public String provider() {
    return model.provider();
  }

  @Override
  public int contextWindow() {
    return model.contextWindow();
  }

  @Override
  public int maxOutputTokens() {
    return model.maxOutputTokens();
  }

  @Override
  public RawOutputCapturePolicy rawOutputCapturePolicy() {
    return model.rawOutputCapturePolicy();
  }

  @Override
  public void close() {
    model.close();
  }

  /** The stream {@code send} opens for the cloaked {@code messages}, its answer restored. */
  private RestoringStream restored(
      List<Message> messages,
      boolean structured,
      Function<List<Message>, CloseableIterator<ModelChunk>> send) {
    var request = cloaked(messages);
    return new RestoringStream(
        send.apply(request.messages()), request.valuesByPlaceholder(), structured);
  }

  private CloakedRequest cloaked(List<Message> messages) {
    var request = requests.cloak(messages);
    observer.accept(request.countsByLabel());
    return request;
  }
}
