/*
 * Copyright (c) 2026 Standard Applied Intelligence Labs
 * SPDX-License-Identifier: MIT
 */

package com.standardapplied.helios.gemini;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.common.CostCalculator.Pricing;
import com.standardapplied.helios.core.common.CostEstimate;
import com.standardapplied.helios.core.model.Response.Usage;
import com.standardapplied.helios.gemini.api.InteractionUsage;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class GeminiPricingTest {

  private static final EnumSet<GeminiModelId> UNPRICED = EnumSet.of(GeminiModelId.GEMINI_3_7_FLASH);

  private static final Map<GeminiModelId, Pricing> LIST_PRICES =
      Map.of(
          GeminiModelId.GEMINI_4_ARGON, new Pricing(4_000_000L, 20_000_000L, 0L, 200_000L),
          GeminiModelId.GEMINI_4_CARBON, new Pricing(4_000_000L, 20_000_000L, 0L, 200_000L),
          GeminiModelId.GEMINI_4_NEON, new Pricing(3_000_000L, 15_000_000L, 0L, 150_000L),
          GeminiModelId.GEMINI_4_HYDROGEN, new Pricing(1_500_000L, 7_500_000L, 0L, 75_000L),
          GeminiModelId.GEMINI_3_6_FLASH, new Pricing(750_000L, 3_750_000L, 0L, 75_000L),
          GeminiModelId.GEMINI_3_8_FLASH, new Pricing(750_000L, 3_750_000L, 0L, 75_000L));

  private static Usage reported(int input, int output, int cached, int thoughts) {
    return GeminiResponseAssembler.usage(
        new InteractionUsage(input + output + thoughts, input, output, cached, thoughts));
  }

  @Test
  void asOfIsThePricingPageCheckDate() {
    assertEquals(LocalDate.of(2026, 12, 2), GeminiPricing.AS_OF);
  }

  @Test
  void everyModelIsEitherPricedInTheTableOrListedAsUnpriced() {
    var covered = EnumSet.copyOf(LIST_PRICES.keySet());
    covered.addAll(UNPRICED);

    assertEquals(EnumSet.allOf(GeminiModelId.class), covered);
  }

  @ParameterizedTest
  @EnumSource(GeminiModelId.class)
  void everyModelCarriesItsPublishedListPriceOrRefusesToBePriced(GeminiModelId model) {
    if (UNPRICED.contains(model)) {
      var ex = assertThrows(IllegalArgumentException.class, () -> GeminiPricing.pricing(model));
      assertEquals(
          "no price for model '"
              + model.id()
              + "'; Google has published none, add it to a static pricing table",
          ex.getMessage());
    } else {
      assertEquals(LIST_PRICES.get(model), GeminiPricing.pricing(model), model.name());
    }
  }

  @ParameterizedTest
  @EnumSource(GeminiModelId.class)
  void theCalculatorChargesEveryModelAtItsListPriceOrRefusesIt(GeminiModelId model) {
    var calculator = GeminiPricing.calculator();
    var usage = reported(1_000_000, 100_000, 400_000, 200_000);

    if (UNPRICED.contains(model)) {
      assertThrows(IllegalArgumentException.class, () -> calculator.cost(model.id(), usage));
    } else {
      assertEquals(LIST_PRICES.get(model).cost(usage), calculator.cost(model.id(), usage));
    }
  }

  @Test
  void thinkingTokensAreChargedOnceAtTheOutputRate() {
    var usage = reported(1_000, 100_000, 0, 900_000);

    assertEquals(1_000_000, usage.outputTokens());
    assertEquals(
        CostEstimate.ofMicroUsd(20_004_000L),
        GeminiPricing.calculator().cost("gemini-4-argon", usage));
  }

  @Test
  void cachedTokensAreChargedOnceAtTheCachedRateNotAlsoAtTheInputRate() {
    var usage = reported(1_000_000, 0, 400_000, 0);

    assertEquals(600_000, usage.inputTokens());
    assertEquals(400_000, usage.cacheReadInputTokens());
    assertEquals(
        CostEstimate.ofMicroUsd(2_480_000L),
        GeminiPricing.calculator().cost("gemini-4-argon", usage));
  }

  @Test
  void aTurnWithCachedAndThinkingTokensIsChargedEachTokenOnce() {
    var usage = reported(1_000_000, 100_000, 400_000, 200_000);

    assertEquals(
        CostEstimate.ofMicroUsd(8_480_000L),
        GeminiPricing.calculator().cost("gemini-4-argon", usage));
    assertEquals(
        CostEstimate.ofMicroUsd(1_605_000L),
        GeminiPricing.calculator().cost("gemini-3.8-flash", usage));
  }

  @ParameterizedTest
  @ValueSource(strings = {"gemini-5-ultra", "claude-opus-5-5", " "})
  void theCalculatorRefusesAModelOutsideTheCatalogue(String modelId) {
    var calculator = GeminiPricing.calculator();
    var usage = Usage.of(1_000_000, 1_000_000);

    var ex = assertThrows(IllegalArgumentException.class, () -> calculator.cost(modelId, usage));

    assertEquals(
        "no price for model '" + modelId + "'; add it to the pricing table", ex.getMessage());
  }

  @Test
  void theCalculatorRefusesTheModelWithoutAPublishedPrice() {
    var calculator = GeminiPricing.calculator();
    var usage = Usage.of(1_000_000, 1_000_000);

    var ex =
        assertThrows(
            IllegalArgumentException.class, () -> calculator.cost("gemini-3.7-flash", usage));

    assertEquals(
        "no price for model 'gemini-3.7-flash'; Google has published none, add it to a static"
            + " pricing table",
        ex.getMessage());
  }

  @Test
  void nullArgumentsAreRejected() {
    var calculator = GeminiPricing.calculator();

    assertThrows(NullPointerException.class, () -> GeminiPricing.pricing(null));
    assertThrows(NullPointerException.class, () -> calculator.cost(null, Usage.of(1, 1)));
    assertThrows(NullPointerException.class, () -> calculator.cost("gemini-4-argon", null));
  }
}
