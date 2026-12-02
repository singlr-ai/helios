/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

/**
 * Thrown when a request could not be cloaked, so it was not sent: a {@link Detector} failed, or a
 * message carried an attachment under {@link AttachmentPolicy#REFUSE}. Its message never holds text
 * of the request.
 */
public class CloakException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /**
   * Creates the failure of a request that was refused as it stood.
   *
   * @param message what could not be cloaked, without any text of the request
   */
  public CloakException(String message) {
    super(message);
  }

  /**
   * Creates the failure of a request whose scan failed.
   *
   * @param message what could not be cloaked, without any text of the request
   * @param cause what the detector threw
   */
  public CloakException(String message, Throwable cause) {
    super(message, cause);
  }
}
