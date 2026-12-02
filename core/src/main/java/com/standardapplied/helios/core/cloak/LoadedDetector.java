/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

/**
 * A {@link Detector} that holds a loaded model and releases it when closed. Close it once no call
 * to {@link #detect(String)} is running; Helios does not enforce this.
 */
public interface LoadedDetector extends Detector, AutoCloseable {

  /** Releases the model this detector holds; a second call does nothing. */
  @Override
  void close();
}
