/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.onnx.CloakEvalDocument.GoldSpan;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CloakEvalParserTest {

  private static final String HEADER =
      "# id: d-1 | kind: email | language: en | difficulty: easy\n";

  private static String failure(String content) {
    return assertThrows(
            IllegalArgumentException.class, () -> CloakEvalParser.parse("f.txt", content))
        .getMessage();
  }

  @Test
  void readsHeaderPlainTextAndSpans() {
    var document =
        CloakEvalParser.parse(
            "f.txt", HEADER + "Hi [[PERSON|Ann Lee]],\nmail [[EMAIL|a@b.io]] now.\n");

    assertEquals("d-1", document.id());
    assertEquals("email", document.kind());
    assertEquals("en", document.language());
    assertEquals("easy", document.difficulty());
    assertEquals("Hi Ann Lee,\nmail a@b.io now.", document.text());
    assertEquals(
        List.of(new GoldSpan("PERSON", 3, 10), new GoldSpan("EMAIL", 17, 23)), document.spans());
    assertEquals("a@b.io", document.value(document.spans().get(1)));
  }

  @Test
  void countsUtf16UnitsNotCodePoints() {
    var document = CloakEvalParser.parse("f.txt", HEADER + "😀 [[PERSON|Zoë]]");

    assertEquals(new GoldSpan("PERSON", 3, 6), document.spans().getFirst());
  }

  @Test
  void bandsByLineCount() {
    var body = "x\n".repeat(11);

    assertEquals("short", CloakEvalParser.parse("f.txt", HEADER + "a").lengthBand());
    assertEquals("medium", CloakEvalParser.parse("f.txt", HEADER + body).lengthBand());
    assertEquals("long", CloakEvalParser.parse("f.txt", HEADER + body.repeat(5)).lengthBand());
  }

  @Test
  void readsAFileFromTheSampleSet() throws Exception {
    var path = Path.of(getClass().getResource("/cloak-eval/sample/sample-001-email.txt").toURI());

    var document = CloakEvalParser.parse(path);

    assertEquals("sample-001", document.id());
    assertEquals(3, document.spans().size());
  }

  @Test
  void anUnreadableFileIsReported() {
    assertThrows(IllegalStateException.class, () -> CloakEvalParser.parse(Path.of("missing.txt")));
  }

  @Test
  void aBadHeaderNamesFileAndLine() {
    assertEquals("f.txt line 1: the header must start with '# '", failure("id: x\nbody"));
    assertEquals(
        "f.txt line 1: header field is not 'key: value': kind", failure("# id: x | kind\nbody"));
    assertEquals(
        "f.txt line 1: header fields must be [id, kind, language, difficulty] but are [id]",
        failure("# id: x\nbody"));
  }

  @Test
  void anEmptyFileIsRejected() {
    assertEquals("f.txt line 1: the file is empty", failure(""));
  }

  @Test
  void anUnknownLabelNamesItsLine() {
    assertEquals("f.txt line 3: unknown label NAME", failure(HEADER + "ok\n[[NAME|Ann]]"));
  }

  @Test
  void unterminatedNestedAndStrayMarkupAreRejectedWithTheirLine() {
    assertEquals(
        "f.txt line 2: malformed, nested or unterminated marker near 'a [[PERSON|Ann'",
        failure(HEADER + "a [[PERSON|Ann"));
    assertEquals(
        "f.txt line 2: malformed, nested or unterminated marker near '[[PERSON|x '",
        failure(HEADER + "[[PERSON|x [[EMAIL|a@b.io]]]]"));
    assertEquals(
        "f.txt line 2: malformed, nested or unterminated marker near 'a | b'",
        failure(HEADER + "a | b"));
    assertEquals(
        "f.txt line 2: malformed, nested or unterminated marker near 'oops]]'",
        failure(HEADER + "oops]]"));
  }
}
