/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.common.SecretRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;

class SecretDetectorTest {

  private static final String KEY = "sk-test-0123456789abcdef";

  @Test
  void aRegisteredSecretIsDetectedAsSecretWhereverItStands() {
    var secrets = new SecretRegistry();
    secrets.register("API_KEY", KEY);

    var detections = new SecretDetector(secrets).detect(KEY + " then " + KEY);

    assertEquals(
        List.of(
            new Detection(0, KEY.length(), "SECRET"),
            new Detection(KEY.length() + 6, 2 * KEY.length() + 6, "SECRET")),
        detections);
  }

  @Test
  void aSecretRegisteredAfterTheDetectorWasBuiltIsDetected() {
    var secrets = new SecretRegistry();
    var detector = new SecretDetector(secrets);
    assertEquals(List.of(), detector.detect("uses " + KEY));

    secrets.register("API_KEY", KEY);

    assertEquals(
        List.of(new Detection(5, 5 + KEY.length(), "SECRET")), detector.detect("uses " + KEY));
  }

  @Test
  void theRegistryIsRequired() {
    var ex = assertThrows(NullPointerException.class, () -> new SecretDetector(null));
    assertEquals("secrets must not be null", ex.getMessage());
  }
}
