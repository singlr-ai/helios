/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class DetectorProviderTest {

  @Test
  void aModelNoProviderSupportsIsRefusedByName() {
    var config = DetectorConfig.newBuilder().withLabels(List.of("person")).build();

    var error =
        assertThrows(
            IllegalArgumentException.class, () -> DetectorProvider.resolve("acme/tiny", config));

    assertEquals("No detector provider found for model: acme/tiny", error.getMessage());
  }

  @Test
  void theProvidersListIsEmptyWhenNoModuleProvidesOne() {
    assertEquals(List.of(), DetectorProvider.providers());
  }
}
