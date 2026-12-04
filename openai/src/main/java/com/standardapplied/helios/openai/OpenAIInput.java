/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.openai;

import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.MessageEncodings;
import com.standardapplied.helios.core.model.Role;
import com.standardapplied.helios.openai.api.ContentPart;
import com.standardapplied.helios.openai.api.InputItem;
import com.standardapplied.helios.openai.api.OpenAIJson;
import com.standardapplied.helios.openai.api.ResponsesRequest.EncodedItems;
import com.standardapplied.helios.openai.api.ResponsesRequest.Input;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * A conversation in the Responses API's shape: system messages joined into the instructions, and
 * every other message one or more input items. With a conversation's {@link MessageEncodings}, the
 * items of a message encoded before are taken from it.
 */
final class OpenAIInput {

  private static final Form ITEMS = new Form();

  private OpenAIInput() {}

  /** The conversation's system messages joined, or {@code null} when it has none. */
  static String instructions(List<Message> messages) {
    String instructions = null;
    for (var message : messages) {
      if (message.role() == Role.SYSTEM) {
        instructions = appendSystemText(instructions, message.content());
      }
    }
    return instructions;
  }

  /** The input items of every message of {@code messages} but its system messages, in order. */
  static List<InputItem> items(List<Message> messages) {
    var items = new ArrayList<InputItem>();
    messages.forEach(message -> items.addAll(items(message)));
    return items;
  }

  /**
   * The input {@link #items(List)} builds, each message's items taken from {@code encodings} when
   * they were encoded from an equal message before; {@code encodings} keeps nothing past them.
   */
  static List<Input> items(List<Message> messages, MessageEncodings encodings) {
    var input = new ArrayList<Input>();
    for (var message : messages) {
      if (message.role() != Role.SYSTEM) {
        input.add(
            new EncodedItems(
                encodings.encoded(input.size(), List.of(message), ITEMS, () -> json(message))));
      }
    }
    encodings.retainFirst(input.size());
    return input;
  }

  private static List<InputItem> items(Message message) {
    return switch (message.role()) {
      case SYSTEM -> List.of();
      case USER -> List.of(user(message));
      case ASSISTANT -> assistant(message);
      case TOOL -> List.of(InputItem.functionCallOutput(message.toolCallId(), message.content()));
    };
  }

  /** The items of {@code message} as they appear in a request's input, separated by commas. */
  private static byte[] json(Message message) {
    return RequestJson.joined(items(message));
  }

  static InputItem user(Message message) {
    if (message.hasFileReferences()) {
      throw new IllegalArgumentException(
          "OpenAI does not support URI file references through this message API");
    }
    var text = message.content() != null ? message.content() : "";
    if (!message.hasInlineFiles()) {
      return InputItem.userMessage(text);
    }
    var parts = new ArrayList<ContentPart>(message.inlineFiles().size() + 1);
    for (var file : message.inlineFiles()) {
      var data = Base64.getEncoder().encodeToString(file.data());
      var media = file.mimeType();
      parts.add(
          media.startsWith("image/")
              ? ContentPart.inputImage(media, data)
              : ContentPart.inputFile(media, data, null));
    }
    if (!text.isEmpty()) {
      parts.add(ContentPart.inputText(text));
    }
    return InputItem.userMessage(parts);
  }

  /** An assistant turn: its text, then one function call per tool call, never no item at all. */
  static List<InputItem> assistant(Message message) {
    var items = new ArrayList<InputItem>();
    if (message.content() != null && !message.content().isEmpty()) {
      items.add(InputItem.assistantMessage(message.content()));
    }
    if (message.hasToolCalls()) {
      for (var call : message.toolCalls()) {
        items.add(
            InputItem.functionCall(
                call.id(), call.name(), OpenAIJson.LENIENT.writeValueAsString(call.arguments())));
      }
    }
    if (items.isEmpty()) {
      items.add(InputItem.assistantMessage(""));
    }
    return items;
  }

  private static String appendSystemText(String existing, String additional) {
    return existing == null ? additional : existing + "\n\n" + additional;
  }

  /**
   * What an encoding of this provider depends on besides its message: nothing. A type of this
   * provider's own, so no other provider's encoding is ever taken for one of these.
   */
  private record Form() {}
}
