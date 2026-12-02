/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.ToolCall;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Turns the messages of one request into their cloaked form. It keeps no state between requests:
 * placeholders are numbered from the request alone, in order of first appearance, so an append-only
 * history always cloaks to the same bytes.
 */
final class RequestCloak {

  private final List<Detector> detectors;
  private final AttachmentPolicy attachments;

  RequestCloak(List<Detector> detectors, AttachmentPolicy attachments) {
    Objects.requireNonNull(detectors, "detectors must not be null");
    this.attachments = Objects.requireNonNull(attachments, "attachments must not be null");
    this.detectors = List.copyOf(detectors);
    if (this.detectors.isEmpty()) {
      throw new IllegalArgumentException("a cloak needs at least one detector");
    }
  }

  CloakedRequest cloak(List<Message> messages) {
    var request = List.copyOf(messages);
    checkAttachments(request);
    var vault = new Vault();
    var cloaked = new ArrayList<Message>(request.size());
    for (var index = 0; index < request.size(); index++) {
      cloaked.add(cloak(request.get(index), new TextCloak(detectors, vault, index)));
    }
    return new CloakedRequest(
        Collections.unmodifiableList(cloaked), vault.valuesByPlaceholder(), vault.countsByLabel());
  }

  private void checkAttachments(List<Message> request) {
    if (attachments != AttachmentPolicy.REFUSE) {
      return;
    }
    for (var index = 0; index < request.size(); index++) {
      var message = request.get(index);
      if (message.hasInlineFiles() || message.hasFileReferences()) {
        throw new CloakException(
            "message %d (role %s) carries an attachment a cloak cannot scan; the request was not sent"
                .formatted(index, message.role()));
      }
    }
  }

  private static Message cloak(Message message, UnaryOperator<String> text) {
    var content = message.content() == null ? null : text.apply(message.content());
    var toolCalls = cloakToolCalls(message.toolCalls(), text);
    if (content == message.content() && toolCalls == message.toolCalls()) {
      return message;
    }
    return Message.newBuilder(message).withContent(content).withToolCalls(toolCalls).build();
  }

  private static List<ToolCall> cloakToolCalls(
      List<ToolCall> toolCalls, UnaryOperator<String> text) {
    if (toolCalls == null) {
      return null;
    }
    var cloaked = new ArrayList<ToolCall>(toolCalls.size());
    var changed = false;
    for (var call : toolCalls) {
      var replaced = cloak(call, text);
      changed |= replaced != call;
      cloaked.add(replaced);
    }
    return changed ? cloaked : toolCalls;
  }

  private static ToolCall cloak(ToolCall call, UnaryOperator<String> text) {
    var arguments = cloakMap(call.arguments(), text);
    if (arguments == call.arguments()) {
      return call;
    }
    return ToolCall.newBuilder()
        .withId(call.id())
        .withName(call.name())
        .withArguments(arguments)
        .build();
  }

  private static Map<String, Object> cloakMap(Map<String, Object> map, UnaryOperator<String> text) {
    var cloaked = new LinkedHashMap<String, Object>();
    var changed = false;
    for (var entry : map.entrySet()) {
      var replaced = cloakValue(entry.getValue(), text);
      changed |= replaced != entry.getValue();
      cloaked.put(entry.getKey(), replaced);
    }
    return changed ? cloaked : map;
  }

  private static List<Object> cloakList(List<Object> list, UnaryOperator<String> text) {
    var cloaked = new ArrayList<Object>(list.size());
    var changed = false;
    for (var element : list) {
      var replaced = cloakValue(element, text);
      changed |= replaced != element;
      cloaked.add(replaced);
    }
    return changed ? cloaked : list;
  }

  @SuppressWarnings("unchecked")
  private static Object cloakValue(Object value, UnaryOperator<String> text) {
    return switch (value) {
      case String string -> text.apply(string);
      case Map<?, ?> map -> cloakMap((Map<String, Object>) map, text);
      case List<?> list -> cloakList((List<Object>) list, text);
      case null, default -> value;
    };
  }
}
