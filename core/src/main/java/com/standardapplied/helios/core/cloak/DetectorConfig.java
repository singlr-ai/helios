/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import com.standardapplied.helios.core.common.Strings;
import com.standardapplied.helios.core.embedding.EmbeddingConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Provider-agnostic configuration for a model-backed detector: what to look for and where the model
 * is cached. A detection's label is the caller's label upper-cased with spaces turned into
 * underscores, so {@code "medical record number"} is reported as {@code MEDICAL_RECORD_NUMBER}.
 *
 * @param workingDirectory local directory for model cache
 * @param labels what to look for, in the caller's words, such as {@code "person"}
 * @param threshold the confidence a span needs to be reported, above 0 and below 1
 * @param descriptions a hint in words for some of the labels, by label, in label order; a label
 *     without one is not listed
 */
public record DetectorConfig(
    String workingDirectory,
    List<String> labels,
    double threshold,
    Map<String, String> descriptions) {

  /** The confidence a span needs when {@link Builder#withThreshold(double)} is not called. */
  public static final double DEFAULT_THRESHOLD = 0.5;

  /** The most characters a label's description may have. */
  public static final int MAX_DESCRIPTION_LENGTH = 200;

  private static final Pattern LABEL = Pattern.compile("[A-Za-z]++(?: [A-Za-z]++)*+");

  /**
   * Returns a builder starting from the default working directory of {@link EmbeddingConfig} and
   * the default threshold {@value #DEFAULT_THRESHOLD}.
   *
   * @return a new builder
   */
  public static Builder newBuilder() {
    return new Builder();
  }

  /** Builds a {@link DetectorConfig}; not thread-safe, so confine one builder to a thread. */
  public static class Builder {
    private String workingDirectory = EmbeddingConfig.defaults().workingDirectory();
    private List<String> labels = List.of();
    private Map<String, String> descriptions = Map.of();
    private double threshold = DEFAULT_THRESHOLD;

    private Builder() {}

    /**
     * Sets the local directory a provider downloads and caches model files in. Defaults to the
     * directory {@link EmbeddingConfig} caches in. Validated by {@link #build()}.
     *
     * @param workingDirectory the cache directory path; must not be {@code null} or blank
     * @return this builder
     */
    public Builder withWorkingDirectory(String workingDirectory) {
      this.workingDirectory = workingDirectory;
      return this;
    }

    /**
     * Sets what to look for. Required. Validated by {@link #build()}.
     *
     * @param labels one or more labels, each words of ASCII letters separated by single spaces,
     *     such as {@code "medical record number"}, at most {@value Detection#MAX_LABEL_LENGTH}
     *     characters, and no two the same apart from case
     * @return this builder
     */
    public Builder withLabels(List<String> labels) {
      this.labels = List.copyOf(labels);
      this.descriptions = Map.of();
      return this;
    }

    /**
     * Adds one more label after those already set, with a description that hints the model what the
     * label means, such as {@code "an organisation or person that signs the agreement"} for {@code
     * "party"}. A description is a hint, not a guarantee: what it changes depends on the text.
     * Labels keep the order they were set in, and {@link #withLabels(List)} replaces every label
     * and description set before it. Validated by {@link #build()}.
     *
     * @param label a label, under the rules of {@link #withLabels(List)}
     * @param description not blank, without a line break or other control character, at most
     *     {@value #MAX_DESCRIPTION_LENGTH} characters
     * @return this builder
     */
    public Builder withLabel(String label, String description) {
      var more = new ArrayList<>(labels);
      more.add(label);
      var described = new LinkedHashMap<>(descriptions);
      described.put(label, description);
      this.labels = List.copyOf(more);
      this.descriptions = described;
      return this;
    }

    /**
     * Sets the confidence a span needs to be reported. Defaults to {@value #DEFAULT_THRESHOLD}.
     * Validated by {@link #build()}.
     *
     * @param threshold above 0 and below 1
     * @return this builder
     */
    public Builder withThreshold(double threshold) {
      this.threshold = threshold;
      return this;
    }

    /**
     * Builds the configuration.
     *
     * @return a new configuration holding this builder's settings
     * @throws IllegalArgumentException if the working directory is {@code null} or blank, no label
     *     was set, a label is not words of ASCII letters separated by single spaces within {@value
     *     Detection#MAX_LABEL_LENGTH} characters, two labels are the same apart from case, or the
     *     threshold is not above 0 and below 1, or a description is blank, has a line break or
     *     control character, or is longer than {@value #MAX_DESCRIPTION_LENGTH} characters
     */
    public DetectorConfig build() {
      if (Strings.isBlank(workingDirectory)) {
        throw new IllegalArgumentException("Working directory must not be blank");
      }
      requireValidLabels();
      requireValidDescriptions();
      if (!(threshold > 0 && threshold < 1)) {
        throw new IllegalArgumentException("Threshold must be above 0 and below 1: " + threshold);
      }
      return new DetectorConfig(workingDirectory, labels, threshold, describedInLabelOrder());
    }

    private Map<String, String> describedInLabelOrder() {
      var ordered = new LinkedHashMap<String, String>();
      labels.stream()
          .filter(descriptions::containsKey)
          .forEach(label -> ordered.put(label, descriptions.get(label)));
      return Collections.unmodifiableMap(ordered);
    }

    private void requireValidDescriptions() {
      descriptions.forEach(
          (label, description) -> {
            if (Strings.isBlank(description)
                || description.length() > MAX_DESCRIPTION_LENGTH
                || description.chars().anyMatch(Builder::isLineBreakOrControl)) {
              throw new IllegalArgumentException(
                  "A description is not blank, has no line break or control character, and is at most %d characters: %s"
                      .formatted(MAX_DESCRIPTION_LENGTH, label));
            }
          });
    }

    private static boolean isLineBreakOrControl(int character) {
      var type = Character.getType(character);
      return Character.isISOControl(character)
          || type == Character.LINE_SEPARATOR
          || type == Character.PARAGRAPH_SEPARATOR;
    }

    private void requireValidLabels() {
      if (labels.isEmpty()) {
        throw new IllegalArgumentException("At least one label is required");
      }
      var seen = new HashSet<String>();
      for (var label : labels) {
        if (label.length() > Detection.MAX_LABEL_LENGTH || !LABEL.matcher(label).matches()) {
          throw new IllegalArgumentException(
              "A label is words of ASCII letters separated by single spaces, at most %d characters: %s"
                  .formatted(Detection.MAX_LABEL_LENGTH, label));
        }
        if (!seen.add(label.toLowerCase(Locale.ROOT))) {
          throw new IllegalArgumentException("Duplicate label: " + label);
        }
      }
    }
  }
}
