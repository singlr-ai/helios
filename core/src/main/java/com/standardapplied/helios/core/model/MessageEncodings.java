/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The encoded form of one conversation's messages, kept between model calls by whoever owns the
 * conversation, so a model encodes a message it sent before once rather than on every call. A model
 * reads it with {@link #encoded}: each position of its request holds the bytes it encoded from some
 * messages in some form, and those bytes are reused only while the messages at that position are
 * equal to the ones encoded and the form is equal too. A copy of the messages is kept for that
 * comparison, so a message changed in place after it was encoded is encoded again.
 *
 * <p>An owner keeps one instance per conversation and drops it with the conversation; it holds
 * about one encoded copy of the conversation. Calls are serialized, so it is safe to share, though
 * a conversation's calls normally come one at a time.
 */
public final class MessageEncodings {

  private final List<Slot> slots = new ArrayList<>();

  /** Encodings of a conversation not yet sent: nothing is kept. */
  public MessageEncodings() {}

  /**
   * The bytes at {@code position}, encoded from {@code source} in {@code form}: the ones kept there
   * when they were encoded from equal messages in an equal form, otherwise {@code encode}'s, which
   * are kept there in their place. The bytes are shared; neither the caller nor {@code encode} may
   * change them afterwards.
   *
   * @param position the position in the request, at most one past the last kept
   * @param source the messages the bytes are encoded from
   * @param form everything else the bytes depend on, compared with {@code equals}; a type of the
   *     model's own, so no other model's bytes are ever taken for its
   * @param encode encodes {@code source} in {@code form}; what it throws is thrown as itself, and
   *     nothing is kept
   * @return the bytes
   * @throws IllegalArgumentException if {@code position} is negative or skips a position
   */
  public synchronized byte[] encoded(
      int position, List<Message> source, Object form, Supplier<byte[]> encode) {
    Objects.requireNonNull(source, "source must not be null");
    Objects.requireNonNull(form, "form must not be null");
    if (position < 0 || position > slots.size()) {
      throw new IllegalArgumentException(
          "position " + position + " is not between 0 and " + slots.size());
    }
    if (position < slots.size() && slots.get(position).encodes(source, form)) {
      return slots.get(position).bytes();
    }
    var slot =
        new Slot(frozen(source), form, Objects.requireNonNull(encode.get(), "encoded bytes"));
    if (position == slots.size()) {
      slots.add(slot);
    } else {
      slots.set(position, slot);
    }
    return slot.bytes();
  }

  /**
   * Drops every position from {@code count} on, so what a shorter conversation no longer sends is
   * not kept.
   *
   * @param count how many positions to keep
   * @throws IllegalArgumentException if {@code count} is negative
   */
  public synchronized void retainFirst(int count) {
    if (count < 0) {
      throw new IllegalArgumentException("count must not be negative: " + count);
    }
    if (count < slots.size()) {
      slots.subList(count, slots.size()).clear();
    }
  }

  private static List<Message> frozen(List<Message> source) {
    var copies = new ArrayList<Message>(source.size());
    source.forEach(message -> copies.add(frozen(message)));
    return copies;
  }

  /**
   * {@code message} with a copy of each part that can change in place: its lists, its metadata and
   * its attachments' bytes. Strings and tool calls are immutable and shared.
   */
  private static Message frozen(Message message) {
    return new Message(
        message.role(),
        message.content(),
        message.toolCalls() == null ? null : new ArrayList<>(message.toolCalls()),
        message.toolCallId(),
        message.toolName(),
        message.metadata() == null ? null : new HashMap<>(message.metadata()),
        message.inlineFiles() == null ? null : frozenFiles(message.inlineFiles()),
        message.fileReferences());
  }

  private static List<InlineFile> frozenFiles(List<InlineFile> files) {
    var copies = new ArrayList<InlineFile>(files.size());
    files.forEach(
        file ->
            copies.add(file == null ? null : new InlineFile(file.data().clone(), file.mimeType())));
    return copies;
  }

  private record Slot(List<Message> source, Object form, byte[] bytes) {

    boolean encodes(List<Message> messages, Object otherForm) {
      return form.equals(otherForm) && source.equals(messages);
    }
  }
}
