/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import com.standardapplied.helios.core.common.SecretRegistry;
import java.util.List;
import java.util.Objects;

/**
 * Detects the values of a {@link SecretRegistry} as {@value #LABEL}, so a {@link Cloak} keeps a
 * registered secret out of everything the model is sent, a user message and the system prompt
 * included. Each scan reads the registry as it then stands: a secret is detected from its
 * registration on.
 */
public final class SecretDetector implements Detector {

  /** The label of every registered secret. */
  public static final String LABEL = "SECRET";

  private final SecretRegistry secrets;

  /**
   * Creates a detector of the secrets {@code secrets} holds whenever a text is scanned.
   *
   * @param secrets the registry to read; non-null
   * @throws NullPointerException if {@code secrets} is null
   */
  public SecretDetector(SecretRegistry secrets) {
    this.secrets = Objects.requireNonNull(secrets, "secrets must not be null");
  }

  @Override
  public List<Detection> detect(String text) {
    return secrets.redactor().occurrences(text).stream()
        .map(occurrence -> new Detection(occurrence.start(), occurrence.end(), LABEL))
        .toList();
  }
}
