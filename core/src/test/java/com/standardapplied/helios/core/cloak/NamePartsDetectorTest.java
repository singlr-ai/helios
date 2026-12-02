/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.core.cloak;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NamePartsDetectorTest {

  private static final Set<String> NAMES = Set.of("PERSON", "ORGANIZATION");

  private static Detection of(String text, String value, String label) {
    var start = text.indexOf(value);
    return new Detection(start, start + value.length(), label);
  }

  private static List<String> added(String text, Detection... found) {
    var detector = new NamePartsDetector(ignored -> List.of(found), NAMES);
    return detector.detect(text).stream()
        .filter(detection -> !List.of(found).contains(detection))
        .sorted(Comparator.comparingInt(Detection::start))
        .map(detection -> text.substring(detection.start(), detection.end()))
        .toList();
  }

  private static List<String> added(String text, String name) {
    return added(text, of(text, name, "PERSON"));
  }

  @Test
  void anOrganisationShortFormIsFoundAndItsGenericWordsAreNot() {
    var text = "Brightwater Medical Group, Inc. wrote. Later Brightwater called the Medical Group.";
    assertEquals(
        List.of("Brightwater", "Brightwater"), added(text, "Brightwater Medical Group, Inc."));
  }

  @Test
  void everyNameWordOfAPersonIsFoundWhereItStandsAlone() {
    var text = "Alan Whitfield met April. Whitfield said Alan was late; Alanis was not.";
    assertEquals(List.of("Alan", "Whitfield", "Whitfield", "Alan"), added(text, "Alan Whitfield"));
  }

  @Test
  void aShortFormCarriesTheLabelOfItsName() {
    var text = "Alan Whitfield of Brightwater Clinic. Whitfield left Brightwater.";
    var detector =
        new NamePartsDetector(
            ignored ->
                List.of(
                    of(text, "Alan Whitfield", "PERSON"),
                    of(text, "Brightwater Clinic", "ORGANIZATION")),
            NAMES);
    var found = new HashSet<>(detector.detect(text));
    var whitfield = text.lastIndexOf("Whitfield");
    var brightwater = text.lastIndexOf("Brightwater");
    assertEquals(true, found.contains(new Detection(whitfield, whitfield + 9, "PERSON")));
    assertEquals(
        true, found.contains(new Detection(brightwater, brightwater + 11, "ORGANIZATION")));
  }

  @Test
  void aWordSharedByTwoNamesTakesTheLabelOfTheFirst() {
    var text = "Whitfield Clinic employs Alan Whitfield. Whitfield agreed.";
    var detector =
        new NamePartsDetector(
            ignored ->
                List.of(
                    of(text, "Whitfield Clinic", "ORGANIZATION"),
                    of(text, "Alan Whitfield", "PERSON")),
            NAMES);
    var last = text.lastIndexOf("Whitfield");
    assertEquals(
        true, detector.detect(text).contains(new Detection(last, last + 9, "ORGANIZATION")));
  }

  @Test
  void theDetectionsOfTheWrappedDetectorAreKept() {
    var text = "Alan Whitfield wrote to w@x.io. Whitfield waited.";
    var name = of(text, "Alan Whitfield", "PERSON");
    var email = of(text, "w@x.io", "EMAIL");
    var detector = new NamePartsDetector(ignored -> List.of(name, email), NAMES);
    assertEquals(List.of(name, email), detector.detect(text).subList(0, 2));
  }

  @Test
  void aTitleInTheDetectedValueIsNotANameWord() {
    var text = "Mrs. Alana Whitfield and Mrs. Smith and Prof. Jones";
    assertEquals(List.of("Alana", "Whitfield"), added(text, "Mrs. Alana Whitfield"));
  }

  @Test
  void aWholeWordOnlyIsFound() {
    var text = "April Rose grows Roses and Rosemary and Rose, not Rose2 or 2Rose or R2Rose.";
    assertEquals(List.of("April", "Rose", "Rose"), added(text, "April Rose"));
  }

  @Test
  void aCapitalizedNameWordIsNotFoundWhereItIsWrittenWithoutACapital() {
    var text = "Will Grant signed. The parties will grant access; Will agreed and GRANT too.";
    assertEquals(List.of("Will", "Grant", "Will", "GRANT"), added(text, "Will Grant"));
  }

  @Test
  void anUpperCaseNameIsFoundCapitalized() {
    var text = "BRIGHTWATER HOLDINGS (\"Brightwater\") and brightwater";
    assertEquals(
        List.of("BRIGHTWATER", "Brightwater"),
        added(text, of(text, "BRIGHTWATER HOLDINGS", "ORGANIZATION")));
  }

  @Test
  void aNameWrittenInLowerCaseIsFoundInAnyCase() {
    var text = "lena smith spoke. then Lena and LENA and lena and Smith.";
    assertEquals(
        List.of("lena", "smith", "Lena", "LENA", "lena", "Smith"), added(text, "lena smith"));
  }

  @Test
  void aWordFoundInLowerCaseOnceIsFoundInAnyCaseEvenWhenAlsoFoundCapitalized() {
    var text = "Lena Smith wrote; lena smith signed. smith and lena left.";
    var found = added(text, of(text, "Lena Smith", "PERSON"), of(text, "lena smith", "PERSON"));
    assertEquals(List.of("Lena", "Smith", "lena", "smith", "smith", "lena"), found);
  }

  @Test
  void aWordFoundInLowerCaseFirstStaysFoundInAnyCase() {
    var text = "lena smith signed; Lena Smith wrote. smith left.";
    var found = added(text, of(text, "lena smith", "PERSON"), of(text, "Lena Smith", "PERSON"));
    assertEquals(List.of("lena", "smith", "Lena", "Smith", "smith"), found);
  }

  @Test
  void aNameFoundTwiceCapitalizedIsStillNotFoundWithoutACapital() {
    var text = "Will Grant signed. Will Grant will grant access.";
    var second = text.lastIndexOf("Will Grant");
    var found =
        added(text, of(text, "Will Grant", "PERSON"), new Detection(second, second + 10, "PERSON"));
    assertEquals(List.of("Will", "Grant", "Will", "Grant"), found);
  }

  @Test
  void aLowerCaseWordInsideACapitalizedNameIsNotANameWord() {
    var text = "Jan van Berg left. The van arrived; Berg waved at the Van.";
    assertEquals(List.of("Jan", "Berg", "Berg"), added(text, "Jan van Berg"));
  }

  @Test
  void aNameInAScriptWithoutLetterCaseIsFoundWhereItStandsAlone() {
    var text = "محمد علي وصل. ثم محمد غادر.";
    assertEquals(List.of("محمد", "علي", "محمد"), added(text, "محمد علي"));
  }

  @Test
  void wordsOfFewerThanThreeLettersAreNotNames() {
    var text = "Li Wu and Wu and Li";
    assertEquals(List.of(), added(text, "Li Wu"));
  }

  @Test
  void anApostropheStaysInsideTheWordAndAPossessiveIsLeftOut() {
    var text = "Sean O'Brien said O’Brien's plan and Sean’s; Brien stayed, O'Brian too.";
    assertEquals(List.of("Sean", "O'Brien", "O’Brien", "Sean"), added(text, "Sean O'Brien"));
  }

  @Test
  void otherLabelsAreLeftAlone() {
    var text = "Contact Whitfield at w@x.io. Whitfield again.";
    assertEquals(List.of(), added(text, of(text, "w@x.io", "EMAIL")));
  }

  @Test
  void whatTheWrappedDetectorReturnsIsReturnedWhenItHoldsNoName() {
    var found = List.of(new Detection(0, 2, "EMAIL"));
    assertSame(found, new NamePartsDetector(text -> found, NAMES).detect("Li Whitfield"));
  }

  @Test
  void aNullDetectorIsRejected() {
    assertThrows(NullPointerException.class, () -> new NamePartsDetector(null, NAMES));
  }

  @Test
  void nullLabelsAreRejected() {
    assertThrows(NullPointerException.class, () -> new NamePartsDetector(text -> List.of(), null));
  }

  @Test
  void aNullLabelIsRejected() {
    var labels = new HashSet<>(Arrays.asList("PERSON", null));
    assertThrows(
        NullPointerException.class, () -> new NamePartsDetector(text -> List.of(), labels));
  }

  @Test
  void emptyLabelsAreRejected() {
    assertThrows(
        IllegalArgumentException.class, () -> new NamePartsDetector(text -> List.of(), Set.of()));
  }
}
