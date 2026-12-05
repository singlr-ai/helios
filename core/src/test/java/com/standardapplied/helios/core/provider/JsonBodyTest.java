/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class JsonBodyTest {

  @Test
  void theArrayFieldIsAddedLastWithItsElementsInOrder() {
    assertEquals(
        "{\"a\":1,\"items\":[{\"x\":1},\"two\",3]}",
        body("{\"a\":1}", "items", "{\"x\":1}", "\"two\"", "3"));
  }

  @Test
  void anObjectWithoutFieldsIsTheArrayFieldAlone() {
    assertEquals("{\"items\":[1]}", body("{}", "items", "1"));
  }

  @Test
  void noElementsIsAnEmptyArray() {
    assertEquals("{\"a\":1,\"items\":[]}", body("{\"a\":1}", "items"));
    assertEquals("{\"items\":[]}", body("{}", "items"));
  }

  @Test
  void multiByteCharactersAreCopiedAsTheyAre() {
    assertEquals("{\"é\":\"☕\",\"items\":[\"😀\"]}", body("{\"é\":\"☕\"}", "items", "\"😀\""));
  }

  @Test
  void somethingOtherThanAnObjectIsRejected() {
    for (var notAnObject : List.of("", "{", "[]", "1", "{\"a\":1")) {
      var thrown = assertThrows(IllegalArgumentException.class, () -> body(notAnObject, "items"));

      assertEquals("not the JSON of an object", thrown.getMessage());
    }
  }

  @Test
  void aFieldNameThatIsNotPlainIsRejected() {
    for (var name : List.of("", "Items", "a\"b", "a b", "ítems")) {
      var thrown = assertThrows(IllegalArgumentException.class, () -> body("{}", name));

      assertEquals("not a plain field name: " + name, thrown.getMessage());
    }
  }

  private static String body(String object, String field, String... elements) {
    var parts = List.of(elements).stream().map(JsonBodyTest::utf8).toList();
    return new String(JsonBody.of(utf8(object), field, parts), StandardCharsets.UTF_8);
  }

  private static byte[] utf8(String text) {
    return text.getBytes(StandardCharsets.UTF_8);
  }
}
