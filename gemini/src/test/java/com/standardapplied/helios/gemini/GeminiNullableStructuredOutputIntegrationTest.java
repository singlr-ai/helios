/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.gemini;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.ModelConfig;
import com.standardapplied.helios.core.schema.OutputSchema;
import com.standardapplied.helios.core.test.ModelIntegrationContract.MemberCard;
import java.util.List;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Verifies that Gemini accepts nullable JSON Schema type lists ({@code ["string", "null"]}, {@code
 * ["object", "null"]}, {@code ["array", "null"]}) and parses constrained structured answers into
 * {@link MemberCard}.
 */
@EnabledIfEnvironmentVariable(named = "GEMINI_API_KEY", matches = ".+")
class GeminiNullableStructuredOutputIntegrationTest {

  @ParameterizedTest
  @EnumSource(names = {"GEMINI_3_8_FLASH", "GEMINI_4_HYDROGEN"})
  void nullableStructuredOutputIsAcceptedAndParsed(GeminiModelId modelId) {
    var config = ModelConfig.newBuilder().withApiKey(System.getenv("GEMINI_API_KEY")).build();
    var messages =
        List.of(
            Message.user(
                "Extract fields from this card: Member ID is ABC123. No payer ID, status, notes,"
                    + " or copay are listed; use null for absent fields."));

    try (var model = new GeminiProvider().create(modelId.id(), config)) {
      var response = model.chat(messages, List.of(), OutputSchema.of(MemberCard.class));

      assertTrue(response.hasParsed(), "Expected parsed output to be present");
      assertNotNull(response.parsed());
      assertNotNull(response.parsed().memberId());
    }
  }
}
