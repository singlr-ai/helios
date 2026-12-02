/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.core.cloak.Cloak;
import com.standardapplied.helios.core.model.BlockingModel;
import com.standardapplied.helios.core.model.FinishReason;
import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.Response;
import com.standardapplied.helios.core.tool.Tool;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Sends a text through a real {@link Cloak} to a recording model and reports what the model
 * received and the value behind every placeholder. The model answers with the placeholders it was
 * sent, each followed by a NUL; the cloak restores them in that answer, which yields the exact
 * value it issued each for.
 */
final class CloakProbe {

  /**
   * What a model was sent.
   *
   * @param text the cloaked text
   * @param values the original value of each placeholder in {@code text}
   */
  record Cloaked(String text, Map<String, String> values) {}

  static final Pattern PLACEHOLDER =
      Pattern.compile("\\[[A-Z]++(?:_[A-Z]++)*+_[1-9][0-9]{0,8}+\\]");
  private static final char SEPARATOR = '\0';

  private CloakProbe() {}

  static Cloaked run(Cloak cloak, String text) {
    var model = new Recording();
    var answer = cloak.wrap(model).chat(List.of(Message.user(text)), List.of()).content();
    var placeholders = List.copyOf(model.placeholders());
    var values = new LinkedHashMap<String, String>();
    var restored = answer.split(String.valueOf(SEPARATOR), -1);
    for (var i = 0; i < placeholders.size(); i++) {
      values.put(placeholders.get(i), restored[i]);
    }
    return new Cloaked(model.received, values);
  }

  private static final class Recording implements BlockingModel {
    private String received;

    @Override
    public Response<Void> chat(List<Message> messages, List<Tool> tools) {
      received = messages.getFirst().content();
      var answer = new StringBuilder();
      placeholders().forEach(placeholder -> answer.append(placeholder).append(SEPARATOR));
      return Response.newBuilder()
          .withContent(answer.toString())
          .withFinishReason(FinishReason.STOP)
          .build();
    }

    private LinkedHashSet<String> placeholders() {
      var found = new LinkedHashSet<String>();
      PLACEHOLDER.matcher(received).results().forEach(match -> found.add(match.group()));
      return found;
    }

    @Override
    public String id() {
      return "recording";
    }

    @Override
    public String provider() {
      return "test";
    }
  }
}
