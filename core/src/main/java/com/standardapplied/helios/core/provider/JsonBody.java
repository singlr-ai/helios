/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.provider;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A JSON request body put together from parts already encoded in UTF-8: an object's fields, then
 * one array field whose elements are given as their JSON, written once into an array of the exact
 * length. A provider that reuses the encoding of a conversation's messages sends its request so.
 */
public final class JsonBody {

  private static final Pattern FIELD_NAME = Pattern.compile("[a-z_]+");

  private JsonBody() {}

  /**
   * {@code object} with the field {@code arrayField} added last, its elements {@code elements} in
   * order. An element may hold several array elements separated by commas.
   *
   * @param object the JSON of an object without {@code arrayField}
   * @param arrayField the array field's name, lowercase letters and underscores
   * @param elements the JSON of each element
   * @return the body
   * @throws IllegalArgumentException if {@code object} is not a JSON object or {@code arrayField}
   *     is not such a name
   */
  public static byte[] of(byte[] object, String arrayField, List<byte[]> elements) {
    if (object.length < 2 || object[0] != '{' || object[object.length - 1] != '}') {
      throw new IllegalArgumentException("not the JSON of an object");
    }
    if (!FIELD_NAME.matcher(arrayField).matches()) {
      throw new IllegalArgumentException("not a plain field name: " + arrayField);
    }
    var field = ("\"" + arrayField + "\":[").getBytes(StandardCharsets.UTF_8);
    var hasFields = object.length > 2;
    var length = object.length - 1 + (hasFields ? 1 : 0) + field.length + 2;
    for (var element : elements) {
      length += element.length;
    }
    length += Math.max(0, elements.size() - 1);
    var body = ByteBuffer.allocate(length).put(object, 0, object.length - 1);
    if (hasFields) {
      body.put((byte) ',');
    }
    body.put(field);
    for (var i = 0; i < elements.size(); i++) {
      if (i > 0) {
        body.put((byte) ',');
      }
      body.put(elements.get(i));
    }
    return body.put((byte) ']').put((byte) '}').array();
  }
}
