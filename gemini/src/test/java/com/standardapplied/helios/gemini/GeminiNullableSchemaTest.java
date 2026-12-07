/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.gemini;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.ModelConfig;
import com.standardapplied.helios.core.schema.OutputSchema;
import com.standardapplied.helios.core.schema.StructuredContentParser;
import com.standardapplied.helios.core.test.ModelIntegrationContract.MemberCard;
import com.standardapplied.helios.gemini.api.GeminiJson;
import java.util.List;
import org.junit.jupiter.api.Test;

class GeminiNullableSchemaTest {

  @Test
  void responseFormatSerializesNullableTypesAndNullEnumEntry() {
    var config = ModelConfig.newBuilder().withApiKey("test-key").build();
    var requests = new GeminiRequestBuilder(GeminiModelId.GEMINI_3_8_FLASH, config);
    var outputSchema = OutputSchema.of(MemberCard.class);

    var turn =
        requests.build(List.of(Message.user("Extract")), List.of(), outputSchema.schema().toMap());
    var wire = GeminiJson.LENIENT.writeValueAsString(turn.request());

    assertTrue(wire.contains("\"payerId\":{\"type\":[\"string\",\"null\"]}"));
    assertTrue(
        wire.contains(
            "\"status\":{\"type\":[\"string\",\"null\"],\"enum\":[\"ACTIVE\",\"INACTIVE\",null]}"));
    assertTrue(wire.contains("\"notes\":{\"type\":[\"array\",\"null\"]"));
    assertTrue(wire.contains("\"copay\":{\"type\":[\"object\",\"null\"]"));
  }

  @Test
  void structuredParserReadsExplicitJsonNullsIntoNullableRecordComponents() {
    var json =
        "{\"memberId\":\"M-42\",\"payerId\":null,\"status\":null,\"notes\":null,\"copay\":null}";

    var card =
        StructuredContentParser.parse(
            json, OutputSchema.of(MemberCard.class), GeminiJson.STRUCTURED);

    assertEquals("M-42", card.memberId());
    assertNull(card.payerId());
    assertNull(card.status());
    assertNull(card.notes());
    assertNull(card.copay());
  }
}
