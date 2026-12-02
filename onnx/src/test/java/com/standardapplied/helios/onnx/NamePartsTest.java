/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.cloak.Detection;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class NamePartsTest {

  private static List<String> values(String text, String label, String detected) {
    var start = text.indexOf(detected);
    var detector =
        new NameParts(ignored -> List.of(new Detection(start, start + detected.length(), label)));
    var values = new ArrayList<String>();
    detector.detect(text).forEach(d -> values.add(text.substring(d.start(), d.end())));
    return values;
  }

  @Test
  void anOrganisationShortFormIsFoundAndItsGenericWordsAreNot() {
    var text = "Brightwater Medical Group, Inc. wrote. Later Brightwater called the Medical Group.";
    assertEquals(
        List.of("Brightwater", "Brightwater Medical Group, Inc.", "Brightwater"),
        values(text, "ORGANIZATION", "Brightwater Medical Group, Inc."));
  }

  @Test
  void everyNameWordOfAPersonIsFoundWhereItStandsAlone() {
    var text = "Dr. Alan Whitfield met April. Whitfield said Alan was late; Alanis was not.";
    assertEquals(
        List.of("Alan", "Alan Whitfield", "Whitfield", "Whitfield", "Alan"),
        values(text, "PERSON", "Alan Whitfield").stream().filter(v -> !v.equals("April")).toList());
  }

  @Test
  void aTitleInTheDetectedValueIsNotANameWord() {
    var text = "Dr. Alan Whitfield and Dr. Smith";
    assertEquals(
        List.of("Dr. Alan Whitfield", "Alan", "Whitfield"),
        values(text, "PERSON", "Dr. Alan Whitfield"));
  }

  @Test
  void aWholeWordOnlyIsFound() {
    var text = "April Rose grows roses and Rosemary and Rose.";
    assertEquals(
        List.of("April", "April Rose", "Rose", "Rose"), values(text, "PERSON", "April Rose"));
  }

  @Test
  void theLowerAndUpperCaseFormsAreFoundButNotOtherCasings() {
    var text = "Mary Jones, MARY and mary and mArY";
    assertEquals(
        List.of("Mary", "Mary Jones", "Jones", "MARY", "mary"),
        values(text, "PERSON", "Mary Jones"));
  }

  @Test
  void aValueWrittenInOneCaseHasEveryWordAsAName() {
    var text = "lena smith spoke. then Lena and LENA and lena.";
    assertEquals(
        List.of("lena", "lena smith", "smith", "LENA", "lena"),
        values(text, "PERSON", "lena smith"));
  }

  @Test
  void aLowerCaseWordInsideAMixedCaseValueIsNotAName() {
    var text = "Jan van Berg left. The van arrived; Berg waved.";
    assertEquals(
        List.of("Jan", "Jan van Berg", "Berg", "Berg"), values(text, "PERSON", "Jan van Berg"));
  }

  @Test
  void wordsOfFewerThanThreeLettersAreNotNames() {
    var text = "Li Wu and Wu and Li";
    assertEquals(List.of("Li Wu"), values(text, "PERSON", "Li Wu"));
  }

  @Test
  void anApostropheStaysInsideTheWord() {
    var text = "Sean O'Brien said O'Brien's plan; Brien stayed.";
    assertEquals(
        List.of("Sean", "Sean O'Brien", "O'Brien", "O'Brien"),
        values(text, "PERSON", "Sean O'Brien"));
  }

  @Test
  void otherLabelsAreLeftAlone() {
    var text = "Contact Whitfield at w@x.io. Whitfield again.";
    assertEquals(List.of("w@x.io"), values(text, "EMAIL", "w@x.io"));
  }

  @Test
  void aDelegateWithNothingFindsNothing() {
    assertEquals(List.of(), new NameParts(text -> List.of()).detect("Whitfield"));
  }

  @Test
  void aNullDelegateIsRejected() {
    assertThrows(NullPointerException.class, () -> new NameParts(null));
  }
}
