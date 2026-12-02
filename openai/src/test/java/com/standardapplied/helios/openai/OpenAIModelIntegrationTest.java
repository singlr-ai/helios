/*
 * Copyright (c) 2026 Standard Applied Intelligence Labs
 * SPDX-License-Identifier: MIT
 */

package com.standardapplied.helios.openai;

import com.standardapplied.helios.core.model.Model;
import com.standardapplied.helios.core.model.ModelConfig;
import com.standardapplied.helios.core.test.ModelIntegrationContract;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

@EnabledIfEnvironmentVariable(named = "OPENAI_API_KEY", matches = ".+")
class OpenAIModelIntegrationTest extends ModelIntegrationContract {

  private static Model model;

  OpenAIModelIntegrationTest() {
    super("gpt-6-luna", "openai", 1_050_000);
  }

  @BeforeAll
  static void setUp() {
    model = gpt6Luna(ModelConfig.newBuilder());
  }

  private static Model gpt6Luna(ModelConfig.Builder config) {
    return new OpenAIProvider()
        .create(
            OpenAIModelId.GPT_6_LUNA.id(),
            config.withApiKey(System.getenv("OPENAI_API_KEY")).build());
  }

  @Override
  protected Model model() {
    return model;
  }

  @Override
  protected Model model(ModelConfig.Builder config) {
    return gpt6Luna(config);
  }
}
