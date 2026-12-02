/*
 * Copyright (c) 2026 Standard Applied Intelligence Labs
 * SPDX-License-Identifier: MIT
 */

package com.standardapplied.helios.openai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.common.CostCalculator.Pricing;
import com.standardapplied.helios.core.common.CostEstimate;
import com.standardapplied.helios.core.model.Response.Usage;
import com.standardapplied.helios.openai.api.ApiUsage;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class OpenAIPricingTest {

  private static final EnumSet<OpenAIModelId> UNPRICED =
      EnumSet.of(OpenAIModelId.GPT_5_6, OpenAIModelId.GPT_4_1_NANO, OpenAIModelId.O4_MINI);

  private record Rates(Pricing shortContext, Pricing longContext) {}

  private static Pricing rate(long input, long cachedInput, long output, long cacheWrite) {
    return new Pricing(input, output, cacheWrite, cachedInput);
  }

  private static Rates both(Pricing shortContext, Pricing longContext) {
    return new Rates(shortContext, longContext);
  }

  private static Rates single(Pricing price) {
    return new Rates(price, null);
  }

  private static final Map<OpenAIModelId, Rates> LIST_PRICES =
      Map.ofEntries(
          Map.entry(
              OpenAIModelId.GPT_6_ASTRA,
              both(
                  rate(10_000_000L, 1_000_000L, 50_000_000L, 12_500_000L),
                  rate(20_000_000L, 2_000_000L, 75_000_000L, 25_000_000L))),
          Map.entry(
              OpenAIModelId.GPT_6_1_SOL,
              both(
                  rate(2_000_000L, 100_000L, 10_000_000L, 2_500_000L),
                  rate(4_000_000L, 200_000L, 15_000_000L, 5_000_000L))),
          Map.entry(
              OpenAIModelId.GPT_6_1_TERRA,
              both(
                  rate(1_000_000L, 50_000L, 5_000_000L, 1_250_000L),
                  rate(2_000_000L, 100_000L, 7_500_000L, 2_500_000L))),
          Map.entry(
              OpenAIModelId.GPT_6_SOL,
              both(
                  rate(2_000_000L, 200_000L, 10_000_000L, 2_500_000L),
                  rate(4_000_000L, 400_000L, 15_000_000L, 5_000_000L))),
          Map.entry(
              OpenAIModelId.GPT_6_LUNA,
              both(
                  rate(100_000L, 10_000L, 500_000L, 125_000L),
                  rate(200_000L, 20_000L, 750_000L, 250_000L))),
          Map.entry(
              OpenAIModelId.GPT_5_6_SOL,
              both(
                  rate(5_000_000L, 500_000L, 30_000_000L, 6_250_000L),
                  rate(10_000_000L, 1_000_000L, 45_000_000L, 12_500_000L))),
          Map.entry(
              OpenAIModelId.GPT_5_6_TERRA,
              both(
                  rate(2_000_000L, 200_000L, 12_000_000L, 2_500_000L),
                  rate(4_000_000L, 400_000L, 18_000_000L, 5_000_000L))),
          Map.entry(
              OpenAIModelId.GPT_5_6_LUNA,
              both(
                  rate(200_000L, 20_000L, 1_200_000L, 250_000L),
                  rate(400_000L, 40_000L, 1_800_000L, 500_000L))),
          Map.entry(
              OpenAIModelId.GPT_5_5,
              both(
                  rate(5_000_000L, 500_000L, 30_000_000L, 0L),
                  rate(10_000_000L, 1_000_000L, 45_000_000L, 0L))),
          Map.entry(
              OpenAIModelId.GPT_5_4,
              both(
                  rate(2_500_000L, 250_000L, 15_000_000L, 0L),
                  rate(5_000_000L, 500_000L, 22_500_000L, 0L))),
          Map.entry(OpenAIModelId.GPT_5_4_MINI, single(rate(750_000L, 75_000L, 4_500_000L, 0L))),
          Map.entry(OpenAIModelId.GPT_5_4_NANO, single(rate(200_000L, 20_000L, 1_250_000L, 0L))),
          Map.entry(OpenAIModelId.GPT_4_1, single(rate(2_000_000L, 500_000L, 8_000_000L, 0L))),
          Map.entry(OpenAIModelId.GPT_4_1_MINI, single(rate(400_000L, 100_000L, 1_600_000L, 0L))),
          Map.entry(OpenAIModelId.GPT_4O, single(rate(2_500_000L, 1_250_000L, 10_000_000L, 0L))),
          Map.entry(OpenAIModelId.GPT_4O_MINI, single(rate(150_000L, 75_000L, 600_000L, 0L))),
          Map.entry(OpenAIModelId.O3, single(rate(2_000_000L, 500_000L, 8_000_000L, 0L))));

  private static Usage reported(int input, int output, int cached, int written, int reasoning) {
    return OpenAIResponseAssembler.usage(
        new ApiUsage(
            input,
            output,
            input + output,
            new ApiUsage.InputTokensDetails(cached, written),
            new ApiUsage.OutputTokensDetails(reasoning)));
  }

  @Test
  void asOfIsThePricingPageCheckDate() {
    assertEquals(LocalDate.of(2026, 12, 2), OpenAIPricing.AS_OF);
  }

  @Test
  void everyModelIsEitherPricedInTheTableOrListedAsUnpriced() {
    var covered = EnumSet.copyOf(LIST_PRICES.keySet());
    covered.addAll(UNPRICED);

    assertEquals(EnumSet.allOf(OpenAIModelId.class), covered);
  }

  @ParameterizedTest
  @EnumSource(OpenAIModelId.class)
  void pricingIsTheShortContextListPriceOrRefusesToBePriced(OpenAIModelId model) {
    if (UNPRICED.contains(model)) {
      var ex = assertThrows(IllegalArgumentException.class, () -> OpenAIPricing.pricing(model));
      assertEquals(
          "no price for model '"
              + model.id()
              + "'; OpenAI has published none, add it to a static pricing table",
          ex.getMessage());
    } else {
      assertEquals(
          LIST_PRICES.get(model).shortContext(), OpenAIPricing.pricing(model), model.name());
    }
  }

  @ParameterizedTest
  @EnumSource(OpenAIModelId.class)
  void theCalculatorChargesEachContextLengthAtItsRatesOrRefusesTheModel(OpenAIModelId model) {
    var calculator = OpenAIPricing.calculator();
    var shortUsage = reported(100_000, 30_000, 40_000, 10_000, 20_000);
    var longUsage = reported(1_000_000, 300_000, 400_000, 100_000, 200_000);

    if (UNPRICED.contains(model)) {
      assertThrows(IllegalArgumentException.class, () -> calculator.cost(model.id(), shortUsage));
      assertThrows(IllegalArgumentException.class, () -> calculator.cost(model.id(), longUsage));
      return;
    }
    var rates = LIST_PRICES.get(model);
    var longPrice = rates.longContext() != null ? rates.longContext() : rates.shortContext();
    assertEquals(
        rates.shortContext().cost(shortUsage),
        calculator.cost(model.id(), shortUsage),
        model.name());
    assertEquals(longPrice.cost(longUsage), calculator.cost(model.id(), longUsage), model.name());
  }

  @Test
  void thePromptOfTwoHundredSeventyTwoThousandTokensIsShortAndOneMoreIsLong() {
    var calculator = OpenAIPricing.calculator();

    assertEquals(
        CostEstimate.ofMicroUsd(1_360_000L),
        calculator.cost("gpt-5.5", reported(272_000, 0, 0, 0, 0)));
    assertEquals(
        CostEstimate.ofMicroUsd(2_720_010L),
        calculator.cost("gpt-5.5", reported(272_001, 0, 0, 0, 0)));
  }

  @Test
  void theWholeRequestIsChargedAtTheLongRateNotOnlyTheTokensOverTheThreshold() {
    assertEquals(
        CostEstimate.ofMicroUsd(10_000_000L),
        OpenAIPricing.calculator().cost("gpt-5.5", reported(1_000_000, 0, 0, 0, 0)));
  }

  @Test
  void aPromptCountsItsCachedAndWrittenTokensTowardTheThreshold() {
    var usage = reported(300_000, 0, 200_000, 50_000, 0);

    assertEquals(
        CostEstimate.ofMicroUsd(50_000L * 10 + 200_000L * 1 + 50_000L * 125 / 10 + 0),
        OpenAIPricing.calculator().cost("gpt-5.6-sol", usage));
  }

  @Test
  void aModelWithoutALongContextPriceIsChargedItsOnePriceAtAnyLength() {
    assertEquals(
        CostEstimate.ofMicroUsd(2_000_000L),
        OpenAIPricing.calculator().cost("gpt-4.1", reported(1_000_000, 0, 0, 0, 0)));
  }

  @Test
  void reasoningTokensAreChargedOnceAtTheOutputRate() {
    var usage = reported(0, 1_000_000, 0, 0, 900_000);

    assertEquals(900_000, usage.reasoningTokens());
    assertEquals(
        CostEstimate.ofMicroUsd(50_000_000L),
        OpenAIPricing.calculator().cost("gpt-6-astra", usage));
  }

  @Test
  void cachedInputIsChargedOnceAtTheCachedRateNotAlsoAtTheInputRate() {
    var usage = reported(100_000, 0, 40_000, 0, 0);

    assertEquals(60_000, usage.inputTokens());
    assertEquals(
        CostEstimate.ofMicroUsd(60_000L * 10 + 40_000L),
        OpenAIPricing.calculator().cost("gpt-6-astra", usage));
  }

  @Test
  void cacheWritesAreChargedOnceAtTheWriteRateNotAlsoAtTheInputRate() {
    var usage = reported(100_000, 0, 0, 100_000, 0);

    assertEquals(0, usage.inputTokens());
    assertEquals(
        CostEstimate.ofMicroUsd(1_250_000L), OpenAIPricing.calculator().cost("gpt-6-astra", usage));
  }

  @Test
  void aTurnWithEveryTokenClassIsChargedEachTokenOnce() {
    var usage = reported(100_000, 30_000, 40_000, 10_000, 20_000);

    assertEquals(
        CostEstimate.ofMicroUsd(1_232_500L), OpenAIPricing.calculator().cost("gpt-5.6-sol", usage));
  }

  @ParameterizedTest
  @ValueSource(strings = {"gpt-5.5-20261101", "gpt-9", "claude-opus-5-5", " "})
  void theCalculatorRefusesAModelOutsideTheCatalogue(String modelId) {
    var calculator = OpenAIPricing.calculator();
    var usage = Usage.of(1_000, 1_000);

    var ex = assertThrows(IllegalArgumentException.class, () -> calculator.cost(modelId, usage));

    assertEquals(
        "no price for model '" + modelId + "'; add it to the pricing table", ex.getMessage());
  }

  @Test
  void nullArgumentsAreRejected() {
    var calculator = OpenAIPricing.calculator();

    assertThrows(NullPointerException.class, () -> OpenAIPricing.pricing(null));
    assertThrows(NullPointerException.class, () -> calculator.cost(null, Usage.of(1, 1)));
    assertThrows(NullPointerException.class, () -> calculator.cost("gpt-5.5", null));
  }
}
