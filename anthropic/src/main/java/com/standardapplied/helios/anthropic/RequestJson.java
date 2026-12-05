/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.anthropic;

import com.standardapplied.helios.anthropic.api.AnthropicJson;
import com.standardapplied.helios.anthropic.api.MessagesRequest;
import com.standardapplied.helios.anthropic.api.MessagesRequest.EncodedEntry;
import com.standardapplied.helios.anthropic.api.MessagesRequest.MessageEntry;
import com.standardapplied.helios.core.provider.JsonBody;
import java.nio.charset.StandardCharsets;

/**
 * The JSON a Messages API request is sent as, in UTF-8: the request's other fields, then its
 * messages, each entry built here encoded and each encoded one copied as it is ({@link JsonBody}).
 * Every part is encoded as the whole request would be, so the request reads the same as {@code
 * AnthropicJson.LENIENT} writes it, its messages last.
 */
final class RequestJson {

  private RequestJson() {}

  /** The JSON of {@code request}. */
  static byte[] of(MessagesRequest request) {
    var fields = encoded(request.withoutMessages());
    if (request.messages() == null) {
      return fields;
    }
    var entries =
        request.messages().stream()
            .map(
                entry ->
                    switch (entry) {
                      case EncodedEntry encoded -> encoded.json();
                      case MessageEntry built -> of(built);
                    })
            .toList();
    return JsonBody.of(fields, "messages", entries);
  }

  /** The JSON of one message entry, as it appears in a request. */
  static byte[] of(MessageEntry entry) {
    return encoded(entry);
  }

  private static byte[] encoded(Object value) {
    try {
      return AnthropicJson.LENIENT.writeValueAsString(value).getBytes(StandardCharsets.UTF_8);
    } catch (RuntimeException e) {
      throw new AnthropicException("Failed to serialize request", e);
    }
  }
}
