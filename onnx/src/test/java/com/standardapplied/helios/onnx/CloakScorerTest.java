/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.cloak.Cloak;
import com.standardapplied.helios.core.cloak.Detection;
import com.standardapplied.helios.core.cloak.Detector;
import com.standardapplied.helios.core.cloak.PatternDetector;
import com.standardapplied.helios.onnx.CloakProbe.Cloaked;
import com.standardapplied.helios.onnx.CloakScorer.Outcome;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CloakScorerTest {

  private static final String HEADER = "# id: d | kind: k | language: en | difficulty: easy\n";

  private static Detector finds(String... values) {
    return text -> {
      var found = new ArrayList<Detection>();
      for (var value : values) {
        var at = text.indexOf(value);
        if (at >= 0) {
          found.add(new Detection(at, at + value.length(), "PERSON"));
        }
      }
      return found;
    };
  }

  private static CloakScorer.DocumentScore score(String marked, Detector detector) {
    var document = CloakEvalParser.parse("t.txt", HEADER + marked);
    var cloak = Cloak.newBuilder().withDetector(detector).build();
    return CloakScorer.score(document, CloakProbe.run(cloak, document.text()));
  }

  private static List<Outcome> outcomes(CloakScorer.DocumentScore score) {
    return score.spans().stream().map(CloakScorer.SpanResult::outcome).toList();
  }

  @Test
  void probeReportsWhatTheModelWasSentAndTheValueBehindEachPlaceholder() {
    var cloak = Cloak.newBuilder().withDetector(finds("Ann Lee", "Bo")).build();

    var cloaked = CloakProbe.run(cloak, "Ann Lee met Bo");

    assertEquals("[PERSON_1] met [PERSON_2]", cloaked.text());
    assertEquals(Map.of("[PERSON_1]", "Ann Lee", "[PERSON_2]", "Bo"), cloaked.values());
  }

  @Test
  void probeOfATextNothingMatchesHasNoPlaceholders() {
    var cloak = Cloak.newBuilder().withDetector(finds("zzz")).build();

    assertEquals(new Cloaked("plain", Map.of()), CloakProbe.run(cloak, "plain"));
  }

  @Test
  void aFullyCloakedSpanIsCloakedAndNothingIsOverCloaked() {
    var score = score("[[PERSON|Ann Lee]] wrote.", finds("Ann Lee"));

    assertEquals(List.of(Outcome.CLOAKED), outcomes(score));
    assertEquals(0, score.overCloaked());
    assertEquals(7, score.nonGold());
  }

  @Test
  void aSpanNoDetectorFoundIsLeaked() {
    var score = score("[[PERSON|Ann Lee]] wrote.", finds("zzz"));

    assertEquals(List.of(Outcome.LEAKED), outcomes(score));
    assertEquals(0, score.overCloaked());
  }

  @Test
  void aSpanOnlyPartlyCoveredIsPartly() {
    var score = score("[[PERSON|Ann Lee]] wrote.", finds("Ann"));

    assertEquals(List.of(Outcome.PARTLY), outcomes(score));
  }

  @Test
  void charactersCloakedOutsideEveryGoldSpanAreOverCloaking() {
    var score = score("[[PERSON|Ann]] met Bo.", finds("Ann", "Bo"));

    assertEquals(List.of(Outcome.CLOAKED), outcomes(score));
    assertEquals(2, score.overCloaked());
    assertEquals(8, score.nonGold());
  }

  @Test
  void adjacentPlaceholdersAlignExactlyWhenTheSplitIsAmbiguous() {
    var score = score("[[PERSON|Ann Lee]] [[PERSON|Bo]]", finds("Ann Lee", "Bo"));

    assertEquals(List.of(Outcome.CLOAKED, Outcome.CLOAKED), outcomes(score));
    assertEquals(0, score.overCloaked());
  }

  @Test
  void aValueFoundOnceIsCloakedEverywhereItStands() {
    var score = score("[[PERSON|Marta]] and later [[PERSON|Marta]]", finds("Marta"));

    assertEquals(List.of(Outcome.CLOAKED, Outcome.CLOAKED), outcomes(score));
  }

  @Test
  void aSpanReportsItsLabelValueAndDocument() {
    var result = score("[[EMAIL|a@b.io]]", finds("zzz")).spans().getFirst();

    assertEquals(new CloakScorer.SpanResult("d", "EMAIL", "a@b.io", Outcome.LEAKED), result);
  }

  @Test
  void textThatLooksLikeAPlaceholderStillAligns() {
    var score = score("[[PERSON|Ann]] wrote [EMAIL_1] and a@b.io", PatternDetector.standard());

    assertEquals(List.of(Outcome.LEAKED), outcomes(score));
    assertEquals(15, score.overCloaked());
  }

  @Test
  void aCloakedTextThatDoesNotMatchTheOriginalIsRejected() {
    var document = CloakEvalParser.parse("t.txt", HEADER + "Ann wrote.");

    var wrongText = new Cloaked("Bob wrote.", Map.of());
    var wrongValue = new Cloaked("[PERSON_1] wrote.", Map.of("[PERSON_1]", "Bob"));
    var wrongLength = new Cloaked("Ann wrote", Map.of());

    assertThrows(IllegalStateException.class, () -> CloakScorer.score(document, wrongText));
    assertThrows(IllegalStateException.class, () -> CloakScorer.score(document, wrongValue));
    assertThrows(IllegalStateException.class, () -> CloakScorer.score(document, wrongLength));
  }
}
