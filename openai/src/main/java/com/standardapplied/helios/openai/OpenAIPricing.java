/*
 * Copyright (c) 2026 Standard Applied Intelligence Labs
 * SPDX-License-Identifier: MIT
 */

package com.standardapplied.helios.openai;

import com.standardapplied.helios.core.common.CostCalculator;
import com.standardapplied.helios.core.common.CostCalculator.Pricing;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;

/**
 * OpenAI's published list prices for the models in {@link OpenAIModelId}, as a ready-made {@link
 * CostCalculator}. Wire it with {@code
 * SessionOptions.Builder.withCostCalculator(OpenAIPricing.calculator())} so {@code
 * ResultMessage.cost()} and {@code SessionLimits.maxBudgetMicroUsd} work without a hand-maintained
 * rate table.
 *
 * <p>Rates are the Standard processing prices of OpenAI's pricing page. The Batch, Flex, Fast and
 * Ultrafast tiers, regional and FedRAMP uplifts, Azure OpenAI and per-call tool fees differ or are
 * not included; build a {@link CostCalculator#staticTable(java.util.Map)} for those. Prices change
 * without a Helios release; compare {@link #AS_OF} against the pricing page before trusting the
 * numbers for billing.
 *
 * <p>Short context is a request whose prompt ({@code Usage.promptTokens()}, input, cache writes and
 * cache reads together) is at most 272,000 tokens; the models that list a long-context price charge
 * a longer request at it. The page does not say whether the long rate applies to the whole request
 * or only to the tokens above the threshold. The whole-request reading is used, as {@code
 * AnthropicPricing} prices a long Claude Haiku 5.5 prompt, because it errs high. A model with no
 * long-context price is charged its one price at any length.
 *
 * <p>OpenAI reports reasoning tokens inside the output tokens, and the OpenAI provider reports
 * cached tokens apart from, not inside, the input tokens, so reasoning is charged once at the
 * output rate and cached input once at the cached rate. Cache writes are reported on gpt-5.6 and
 * later only; they are priced at the page's 30-minute-retention rate, the retention Helios's
 * requests get because it sets none. The page's 12-hour-retention write rate, twice that, is never
 * requested. Models before gpt-5.6 report no cache writes and have no write price.
 *
 * <p>{@code gpt-5.6}, {@code gpt-4.1-nano} and {@code o4-mini} have no published price: pricing
 * them, like an id outside the catalogue, throws. A dated snapshot id is outside the catalogue.
 */
public final class OpenAIPricing {

  /** The date these rates were last checked against OpenAI's pricing page. */
  public static final LocalDate AS_OF = LocalDate.of(2026, 12, 2);

  private static final long SHORT_CONTEXT_LIMIT = 272_000L;

  private record Rates(Pricing shortContext, Pricing longContext) {}

