/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NullableSchemaTest {

  enum Status {
    ACTIVE,
    INACTIVE
  }

  record Copay(@Nullable String primaryCare, @Nullable String specialist) {}

  record InsuranceCard(
      String memberId,
      @Nullable @Description("Payer identifier") String payerId,
      @Nullable Integer groupSize,
      @Nullable Double deductible,
      @Nullable Boolean active,
      @Nullable Status status,
      @Nullable List<String> notes,
      @Nullable String[] codes,
      @Nullable Copay copay,
      @Nullable Map<String, String> extras) {}

  record NullablePrimitiveRecord(@Nullable int count) {}

  static class NullablePrimitiveBean {
    @Nullable
    public boolean isActive() {
      return true;
    }
  }

  @Test
  @SuppressWarnings("unchecked")
  void generatesNullableTypesAcrossScalarsEnumsListsMapsAndNestedRecords() {
    var schema = SchemaGenerator.generate(InsuranceCard.class);
    var map = schema.toMap();
    var props = (Map<String, Object>) map.get("properties");

    assertEquals(
        List.of(
            "memberId",
            "payerId",
            "groupSize",
            "deductible",
            "active",
            "status",
            "notes",
            "codes",
            "copay",
            "extras"),
        schema.required());

    assertFalse(schema.properties().get("memberId").nullable());
    assertEquals("string", ((Map<String, Object>) props.get("memberId")).get("type"));

    var payer = (Map<String, Object>) props.get("payerId");
    assertEquals(List.of("string", "null"), payer.get("type"));
    assertEquals("Payer identifier", payer.get("description"));

    assertEquals(
        List.of("integer", "null"), ((Map<String, Object>) props.get("groupSize")).get("type"));
    assertEquals(
        List.of("number", "null"), ((Map<String, Object>) props.get("deductible")).get("type"));
    assertEquals(
        List.of("boolean", "null"), ((Map<String, Object>) props.get("active")).get("type"));

    var status = (Map<String, Object>) props.get("status");
    assertEquals(List.of("string", "null"), status.get("type"));
    assertEquals(Arrays.asList("ACTIVE", "INACTIVE", null), status.get("enum"));

    assertEquals(List.of("array", "null"), ((Map<String, Object>) props.get("notes")).get("type"));
    assertEquals(List.of("array", "null"), ((Map<String, Object>) props.get("codes")).get("type"));
    assertEquals(
        List.of("object", "null"), ((Map<String, Object>) props.get("extras")).get("type"));

    var copay = (Map<String, Object>) props.get("copay");
    assertEquals(List.of("object", "null"), copay.get("type"));
    assertEquals(List.of("primaryCare", "specialist"), copay.get("required"));
    var copayProps = (Map<String, Object>) copay.get("properties");
    assertEquals(
        List.of("string", "null"),
        ((Map<String, Object>) copayProps.get("primaryCare")).get("type"));
  }

  @Test
  void rejectsNullableOnPrimitiveRecordComponent() {
    var ex =
        assertThrows(
            IllegalArgumentException.class,
            () -> SchemaGenerator.generate(NullablePrimitiveRecord.class));
    assertTrue(ex.getMessage().contains("count"));
    assertTrue(ex.getMessage().contains("boxed"));
  }

  @Test
  void rejectsNullableOnPrimitiveBeanAccessor() {
    var ex =
        assertThrows(
            IllegalArgumentException.class,
            () -> SchemaGenerator.generate(NullablePrimitiveBean.class));
    assertTrue(ex.getMessage().contains("active"));
    assertTrue(ex.getMessage().contains("boxed"));
  }

  @Test
  void validatorAcceptsAllNullsAndValidNestedObjectsForGeneratedCard() {
    var schema = SchemaGenerator.generate(InsuranceCard.class);
    var allNull = new LinkedHashMap<String, Object>();
    allNull.put("memberId", "ABC123");
    allNull.put("payerId", null);
    allNull.put("groupSize", null);
    allNull.put("deductible", null);
    allNull.put("active", null);
    allNull.put("status", null);
    allNull.put("notes", null);
    allNull.put("codes", null);
    allNull.put("copay", null);
    allNull.put("extras", null);

    assertTrue(SchemaValidator.validate(allNull, schema).isEmpty());

    var copay = new LinkedHashMap<String, Object>();
    copay.put("primaryCare", "$20");
    copay.put("specialist", null);
    allNull.put("status", "ACTIVE");
    allNull.put("notes", List.of("PPO"));
    allNull.put("copay", copay);
    assertTrue(SchemaValidator.validate(allNull, schema).isEmpty());
  }
}
