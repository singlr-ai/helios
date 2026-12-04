/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.anthropic;

import com.standardapplied.helios.anthropic.api.ContentBlock;
import com.standardapplied.helios.anthropic.api.MessagesRequest.EncodedEntry;
import com.standardapplied.helios.anthropic.api.MessagesRequest.Entry;
import com.standardapplied.helios.anthropic.api.MessagesRequest.MessageEntry;
import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.MessageEncodings;
import com.standardapplied.helios.core.model.Role;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * A conversation as the Messages API's list of messages: each user and assistant turn one entry,
 * each run of tool results one user entry, system messages left out (they are the system prompt).
 * {@link AnthropicMessages} builds each entry; with a conversation's {@link MessageEncodings}, the
 * entries before the last {@link PromptCache#MARKED_MESSAGES} are taken from it when encoded
 * before.
 */
final class WireMessages {

  private static final Form NO_REPLAY = new Form(false);

  private WireMessages() {}

  /**
   * The wire messages of {@code messages}, their system messages left out; an assistant turn
   * replays its reasoning only from index {@code reasoningFrom} on.
   */
  static List<MessageEntry> entries(List<Message> messages, int reasoningFrom) {
    return sources(messages, reasoningFrom).stream().map(source -> source.entry().get()).toList();
  }

  /**
   * The wire messages {@link #entries(List, int)} builds, all but the last {@link
   * PromptCache#MARKED_MESSAGES} taken from {@code encodings}, which keeps nothing past them: the
   * last ones are built each time, since a cache breakpoint may be put on them.
   */
  static List<Entry> entries(
      List<Message> messages, int reasoningFrom, MessageEncodings encodings) {
    var sources = sources(messages, reasoningFrom);
    var reused = Math.max(0, sources.size() - PromptCache.MARKED_MESSAGES);
    var entries = new ArrayList<Entry>(sources.size());
    for (var i = 0; i < sources.size(); i++) {
      var source = sources.get(i);
      entries.add(
          i < reused
              ? new EncodedEntry(
                  encodings.encoded(
                      i,
                      source.messages(),
                      source.form(),
                      () -> RequestJson.of(source.entry().get())))
              : source.entry().get());
    }
    encodings.retainFirst(reused);
    return List.copyOf(entries);
  }

  /**
   * The messages each wire message is built from, in order: a user or assistant turn alone, a run
   * of tool results together.
   */
  private static List<Source> sources(List<Message> messages, int reasoningFrom) {
    var sources = new ArrayList<Source>();
    for (var i = 0; i < messages.size(); i++) {
      var message = messages.get(i);
      var alone = messages.subList(i, i + 1);
      switch (message.role()) {
        case SYSTEM -> {}
        case USER ->
            sources.add(new Source(alone, NO_REPLAY, () -> AnthropicMessages.user(message)));
        case ASSISTANT -> {
          var withReasoning = i >= reasoningFrom;
          sources.add(
              new Source(
                  alone,
                  new Form(withReasoning),
                  () -> AnthropicMessages.assistant(message, withReasoning)));
        }
        case TOOL -> {
          var run = messages.subList(i, toolRunEnd(messages, i));
          sources.add(new Source(run, NO_REPLAY, () -> MessageEntry.user(toolResults(run))));
          i += run.size() - 1;
        }
      }
    }
    return sources;
  }

  private static int toolRunEnd(List<Message> messages, int first) {
    var end = first;
    while (end < messages.size() && messages.get(end).role() == Role.TOOL) {
      end++;
    }
    return end;
  }

  private static List<ContentBlock> toolResults(List<Message> run) {
    return run.stream()
        .map(result -> ContentBlock.toolResult(result.toolCallId(), result.content()))
        .toList();
  }

  /**
   * What a wire message's encoding depends on besides its messages: whether an assistant turn
   * replays its reasoning. A type of this provider's own, so no other provider's encoding is ever
   * taken for one of these.
   */
  private record Form(boolean withReasoning) {}

  /** The messages one wire message is built from, its {@link Form}, and how it is built. */
  private record Source(List<Message> messages, Form form, Supplier<MessageEntry> entry) {}
}
