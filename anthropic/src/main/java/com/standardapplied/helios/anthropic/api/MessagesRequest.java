/*
 * Copyright (c) 2026 Standard Applied Intelligence Labs
 * SPDX-License-Identifier: MIT
 */

package com.standardapplied.helios.anthropic.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.JacksonSerializable;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.jsontype.TypeSerializer;

/**
 * Request body for the Claude Messages API.
 *
 * <p>The {@code system} field accepts either a plain {@link String} (legacy shape, no prompt
 * caching) or a {@code List<SystemContent>} (cache-aware shape — required by the API when any
 * {@code SystemContent} block carries a {@code cache_control} annotation). The request builder
 * selects the shape based on whether prompt caching is enabled for the model; serialization is
 * uniform because Jackson emits whichever runtime type the field holds.
 *
 * @param model the model identifier
 * @param maxTokens maximum tokens to generate (required by Claude)
 * @param messages conversation messages, each built or already encoded
 * @param system system prompt — {@link String} or {@code List<SystemContent>}, may be null
 * @param stream whether to stream the response
 * @param tools available tools for function calling
 * @param toolChoice controls how the model uses tools
 * @param temperature controls randomness
 * @param topP nucleus sampling threshold
 * @param stopSequences sequences that stop generation
 * @param thinking extended thinking configuration
 * @param outputConfig output-side controls (effort) — paired with {@code thinking.type=adaptive}
 * @param container the id of the code execution container to run code in; null starts a new one
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MessagesRequest(
    String model,
    @JsonProperty("max_tokens") Integer maxTokens,
    List<Entry> messages,
    Object system,
    Boolean stream,
    List<ToolDefinition> tools,
    @JsonProperty("tool_choice") ToolChoiceConfig toolChoice,
    Double temperature,
    @JsonProperty("top_p") Double topP,
    @JsonProperty("stop_sequences") List<String> stopSequences,
    ThinkingConfig thinking,
    @JsonProperty("output_config") OutputConfig outputConfig,
    String container) {

  public static Builder newBuilder() {
    return new Builder();
  }

  /**
   * The pause_turn continuation shape: this request with the paused assistant content appended to
   * the conversation and {@code tool_choice} cleared — the API rejects a forced tool choice when
   * the final message is an assistant message, and any forced choice was already honoured by the
   * paused segment. It runs code in {@code container} when that is not null.
   *
   * @param messages the conversation including the trailing paused assistant entry; non-null
   * @param container the id of the container the paused segment ran code in; null keeps this
   *     request's
   * @return a copy sharing every other field, with {@code tool_choice} null
   */
  public MessagesRequest continuationWith(List<? extends Entry> messages, String container) {
    return new MessagesRequest(
        model,
        maxTokens,
        List.<Entry>copyOf(messages),
        system,
        stream,
        tools,
        null,
        temperature,
        topP,
        stopSequences,
        thinking,
        outputConfig,
        container != null ? container : this.container);
  }

  /**
   * This request without its messages, every other field shared.
   *
   * @return a copy with {@code messages} null
   */
  public MessagesRequest withoutMessages() {
    return new MessagesRequest(
        model,
        maxTokens,
        null,
        system,
        stream,
        tools,
        toolChoice,
        temperature,
        topP,
        stopSequences,
        thinking,
        outputConfig,
        container);
  }

  /** A message of the request: one built here, or one encoded already. */
  public sealed interface Entry permits MessageEntry, EncodedEntry {}

  /**
   * A message entry already encoded as its JSON, which is sent as it is.
   *
   * @param json the entry's JSON in UTF-8; shared, never changed
   */
  public record EncodedEntry(byte[] json) implements Entry, JacksonSerializable {

    @Override
    public void serialize(JsonGenerator generator, SerializationContext context) {
      generator.writeRawValue(new String(json, StandardCharsets.UTF_8));
    }

    @Override
    public void serializeWithType(
        JsonGenerator generator, SerializationContext context, TypeSerializer typeSerializer) {
      serialize(generator, context);
    }
  }

  /**
   * A message entry in the conversation.
   *
   * @param role "user" or "assistant"
   * @param content text string or list of content blocks
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record MessageEntry(String role, Object content) implements Entry {

    public static MessageEntry user(String text) {
      return new MessageEntry("user", text);
    }

    public static MessageEntry user(List<ContentBlock> blocks) {
      return new MessageEntry("user", blocks);
    }

    public static MessageEntry assistant(String text) {
      return new MessageEntry("assistant", text);
    }

    public static MessageEntry assistant(List<ContentBlock> blocks) {
      return new MessageEntry("assistant", blocks);
    }
  }

  public static class Builder {
    private String model;
    private Integer maxTokens;
    private List<Entry> messages;
    private Object system;
    private Boolean stream;
    private List<ToolDefinition> tools;
    private ToolChoiceConfig toolChoice;
    private Double temperature;
    private Double topP;
    private List<String> stopSequences;
    private ThinkingConfig thinking;
    private OutputConfig outputConfig;
    private String container;

    private Builder() {}

    public Builder withModel(String model) {
      this.model = model;
      return this;
    }

    public Builder withMaxTokens(Integer maxTokens) {
      this.maxTokens = maxTokens;
      return this;
    }

    public Builder withMessages(List<? extends Entry> messages) {
      this.messages = messages == null ? null : Collections.unmodifiableList(messages);
      return this;
    }

    public Builder withSystem(String system) {
      this.system = system;
      return this;
    }

    /**
     * Cache-aware system prompt: list of {@link SystemContent} blocks. The Anthropic API requires
     * this shape (not a plain string) whenever any block carries a {@code cache_control}
     * annotation. Pass {@code null} to clear.
     *
     * @param system the system content blocks; may be null
     * @return this builder
     */
    public Builder withSystem(List<SystemContent> system) {
      this.system = system;
      return this;
    }

    public Builder withStream(Boolean stream) {
      this.stream = stream;
      return this;
    }

    public Builder withTools(List<ToolDefinition> tools) {
      this.tools = tools;
      return this;
    }

    public Builder withToolChoice(ToolChoiceConfig toolChoice) {
      this.toolChoice = toolChoice;
      return this;
    }

    public Builder withTemperature(Double temperature) {
      this.temperature = temperature;
      return this;
    }

    public Builder withTopP(Double topP) {
      this.topP = topP;
      return this;
    }

    public Builder withStopSequences(List<String> stopSequences) {
      this.stopSequences = stopSequences;
      return this;
    }

    public Builder withThinking(ThinkingConfig thinking) {
      this.thinking = thinking;
      return this;
    }

    public Builder withOutputConfig(OutputConfig outputConfig) {
      this.outputConfig = outputConfig;
      return this;
    }

    public Builder withContainer(String container) {
      this.container = container;
      return this;
    }

    public MessagesRequest build() {
      return new MessagesRequest(
          model,
          maxTokens,
          messages,
          system,
          stream,
          tools,
          toolChoice,
          temperature,
          topP,
          stopSequences,
          thinking,
          outputConfig,
          container);
    }
  }
}
