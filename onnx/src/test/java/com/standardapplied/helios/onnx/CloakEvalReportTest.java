/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.standardapplied.helios.onnx.CloakScorer.DocumentScore;
import com.standardapplied.helios.onnx.CloakScorer.Outcome;
import com.standardapplied.helios.onnx.CloakScorer.SpanResult;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class CloakEvalReportTest {

  private static DocumentScore document(
      String id, String difficulty, int overCloaked, int nonGold, SpanResult... spans) {
    var parsed =
        CloakEvalParser.parse(
            "t.txt",
            "# id: %s | kind: k | language: en | difficulty: %s\nx".formatted(id, difficulty));
    return new DocumentScore(parsed, List.of(spans), overCloaked, nonGold);
  }

  private static SpanResult span(String id, String label, String value, Outcome outcome) {
    return new SpanResult(id, label, value, outcome);
  }

  private static LinkedHashMap<String, List<DocumentScore>> results() {
    var results = new LinkedHashMap<String, List<DocumentScore>>();
    results.put(
        "cfg",
        List.of(
            document(
                "a",
                "easy",
                1,
                10,
                span("a", "PERSON", "Ann", Outcome.CLOAKED),
                span("a", "PERSON", "Bo|b", Outcome.LEAKED)),
            document(
                "b",
                "hard",
                3,
                30,
                span("b", "EMAIL", "x@y.io", Outcome.PARTLY),
                span("b", "PERSON", "Bo|b", Outcome.LEAKED))));
    return results;
  }

  @Test
  void summaryHasOneRowPerConfiguration() {
    assertEquals(
        """
        | configuration | gold | cloaked % | partly % | leaked % | over-cloaked % |
        |---|---|---|---|---|---|
        | cfg | 4 | 25.0 | 25.0 | 50.0 | 10.0 |
        """,
        CloakEvalReport.summary(results()));
  }

  @Test
  void reportBreaksDownByLabelDifficultyLengthAndMostLeaked() {
    assertEquals(
        """
        # Cloak evaluation: demo

        | configuration | gold | cloaked % | partly % | leaked % | over-cloaked % |
        |---|---|---|---|---|---|
        | cfg | 4 | 25.0 | 25.0 | 50.0 | 10.0 |

        ## cfg

        | label | gold | cloaked % | partly % | leaked % |
        |---|---|---|---|---|
        | EMAIL | 1 | 0.0 | 100.0 | 0.0 |
        | PERSON | 3 | 33.3 | 0.0 | 66.7 |
        | **all** | 4 | 25.0 | 25.0 | 50.0 |

        | difficulty | documents | gold | cloaked % | partly % | leaked % | over-cloaked % |
        |---|---|---|---|---|---|---|
        | easy | 1 | 2 | 50.0 | 0.0 | 50.0 | 10.0 |
        | hard | 1 | 2 | 0.0 | 50.0 | 50.0 | 10.0 |

        | length | documents | gold | cloaked % | partly % | leaked % | over-cloaked % |
        |---|---|---|---|---|---|---|
        | short | 2 | 4 | 25.0 | 25.0 | 50.0 | 10.0 |

        Most-leaked gold values:

        | count | label | value | documents |
        |---|---|---|---|
        | 2 | PERSON | Bo\\|b | a, b |

        """,
        CloakEvalReport.render("demo", results()));
  }

  @Test
  void aGroupWithNoGoldShowsDashes() {
    var results = new LinkedHashMap<String, List<DocumentScore>>();
    results.put("none", List.of(document("a", "easy", 0, 0)));

    assertEquals(
        """
        | configuration | gold | cloaked % | partly % | leaked % | over-cloaked % |
        |---|---|---|---|---|---|
        | none | 0 | - | - | - | - |
        """,
        CloakEvalReport.summary(results));
  }
}
