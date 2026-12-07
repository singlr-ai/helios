/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.schema;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a record component or bean accessor as accepting JSON {@code null} in the generated JSON
 * Schema.
 *
 * <p>The property's schema is emitted with a nullable type ({@code "type": ["string", "null"]}) and
 * the property stays in {@code required}, so every provider — including Gemini constrained decoding
 * and OpenAI strict mode — always emits the key with either a value of its type or {@code null}.
 *
 * <p>Cannot be applied to a primitive component or accessor ({@code int}, {@code boolean}, etc.):
 * use the boxed type instead, or {@link SchemaGenerator#generate(Class)} throws {@link
 * IllegalArgumentException}.
 *
 * <pre>{@code
 * record Metric(
 *     String label,
 *     String value,
 *     @Nullable String format
 * ) {}
 * // Generates: "format": {"type": ["string", "null"]}, "required": ["label", "value", "format"]
 * }</pre>
 */
@Target({ElementType.RECORD_COMPONENT, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface Nullable {}
