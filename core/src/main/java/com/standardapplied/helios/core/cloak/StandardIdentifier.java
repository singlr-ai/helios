/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import java.util.List;
import java.util.function.Predicate;

/**
 * The identifiers {@link PatternDetector} recognises by the cue phrase before them, because their
 * own shape says nothing: a medical record number, a case number or a password looks like any other
 * token. Each is labelled with the constant's name.
 *
 * <p>A cue is matched case-insensitively at the start of a word, or after {@code _}, {@code .} or
 * {@code -} as in {@code client_secret=}. Up to three filler words ({@code no}, {@code number},
 * {@code num}, {@code id}, {@code is}, {@code of}, {@code report}, {@code ref}, {@code reference},
 * {@code code}) and up to four separators (white space, {@code :}, {@code #}, {@code .}, {@code =},
 * {@code -} or a quote) may stand between the cue and the identifier. Only the identifier is
 * detected, never the cue. Unless a constant says otherwise the identifier is 4 to 30 letters and
 * digits, joined by single {@code -}, {@code /}, {@code .} or {@code :}, or by one space between
 * digits, and contains at least one digit; it must not be glued to a longer run of letters or
 * digits. The scan takes time linear in the text.
 */
public enum StandardIdentifier {

  /** A medical record number, after {@code MRN}, medical record, patient ID, chart and similar. */
  MEDICAL_RECORD_NUMBER(
      "mrn", "medical record", "patient id", "chart", "encounter", "visit", "accession"),

  /** A health plan identifier, after member, subscriber, policy, group, beneficiary or MBI. */
  HEALTH_PLAN_ID(
      "member",
      "subscriber",
      "policy",
      "group",
      "beneficiary",
      "plan id",
      "insurance id",
      "medicare id",
      "medicaid id",
      "mbi"),

  /** A case, docket, claim or matter number, after case, docket, claim, CLM, file and similar. */
  CASE_NUMBER(
      "case",
      "docket",
      "claim",
      "clm",
      "matter",
      "file",
      "cause",
      "civil action",
      "index",
      "incident",
      "authorization",
      "auth",
      "reference",
      "ref"),

  /**
   * A professional, driver or passport licence number, after licence, NPI, DEA, bar and similar.
   */
  LICENSE_NUMBER(
      "license",
      "licence",
      "npi",
      "dea",
      "bar",
      "commission",
      "certificate",
      "passport",
      "dl",
      "registration"),

  /** A bank or customer account number, after account, acct or IBAN. */
  ACCOUNT_NUMBER("account", "acct", "iban"),

  /** A taxpayer identification number, after EIN, TIN, tax ID or VAT. */
  TAX_ID("ein", "tin", "tax id", "vat"),

  /** A device or vehicle identifier, after serial, S/N, VIN, plate, IMEI, device ID or lot. */
  DEVICE_ID("serial", "s/n", "vin", "plate", "imei", "device id", "lot"),

  /**
   * A password, API key or token, after password, passwd, pwd, API key, token, secret or bearer. It
   * is 6 to 80 characters without white space, needs no digit and stops before closing quotes,
   * brackets and trailing punctuation.
   */
  SECRET(
      CuedIdentifier.SECRET_TOKEN,
      text -> true,
      "password",
      "passwd",
      "pwd",
      "api key",
      "apikey",
      "token",
      "secret",
      "bearer");

  final List<String> cues;
  final String token;
  final Predicate<String> accepts;

  StandardIdentifier(String... cues) {
    this(CuedIdentifier.IDENTIFIER, CuedIdentifier::hasDigit, cues);
  }

  StandardIdentifier(String token, Predicate<String> accepts, String... cues) {
    this.cues = List.of(cues);
    this.token = token;
    this.accepts = accepts;
  }
}