  private static final Map<OpenAIModelId, Rates> RATES =
      Map.ofEntries(
          both(
              OpenAIModelId.GPT_6_ASTRA,
              pricing(10_000_000L, 1_000_000L, 50_000_000L, 12_500_000L),
              pricing(20_000_000L, 2_000_000L, 75_000_000L, 25_000_000L)),
          both(
              OpenAIModelId.GPT_6_1_SOL,
              pricing(2_000_000L, 100_000L, 10_000_000L, 2_500_000L),
              pricing(4_000_000L, 200_000L, 15_000_000L, 5_000_000L)),
          both(
              OpenAIModelId.GPT_6_1_TERRA,
              pricing(1_000_000L, 50_000L, 5_000_000L, 1_250_000L),
              pricing(2_000_000L, 100_000L, 7_500_000L, 2_500_000L)),
          both(
              OpenAIModelId.GPT_6_SOL,
              pricing(2_000_000L, 200_000L, 10_000_000L, 2_500_000L),
              pricing(4_000_000L, 400_000L, 15_000_000L, 5_000_000L)),
          both(
              OpenAIModelId.GPT_6_LUNA,
              pricing(100_000L, 10_000L, 500_000L, 125_000L),
              pricing(200_000L, 20_000L, 750_000L, 250_000L)),
          both(
              OpenAIModelId.GPT_5_6_SOL,
              pricing(5_000_000L, 500_000L, 30_000_000L, 6_250_000L),
              pricing(10_000_000L, 1_000_000L, 45_000_000L, 12_500_000L)),
          both(
              OpenAIModelId.GPT_5_6_TERRA,
              pricing(2_000_000L, 200_000L, 12_000_000L, 2_500_000L),
              pricing(4_000_000L, 400_000L, 18_000_000L, 5_000_000L)),
          both(
              OpenAIModelId.GPT_5_6_LUNA,
              pricing(200_000L, 20_000L, 1_200_000L, 250_000L),
              pricing(400_000L, 40_000L, 1_800_000L, 500_000L)),
          both(
              OpenAIModelId.GPT_5_5,
              pricing(5_000_000L, 500_000L, 30_000_000L, 0L),
              pricing(10_000_000L, 1_000_000L, 45_000_000L, 0L)),
          both(
              OpenAIModelId.GPT_5_4,
              pricing(2_500_000L, 250_000L, 15_000_000L, 0L),
              pricing(5_000_000L, 500_000L, 22_500_000L, 0L)),
          single(OpenAIModelId.GPT_5_4_MINI, pricing(750_000L, 75_000L, 4_500_000L, 0L)),
          single(OpenAIModelId.GPT_5_4_NANO, pricing(200_000L, 20_000L, 1_250_000L, 0L)),
          single(OpenAIModelId.GPT_4_1, pricing(2_000_000L, 500_000L, 8_000_000L, 0L)),
          single(OpenAIModelId.GPT_4_1_MINI, pricing(400_000L, 100_000L, 1_600_000L, 0L)),
          single(OpenAIModelId.GPT_4O, pricing(2_500_000L, 1_250_000L, 10_000_000L, 0L)),
          single(OpenAIModelId.GPT_4O_MINI, pricing(150_000L, 75_000L, 600_000L, 0L)),
          single(OpenAIModelId.O3, pricing(2_000_000L, 500_000L, 8_000_000L, 0L)));

  private OpenAIPricing() {}

  /**
   * A calculator pricing every catalogued model that has a published price at list price, a request
   * over 272,000 prompt tokens at the long-context rates where the model has them. A model id
   * outside the catalogue, or without a published price, throws, matching {@link
   * CostCalculator#staticTable(java.util.Map)}: an unknown rate is a configuration gap, never a
   * price of zero.
   *
   * @return a calculator whose {@code cost} throws {@link IllegalArgumentException} for an id
   *     {@link OpenAIModelId#fromId} does not resolve and for a model without a published price
   */
  public static CostCalculator calculator() {
    return (modelId, usage) -> {
      Objects.requireNonNull(modelId, "modelId must not be null");
      Objects.requireNonNull(usage, "usage must not be null");
      var model = OpenAIModelId.fromId(modelId);
      if (model == null) {
        throw new IllegalArgumentException(
            "no price for model '" + modelId + "'; add it to the pricing table");
      }
      var rates = rates(model);
      var longContext = usage.promptTokens() > SHORT_CONTEXT_LIMIT;
      return (longContext ? rates.longContext() : rates.shortContext()).cost(usage);
    };
  }

  /**
   * The list price of one model for a request of at most 272,000 prompt tokens; {@link #calculator}
   * prices a longer one at the model's long-context rates.
   *
   * @param model the model to price; non-null
   * @return the per-million-token rates in micro-USD
   * @throws NullPointerException if {@code model} is null
   * @throws IllegalArgumentException if OpenAI has published no price for {@code model}
   */
  public static Pricing pricing(OpenAIModelId model) {
    return rates(model).shortContext();
  }

  private static Rates rates(OpenAIModelId model) {
    Objects.requireNonNull(model, "model must not be null");
    var rates = RATES.get(model);
    if (rates == null) {
      throw new IllegalArgumentException(
          "no price for model '"
              + model.id()
              + "'; OpenAI has published none, add it to a static pricing table");
    }
    return rates;
  }

  private static Map.Entry<OpenAIModelId, Rates> both(
      OpenAIModelId model, Pricing shortContext, Pricing longContext) {
    return Map.entry(model, new Rates(shortContext, longContext));
  }

  private static Map.Entry<OpenAIModelId, Rates> single(OpenAIModelId model, Pricing price) {
    return Map.entry(model, new Rates(price, price));
  }

  private static Pricing pricing(long input, long cachedInput, long output, long cacheWrite) {
    return Pricing.newBuilder()
        .withInputMicroUsdPerMillion(input)
        .withOutputMicroUsdPerMillion(output)
        .withCacheWriteMicroUsdPerMillion(cacheWrite)
        .withCacheReadMicroUsdPerMillion(cachedInput)
        .build();
  }
}
