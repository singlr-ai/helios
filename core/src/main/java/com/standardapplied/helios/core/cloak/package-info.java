/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

/**
 * Reversible cloaking of sensitive values in what a model is sent: a {@link
 * com.standardapplied.helios.core.cloak.Detector} finds the values, a {@link
 * com.standardapplied.helios.core.cloak.Cloak} wraps a model so each value leaves as a placeholder
 * and comes back as itself.
 */
package com.standardapplied.helios.core.cloak;
