/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.schema;

import java.lang.reflect.AnnotatedElement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.SequencedMap;

/**
 * Collects the properties of one object schema in declaration order, applying each member's {@link
 * Description} and {@link Nullable} annotations and listing every property in {@code required}.
 */
final class ObjectProperties {

  private final SequencedMap<String, JsonSchema> properties = new LinkedHashMap<>();
  private final List<String> required = new ArrayList<>();

  boolean contains(String name) {
    return properties.containsKey(name);
  }

  void add(String name, JsonSchema schema, AnnotatedElement member, boolean primitive) {
    var effective = schema;
    if (member.getAnnotation(Nullable.class) != null) {
      if (primitive) {
        throw new IllegalArgumentException(
            "@Nullable cannot be applied to primitive property '"
                + name
                + "'; use the boxed type instead");
      }
      effective = effective.withNullable();
    }
    properties.put(name, described(effective, member));
    required.add(name);
  }

  /** The object schema of {@code type}, described by its own {@link Description}. */
  JsonSchema toSchema(AnnotatedElement type) {
    return described(
        new JsonSchema(
            "object",
            properties,
            null,
            required.isEmpty() ? null : List.copyOf(required),
            null,
            null,
            null,
            null,
            false),
        type);
  }

  private static JsonSchema described(JsonSchema schema, AnnotatedElement element) {
    var description = element.getAnnotation(Description.class);
    return description == null ? schema : schema.withDescription(description.value());
  }
}
