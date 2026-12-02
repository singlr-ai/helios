/*
 * Copyright (c) 2026 Standard Applied Intelligence Labs
 * SPDX-License-Identifier: MIT
 */
package com.standardapplied.helios.session;

import com.standardapplied.helios.core.schema.StructuredOutputParseException;
import java.util.Objects;

/**
 * How a run that was asked for a typed answer ended, with the terminal {@link ResultMessage} kept
 * whatever the outcome, so a host can record the run id, usage and cost of every run, failed ones
 * included. Returned by {@link AgentSession#runStructured}.
 *
 * <p>Sealed: exactly one of the three subtypes below. Callers branch on it with a {@code switch}
 * pattern match.
 *
 * @param <T> the type the answer is parsed to
 */
public sealed interface StructuredResult<T>
    permits StructuredResult.Parsed, StructuredResult.Unparsed, StructuredResult.Ended {

  /**
   * The terminal result of the run, whether or not it produced a typed value.
   *
   * @return the non-null terminal; a {@link ResultMessage.Success} for {@link Parsed} and {@link
   *     Unparsed}, any other subtype for {@link Ended}
   */
  ResultMessage terminal();

  /**
   * The run succeeded and its answer parsed against the schema and passed the schema's submit
   * validator.
   *
   * @param terminal the run's terminal result
   * @param value the typed answer
   * @param <T> the type the answer is parsed to
   */
  record Parsed<T>(ResultMessage.Success terminal, T value) implements StructuredResult<T> {

    /**
     * Validates the result.
     *
     * @throws NullPointerException if {@code terminal} or {@code value} is null
     */
    public Parsed {
      Objects.requireNonNull(terminal, "terminal must not be null");
      Objects.requireNonNull(value, "value must not be null");
    }
  }

  /**
   * The run succeeded but its answer could not become a value: it did not parse, did not match the
   * schema, failed the schema's {@link com.standardapplied.helios.core.common.SubmitValidator} (a
   * {@link com.standardapplied.helios.core.schema.SubmitValidationException}), or was blank. The
   * failure's {@link StructuredOutputParseException#rawContent() rawContent} follows the session's
   * raw-output capture policy.
   *
   * @param terminal the run's terminal result, whose {@link ResultMessage.Success#result()} is the
   *     answer that failed
   * @param failure why the answer is not a value
   * @param <T> the type the answer was to be parsed to
   */
  record Unparsed<T>(ResultMessage.Success terminal, StructuredOutputParseException failure)
      implements StructuredResult<T> {

    /**
     * Validates the result.
     *
     * @throws NullPointerException if {@code terminal} or {@code failure} is null
     */
    public Unparsed {
      Objects.requireNonNull(terminal, "terminal must not be null");
      Objects.requireNonNull(failure, "failure must not be null");
    }
  }

  /**
   * The run ended without a {@link ResultMessage.Success}: a limit, a cancel, an error or a
   * refusal. There was no answer to parse.
   *
   * @param terminal the run's terminal result; any subtype but {@link ResultMessage.Success}
   * @param <T> the type the answer was to be parsed to
   */
  record Ended<T>(ResultMessage terminal) implements StructuredResult<T> {

    /**
     * Validates the result.
     *
     * @throws NullPointerException if {@code terminal} is null
     * @throws IllegalArgumentException if {@code terminal} is a {@link ResultMessage.Success}
     */
    public Ended {
      Objects.requireNonNull(terminal, "terminal must not be null");
      if (terminal instanceof ResultMessage.Success) {
        throw new IllegalArgumentException(
            "terminal must not be a Success; a successful run is Parsed or Unparsed");
      }
    }
  }
}
