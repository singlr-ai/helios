/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import com.standardapplied.helios.core.model.ToolCall;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Changes the texts in a tool call's arguments: every string value, at any depth of nested maps and
 * lists, in iteration order. Keys, numbers, booleans and nulls are kept, and a call none of whose
 * texts changed is returned as the same instance.
 */
final class ArgumentTexts {

  private ArgumentTexts() {}

  static ToolCall map(ToolCall call, UnaryOperator<String> text) {
    var arguments = map(call.arguments(), text);
    if (arguments == call.arguments()) {
      return call;
    }
    return ToolCall.newBuilder()
        .withId(call.id())
        .withName(call.name())
        .withArguments(arguments)
        .build();
  }

  private static Map<String, Object> map(Map<String, Object> map, UnaryOperator<String> text) {
    var mapped = new LinkedHashMap<String, Object>();
    var changed = false;
    for (var entry : map.entrySet()) {
      var value = value(entry.getValue(), text);
      changed |= value != entry.getValue();
      mapped.put(entry.getKey(), value);
    }
    return changed ? mapped : map;
  }

  private static List<Object> list(List<Object> list, UnaryOperator<String> text) {
    var mapped = new ArrayList<Object>(list.size());
    var changed = false;
    for (var element : list) {
      var value = value(element, text);
      changed |= value != element;
      mapped.add(value);
    }
    return changed ? mapped : list;
  }

  @SuppressWarnings("unchecked")
  private static Object value(Object value, UnaryOperator<String> text) {
    return switch (value) {
      case String string -> text.apply(string);
      case Map<?, ?> map -> map((Map<String, Object>) map, text);
      case List<?> list -> list((List<Object>) list, text);
      case null, default -> value;
    };
  }
}
