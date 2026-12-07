/*
 * Copyright (c) 2026 Standard Applied Intelligence Labs
 * SPDX-License-Identifier: MIT
 */

package com.standardapplied.helios.core.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SchemaValidatorTest {

  @Test
  void nullSchemaPasses() {
    assertTrue(SchemaValidator.validate("anything", null).isEmpty());
  }

  @Test
  void unknownTypePasses() {
    var schema = new JsonSchema("custom-type", null, null, null, null, null, null, null, false);
    assertTrue(SchemaValidator.validate("anything", schema).isEmpty());
  }

  @Test
  void schemaWithNullTypePasses() {
    var schema = new JsonSchema(null, null, null, null, null, null, null, null, false);
    assertTrue(SchemaValidator.validate("anything", schema).isEmpty());
  }

  @Test
  void stringAcceptsString() {
    assertTrue(SchemaValidator.validate("hello", JsonSchema.string()).isEmpty());
  }

  @Test
  void stringRejectsNonString() {
    var errors = SchemaValidator.validate(42, JsonSchema.string());
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("expected string"));
  }

  @Test
  void integerAcceptsIntLongShortByte() {
    assertTrue(SchemaValidator.validate(1, JsonSchema.integer()).isEmpty());
    assertTrue(SchemaValidator.validate(1L, JsonSchema.integer()).isEmpty());
    assertTrue(SchemaValidator.validate((short) 1, JsonSchema.integer()).isEmpty());
    assertTrue(SchemaValidator.validate((byte) 1, JsonSchema.integer()).isEmpty());
  }

  @Test
  void integerAcceptsWholeDouble() {
    assertTrue(SchemaValidator.validate(2.0, JsonSchema.integer()).isEmpty());
  }

  @Test
  void integerRejectsFractionalDouble() {
    var errors = SchemaValidator.validate(2.5, JsonSchema.integer());
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("non-integer"));
  }

  @Test
  void integerRejectsString() {
    var errors = SchemaValidator.validate("3", JsonSchema.integer());
    assertEquals(1, errors.size());
  }

  @Test
  void numberAcceptsAnyNumeric() {
    assertTrue(SchemaValidator.validate(2.5, JsonSchema.number()).isEmpty());
    assertTrue(SchemaValidator.validate(7, JsonSchema.number()).isEmpty());
  }

  @Test
  void numberRejectsString() {
    var errors = SchemaValidator.validate("nope", JsonSchema.number());
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("expected number"));
  }

  @Test
  void booleanAcceptsBoolean() {
    assertTrue(SchemaValidator.validate(true, JsonSchema.bool()).isEmpty());
    assertTrue(SchemaValidator.validate(false, JsonSchema.bool()).isEmpty());
  }

  @Test
  void booleanRejectsNonBoolean() {
    var errors = SchemaValidator.validate("true", JsonSchema.bool());
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("expected boolean"));
  }

  @Test
  void enumAcceptsAllowedValue() {
    var schema = JsonSchema.enumOf(List.of("yes", "no"));
    assertTrue(SchemaValidator.validate("yes", schema).isEmpty());
  }

  @Test
  void enumRejectsDisallowedValue() {
    var schema = JsonSchema.enumOf(List.of("yes", "no"));
    var errors = SchemaValidator.validate("maybe", schema);
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("must be one of"));
  }

  @Test
  void arrayAcceptsList() {
    var schema = JsonSchema.array(JsonSchema.string());
    assertTrue(SchemaValidator.validate(List.of("a", "b"), schema).isEmpty());
  }

  @Test
  void arrayRejectsNonList() {
    var schema = JsonSchema.array(JsonSchema.string());
    var errors = SchemaValidator.validate("a,b", schema);
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("expected array"));
  }

  @Test
  void arrayValidatesEachItem() {
    var schema = JsonSchema.array(JsonSchema.integer());
    var errors = SchemaValidator.validate(List.of(1, "two", 3, "four"), schema);
    assertEquals(2, errors.size());
    assertTrue(errors.get(0).contains("[1]"));
    assertTrue(errors.get(1).contains("[3]"));
  }

  @Test
  void objectRejectsNonMap() {
    var schema = JsonSchema.object().withProperty("x", JsonSchema.string(), true).build();
    var errors = SchemaValidator.validate("not-a-map", schema);
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("expected object"));
  }

  @Test
  void objectFlagsMissingRequiredField() {
    var schema =
        JsonSchema.object()
            .withProperty("name", JsonSchema.string(), true)
            .withProperty("count", JsonSchema.integer(), true)
            .build();
    var errors = SchemaValidator.validate(Map.of("name", "x"), schema);
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("count"));
    assertTrue(errors.get(0).contains("required"));
  }

  @Test
  void objectFlagsExplicitNullForRequiredField() {
    var schema = JsonSchema.object().withProperty("name", JsonSchema.string(), true).build();
    var data = new java.util.HashMap<String, Object>();
    data.put("name", null);
    var errors = SchemaValidator.validate(data, schema);
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("required"));
  }

  @Test
  void objectValidatesNestedProperties() {
    var inner = JsonSchema.object().withProperty("city", JsonSchema.string(), true).build();
    var outer = JsonSchema.object().withProperty("address", inner, true).build();
    var errors = SchemaValidator.validate(Map.of("address", Map.of("city", 42)), outer);
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("address.city"));
    assertTrue(errors.get(0).contains("expected string"));
  }

  @Test
  void additionalPropertiesValidated() {
    var schema =
        new JsonSchema("object", null, null, null, null, null, null, JsonSchema.integer(), false);
    var errors = SchemaValidator.validate(Map.of("a", 1, "b", "two"), schema);
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).contains("'b'"));
  }

  @Test
  void additionalPropertiesSkipsDeclaredOnes() {
    var schema =
        new JsonSchema(
            "object",
            new LinkedHashMap<>(Map.of("declared", JsonSchema.string())),
            null,
            null,
            null,
            null,
            null,
            JsonSchema.integer(),
            false);
    var errors = SchemaValidator.validate(Map.of("declared", "ok", "extra", 7), schema);
    assertTrue(errors.isEmpty());
  }

  @Test
  void describeTypeCoversCommonValues() {
    var schema = JsonSchema.string();
    assertTrue(SchemaValidator.validate(null, schema).get(0).contains("null"));
    assertTrue(SchemaValidator.validate(Map.of(), schema).get(0).contains("object"));
    assertTrue(SchemaValidator.validate(List.of(), schema).get(0).contains("array"));
    assertTrue(SchemaValidator.validate(true, schema).get(0).contains("boolean"));
    assertTrue(SchemaValidator.validate(42, schema).get(0).contains("number"));
  }

  @Test
  void describeTypeFallsBackToJavaSimpleName() {
    assertEquals(
        List.of("expected string, got Optional"),
        SchemaValidator.validate(Optional.empty(), JsonSchema.string()));
  }

  @Test
  void integerRejectsInfinity() {
    assertEquals(
        List.of("expected integer, got non-integer number Infinity"),
        SchemaValidator.validate(Double.POSITIVE_INFINITY, JsonSchema.integer()));
  }

  @Test
  void emptyEnumAcceptsAnyString() {
    assertTrue(SchemaValidator.validate("anything", JsonSchema.enumOf(List.of())).isEmpty());
  }

  @Test
  void arrayWithoutItemsSchemaAcceptsAnyElements() {
    var schema = JsonSchema.array(null);
    assertTrue(SchemaValidator.validate(List.of(1, "two", Map.of()), schema).isEmpty());
  }

  @Test
  void nullableLeafAcceptsNullAndValidValueButRejectsWrongType() {
    var schema = JsonSchema.string().withNullable();

    assertTrue(SchemaValidator.validate(null, schema).isEmpty());
    assertTrue(SchemaValidator.validate("ok", schema).isEmpty());
    assertEquals(1, SchemaValidator.validate(42, schema).size());
  }

  @Test
  void requiredNullableFieldAcceptsExplicitNullAndOmittedKey() {
    var schema =
        JsonSchema.object()
            .withProperty("id", JsonSchema.string(), true)
            .withProperty("payerId", JsonSchema.string().withNullable(), true)
            .build();
    var withNull = new java.util.HashMap<String, Object>();
    withNull.put("id", "ABC123");
    withNull.put("payerId", null);

    assertTrue(SchemaValidator.validate(withNull, schema).isEmpty());
    assertTrue(SchemaValidator.validate(Map.of("id", "ABC123"), schema).isEmpty());
    assertTrue(SchemaValidator.validate(Map.of("id", "ABC123", "payerId", "P1"), schema).isEmpty());
    assertEquals(1, SchemaValidator.validate(Map.of("id", "ABC123", "payerId", 99), schema).size());
  }

  @Test
  void optionalNonNullableFieldRejectsExplicitNullButAllowsOmission() {
    var schema =
        JsonSchema.object()
            .withProperty("id", JsonSchema.string(), true)
            .withProperty("note", JsonSchema.string(), false)
            .build();
    var withNull = new java.util.HashMap<String, Object>();
    withNull.put("id", "ABC123");
    withNull.put("note", null);

    assertTrue(SchemaValidator.validate(Map.of("id", "ABC123"), schema).isEmpty());
    var errors = SchemaValidator.validate(withNull, schema);
    assertEquals(1, errors.size());
    assertTrue(errors.getFirst().contains("field 'note' expected string, got null"));
  }

  @Test
  void optionalNullableFieldAcceptsNullWhenNoRequiredListExists() {
    var schema =
        JsonSchema.object()
            .withProperty("note", JsonSchema.string().withNullable(), false)
            .withProperty("strict", JsonSchema.string(), false)
            .build();
    var withNull = new java.util.HashMap<String, Object>();
    withNull.put("note", null);

    assertTrue(SchemaValidator.validate(withNull, schema).isEmpty());
    assertTrue(SchemaValidator.validate(Map.of(), schema).isEmpty());

    var nonNullableNull = new java.util.HashMap<String, Object>();
    nonNullableNull.put("strict", null);
    assertEquals(1, SchemaValidator.validate(nonNullableNull, schema).size());
  }

  @Test
  void requiredNameWithoutPropertyDefinitionStillFailsWhenMissing() {
    var withoutProperties =
        new JsonSchema("object", null, null, List.of("id"), null, null, null, null, false);
    var withOtherProperty =
        JsonSchema.object()
            .withProperty("other", JsonSchema.string(), false)
            .withRequired("id")
            .build();

    assertEquals(1, SchemaValidator.validate(Map.of(), withoutProperties).size());
    assertEquals(1, SchemaValidator.validate(Map.of(), withOtherProperty).size());
  }

  @Test
  void nullableNestedObjectEnumAndArrayValidateNullAndNonNullValues() {
    var copay =
        JsonSchema.object()
            .withProperty("primaryCare", JsonSchema.string().withNullable(), true)
            .build()
            .withNullable();
    var card =
        JsonSchema.object()
            .withProperty(
                "status", JsonSchema.enumOf(List.of("ACTIVE", "INACTIVE")).withNullable(), true)
            .withProperty("notes", JsonSchema.array(JsonSchema.string()).withNullable(), true)
            .withProperty("copay", copay, true)
            .build();
    var allNull = new java.util.HashMap<String, Object>();
    allNull.put("status", null);
    allNull.put("notes", null);
    allNull.put("copay", null);

    assertTrue(SchemaValidator.validate(allNull, card).isEmpty());

    var nestedNull = new java.util.HashMap<String, Object>();
    nestedNull.put("primaryCare", null);
    assertTrue(
        SchemaValidator.validate(
                Map.of("status", "ACTIVE", "notes", List.of("a"), "copay", nestedNull), card)
            .isEmpty());

    var invalid =
        SchemaValidator.validate(
            Map.of("status", "UNKNOWN", "notes", List.of(1), "copay", Map.of("primaryCare", 5)),
            card);
    assertEquals(3, invalid.size());
  }
}
