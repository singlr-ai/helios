/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.regex.Pattern;

/**
 * The one definition of a placeholder: {@code [}, a label of upper-case ASCII words joined by
 * single underscores (at most 32 characters), {@code _}, a positive decimal without leading zeros
 * of one to nine digits, {@code ]}.
 */
final class PlaceholderGrammar {

  static final Pattern PLACEHOLDER =
      Pattern.compile("\\[(?![A-Z_]{34})[A-Z]++(?:_[A-Z]++)*+_[1-9][0-9]{0,8}+\\]");

  private PlaceholderGrammar() {}
}
