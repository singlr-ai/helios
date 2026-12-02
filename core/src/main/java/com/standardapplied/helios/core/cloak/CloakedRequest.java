/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import com.standardapplied.helios.core.model.Message;
import java.util.List;
import java.util.Map;

/**
 * The cloaked form of one request: the messages to send, the value behind each issued placeholder
 * in issue order, and the number of placeholders issued per label in first-issue order.
 *
 * @param messages the messages to send; unmodifiable
 * @param valuesByPlaceholder each issued placeholder and its value; unmodifiable
 * @param countsByLabel the distinct placeholders issued per label; unmodifiable
 */
record CloakedRequest(
    List<Message> messages,
    Map<String, String> valuesByPlaceholder,
    Map<String, Integer> countsByLabel) {}
