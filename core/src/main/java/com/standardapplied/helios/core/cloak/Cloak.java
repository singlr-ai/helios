/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.Model;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Keeps sensitive values out of what a model is sent, and puts them back in what it answers. {@link
 * #wrap(Model)} gives a model that replaces every value its {@link Detector}s find in a request
 * with a placeholder such as {@code [EMAIL_1]}, and replaces each placeholder in the answer with
 * its value again: in text, in thinking and in tool-call arguments, so a tool runs on real values
 * and the conversation is kept as its people wrote it.
 *
 * <ul>
 *   <li><b>What is cloaked.</b> The text of every {@link Message}, the system prompt included, and
 *       every string value in the arguments of its tool calls. Tool definitions, an output schema,
 *       map keys, numbers and a message's provider metadata are sent as they are.
 *   <li><b>Placeholders.</b> One value has one placeholder throughout a request, numbered per label
 *       by first appearance. The wrapped model keeps nothing between calls: a history that only
 *       grows is cloaked to the same text each time, which a provider's prompt cache and its signed
 *       reasoning need. Text that already looks like a placeholder is cloaked too, as {@code
 *       [LITERAL_n]}, so an answer never restores what the request did not issue.
 *   <li><b>A value found once is cloaked from there on.</b> Once any detector finds a value, every
 *       other place it stands, in that text and in every later one of the request, is cloaked too,
 *       where the value is at least four characters and not part of a longer word. Earlier texts
 *       are left as they were sent before, so a growing history keeps its prefix.
 *   <li><b>Failing closed.</b> A detector that throws, or an attachment under {@link
 *       AttachmentPolicy#REFUSE}, fails the call with a {@link CloakException} before anything is
 *       sent.
 *   <li><b>Structured output.</b> A cloaked value is a string: the provider checks the cloaked
 *       answer against the schema, and a rejected attempt is kept as the model wrote it. The
 *       restored answer is then parsed by the wrapped model's {@link Model#structured}, so a parsed
 *       value and a submit validator see real values.
 * </ul>
 *
 * <p>Detection decides what a provider sees: a value no detector finds is sent as it is. A cloak is
 * an aid to data minimisation, not a guarantee of anonymity.
 */
public final class Cloak {

  private final RequestCloak requests;
  private final Consumer<Map<String, Integer>> observer;

  private Cloak(Builder builder) {
    this.requests = new RequestCloak(builder.detectors, builder.attachmentPolicy);
    this.observer = builder.observer;
  }

  /**
   * Starts a builder with no detector, {@link AttachmentPolicy#REFUSE} and no observer.
   *
   * @return a new builder
   */
  public static Builder newBuilder() {
    return new Builder();
  }

  /**
   * A model that sends {@code model} each request cloaked and restores its answer. It shares
   * nothing between calls, so it may serve many sessions at once; closing it closes {@code model}.
   *
   * @param model the model to send cloaked requests to; non-null
   * @return the cloaking model, with {@code model}'s id, provider and limits
   * @throws NullPointerException if {@code model} is null
   */
  public Model wrap(Model model) {
    return new CloakedModel(
        Objects.requireNonNull(model, "model must not be null"), requests, observer);
  }

  /** Builds a {@link Cloak}. Not thread-safe. */
  public static final class Builder {
    private final List<Detector> detectors = new ArrayList<>();
    private AttachmentPolicy attachmentPolicy = AttachmentPolicy.REFUSE;
    private Consumer<Map<String, Integer>> observer = counts -> {};

    private Builder() {}

    /**
     * Adds a detector. Every text is shown to each detector, in the order added, and what they find
     * is cloaked together.
     *
     * @param detector the detector to add; non-null
     * @return this builder
     * @throws NullPointerException if {@code detector} is null
     */
    public Builder withDetector(Detector detector) {
      detectors.add(Objects.requireNonNull(detector, "detector must not be null"));
      return this;
    }

    /**
     * Sets what happens to a message that carries an inline file or a file reference. {@link
     * AttachmentPolicy#REFUSE} by default.
     *
     * @param attachmentPolicy the policy; non-null
     * @return this builder
     * @throws NullPointerException if {@code attachmentPolicy} is null
     */
    public Builder withAttachmentPolicy(AttachmentPolicy attachmentPolicy) {
      this.attachmentPolicy =
          Objects.requireNonNull(attachmentPolicy, "attachmentPolicy must not be null");
      return this;
    }

    /**
     * Sets the observer told, for each request and before it is sent, how many distinct values it
     * cloaked per label: an audit record that holds no value. It runs on the calling thread, and
     * what it throws fails the call before anything is sent. None by default.
     *
     * @param observer receives the counts by label, in order of first appearance; non-null
     * @return this builder
     * @throws NullPointerException if {@code observer} is null
     */
    public Builder withObserver(Consumer<Map<String, Integer>> observer) {
      this.observer = Objects.requireNonNull(observer, "observer must not be null");
      return this;
    }

    /**
     * Builds the cloak.
     *
     * @return the cloak
     * @throws IllegalStateException if no detector was added
     */
    public Cloak build() {
      if (detectors.isEmpty()) {
        throw new IllegalStateException("A cloak needs at least one detector");
      }
      return new Cloak(this);
    }
  }
}
