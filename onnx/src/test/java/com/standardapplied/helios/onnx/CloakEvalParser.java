/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import com.standardapplied.helios.onnx.CloakEvalDocument.GoldSpan;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads an evaluation document: a header line, then a body whose sensitive values are marked {@code
 * [[LABEL|value]]}. Anything malformed throws with the file name and line.
 */
final class CloakEvalParser {

  static final Set<String> LABELS =
      Set.of(
          "PERSON",
          "ORGANIZATION",
          "ADDRESS",
          "DATE",
          "PHONE",
          "EMAIL",
          "URL",
          "IP_ADDRESS",
          "SSN",
          "MEDICAL_RECORD_NUMBER",
          "HEALTH_PLAN_ID",
          "ACCOUNT_NUMBER",
          "ROUTING_NUMBER",
          "PAYMENT_CARD",
          "TAX_ID",
          "LICENSE_NUMBER",
          "CASE_NUMBER",
          "DEVICE_ID",
          "SECRET");

  private static final List<String> HEADER_KEYS = List.of("id", "kind", "language", "difficulty");
  private static final Pattern MARKER = Pattern.compile("\\[\\[([A-Z_]++)\\|([^\\[\\]|]++)\\]\\]");
  private static final Pattern SYNTAX = Pattern.compile("\\[\\[|\\]\\]|\\|");

  private CloakEvalParser() {}

  static CloakEvalDocument parse(Path file) {
    try {
      return parse(file.getFileName().toString(), Files.readString(file));
    } catch (IOException e) {
      throw new IllegalStateException("Cannot read " + file, e);
    }
  }

  static CloakEvalDocument parse(String name, String content) {
    var lines = content.lines().toList();
    if (lines.isEmpty()) {
      throw fail(name, 1, "the file is empty");
    }
    var header = header(name, lines.getFirst());
    var text = new StringBuilder();
    var spans = new ArrayList<GoldSpan>();
    for (var number = 2; number <= lines.size(); number++) {
      if (number > 2) {
        text.append('\n');
      }
      body(name, number, lines.get(number - 1), text, spans);
    }
    return new CloakEvalDocument(
        header.get("id"),
        header.get("kind"),
        header.get("language"),
        header.get("difficulty"),
        text.toString(),
        List.copyOf(spans));
  }

  private static LinkedHashMap<String, String> header(String name, String line) {
    if (!line.startsWith("# ")) {
      throw fail(name, 1, "the header must start with '# '");
    }
    var fields = new LinkedHashMap<String, String>();
    for (var part : line.substring(2).split(" \\| ", -1)) {
      var colon = part.indexOf(": ");
      if (colon < 0 || part.length() == colon + 2) {
        throw fail(name, 1, "header field is not 'key: value': " + part);
      }
      fields.put(part.substring(0, colon), part.substring(colon + 2).strip());
    }
    if (fields.size() != HEADER_KEYS.size() || !fields.keySet().containsAll(HEADER_KEYS)) {
      throw fail(name, 1, "header fields must be " + HEADER_KEYS + " but are " + fields.keySet());
    }
    return fields;
  }

  private static void body(
      String name, int number, String line, StringBuilder text, List<GoldSpan> spans) {
    var matcher = MARKER.matcher(line);
    var last = 0;
    while (matcher.find()) {
      text.append(plain(name, number, line.substring(last, matcher.start())));
      var label = matcher.group(1);
      if (!LABELS.contains(label)) {
        throw fail(name, number, "unknown label " + label);
      }
      spans.add(new GoldSpan(label, text.length(), text.length() + matcher.group(2).length()));
      text.append(matcher.group(2));
      last = matcher.end();
    }
    text.append(plain(name, number, line.substring(last)));
  }

  private static String plain(String name, int number, String outside) {
    var syntax = SYNTAX.matcher(outside);
    if (syntax.find()) {
      throw fail(
          name,
          number,
          "malformed, nested or unterminated marker near '%s'"
              .formatted(outside.substring(Math.max(0, syntax.start() - 10))));
    }
    return outside;
  }

  private static IllegalArgumentException fail(String name, int number, String problem) {
    return new IllegalArgumentException("%s line %d: %s".formatted(name, number, problem));
  }
}
