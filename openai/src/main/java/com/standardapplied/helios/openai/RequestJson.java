/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.openai;

import com.standardapplied.helios.core.provider.JsonBody;
import com.standardapplied.helios.openai.api.InputItem;
import com.standardapplied.helios.openai.api.OpenAIJson;
import com.standardapplied.helios.openai.api.ResponsesRequest;
import com.standardapplied.helios.openai.api.ResponsesRequest.EncodedItems;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * The JSON a Responses API request is sent as, in UTF-8: the request's other fields, then its
 * input, each item built here encoded and each message's encoded items copied as they are ({@link
 * JsonBody}). Every part is encoded as the whole request would be, so the request reads the same as
 * {@code OpenAIJson.LENIENT} writes it, its input last.
 */
final class RequestJson {

  private RequestJson() {}

  /** The JSON of {@code request}. */
  static byte[] of(ResponsesRequest request) {
    var fields = encoded(request.withoutInput());
    if (request.input() == null) {
      return fields;
    }
    var input =
        request.input().stream()
            .map(
                part ->
                    switch (part) {
                      case EncodedItems encoded -> encoded.json();
                      case InputItem item -> encoded(item);
                    })
            .toList();
    return JsonBody.of(fields, "input", input);
  }

  /** The JSON of {@code items} as they appear in a request's input, separated by commas. */
  static byte[] joined(List<InputItem> items) {
    var array = encoded(items);
    return Arrays.copyOfRange(array, 1, array.length - 1);
  }

  private static byte[] encoded(Object value) {
    try {
      return OpenAIJson.LENIENT.writeValueAsString(value).getBytes(StandardCharsets.UTF_8);
    } catch (RuntimeException e) {
      throw new OpenAIException("Failed to serialize request", e);
    }
  }
}
