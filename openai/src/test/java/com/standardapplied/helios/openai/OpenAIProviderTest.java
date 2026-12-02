/*
 * Copyright (c) 2026 Standard Applied Intelligence Labs
 * SPDX-License-Identifier: MIT
 */

package com.standardapplied.helios.openai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.standardapplied.helios.core.model.ModelConfig;
import com.standardapplied.helios.core.provider.StreamingModel;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpenAIProviderTest {

  private final OpenAIProvider provider = new OpenAIProvider();

  @Test
  void aMissingConfigFailsBeforeTheModelIdIsResolved() {
    var thrown =
        assertThrows(IllegalArgumentException.class, () -> provider.create("acme-unknown", null));

    assertEquals("config is required", thrown.getMessage());
  }

  @Test
  void providerName() {
    assertEquals("openai", provider.name());
  }

  @Test
  void supportsGpt54() {
    assertTrue(provider.supports("gpt-5.4"));
  }

  @Test
  void supportsGpt56Sol() {
    assertTrue(provider.supports("gpt-5.6-sol"));
  }

  @Test
  void supportsGpt6Family() {
    for (var id :
        List.of("gpt-6-astra", "gpt-6.1-sol", "gpt-6.1-terra", "gpt-6-sol", "gpt-6-luna")) {
      assertTrue(provider.supports(id), id);
    }
  }

  @Test
  void doesNotSupportARemovedModel() {
    for (var id :
        List.of(
            "gpt-5.6",
            "gpt-5.4-nano",
            "gpt-4.1",
            "gpt-4.1-mini",
            "gpt-4.1-nano",
            "gpt-4o",
            "gpt-4o-mini",
            "o3",
            "o4-mini")) {
      assertFalse(provider.supports(id), id);
    }
  }

  @Test
  void doesNotSupportUnknown() {
    assertFalse(provider.supports("davinci-003"));
  }

  @Test
  void doesNotSupportClaude() {
    assertFalse(provider.supports("claude-sonnet-4-6"));
  }

  @Test
  void doesNotSupportGemini() {
    assertFalse(provider.supports("gemini-3.8-flash"));
  }

  @Test
  void createReturnsModel() {
    var config = ModelConfig.newBuilder().withApiKey("test-key").build();
    var model = provider.create("gpt-6-luna", config);
    assertNotNull(model);
    assertInstanceOf(StreamingModel.class, model);
    assertEquals("gpt-6-luna", model.id());
  }

  @Test
  void createUnsupportedModelThrows() {
    var config = ModelConfig.newBuilder().withApiKey("test-key").build();
    assertThrows(IllegalArgumentException.class, () -> provider.create("unknown-model", config));
  }
}
