/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

/**
 * What a {@link Cloak} does with a message that carries an inline file or a file reference, whose
 * content it cannot scan.
 */
public enum AttachmentPolicy {

  /** The request is not sent: it fails with a {@link CloakException}. The default. */
  REFUSE,

  /** The attachment is sent as it is, uncloaked; the message's text is still cloaked. */
  SEND_UNCLOAKED
}
