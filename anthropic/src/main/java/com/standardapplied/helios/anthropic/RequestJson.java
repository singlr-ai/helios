/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.anthropic;

import com.standardapplied.helios.anthropic.api.AnthropicJson;
import com.standardapplied.helios.anthropic.api.MessagesRequest;
import com.standardapplied.helios.anthropic.api.MessagesRequest.EncodedEntry;
import com.standardapplied.helios.anthropic.api.MessagesRequest.MessageEntry;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/**
 * The JSON a Messages API request is sent as, in UTF-8: the request's other fields, then its
 * messages, each entry built here encoded and each encoded one copied as it is, into one array of
 * the exact length. Every part is encoded as the whole request would be, so the request reads the
 * same as {@code AnthropicJson.LENIENT} writes it, its messages last.
 */
final class RequestJson {

  private static final byte[] MESSAGES = "\"messages\":[".getBytes(StandardCharsets.UTF_8);

  private RequestJson() {}

  /** The JSON of {@code request}. */
  static byte[] of(MessagesRequest request) {
    var fields = encoded(request.withoutMessages());
    if (request.messages() == null) {
      return fields;
    }
    var entries = new ArrayList<byte[]>(request.messages().size());
    var entriesLength = 0;
    for (var entry : request.messages()) {
      var json =
          switch (entry) {
            case EncodedEntry encoded -> encoded.json();
            case MessageEntry built -> of(built);
          };
      entries.add(json);
      entriesLength += json.length;
    }
    var hasFields = fields.length > 2;
    var body =
        ByteBuffer.allocate(
            fields.length
                - 1
                + (hasFields ? 1 : 0)
                + MESSAGES.length
                + entriesLength
                + Math.max(0, entries.size() - 1)
                + 2);
    body.put(fields, 0, fields.length - 1);
    if (hasFields) {
      body.put((byte) ',');
    }
    body.put(MESSAGES);
    for (var i = 0; i < entries.size(); i++) {
      if (i > 0) {
        body.put((byte) ',');
      }
      body.put(entries.get(i));
    }
    return body.put((byte) ']').put((byte) '}').array();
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
