/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import com.standardapplied.helios.onnx.WordSplitter.Word;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * The token ids GLiNER reads for some labels and some words, and where the hidden state of each
 * label and of each word is taken from: a label at its {@code [E]} marker, a word at its first
 * token. Every piece of the prompt is tokenized on its own, so the special tokens are found by
 * their strings, and nothing is truncated. The {@code entities} piece carries the description of
 * each label that has one, as {@code entities [DESCRIPTION] label: description ...} in label order.
 *
 * @param ids the token ids of the whole prompt
 * @param labelPositions for each label, the index in {@code ids} of its {@code [E]} marker
 * @param wordPositions for each word, the index in {@code ids} of its first token
 */
record Prompt(long[] ids, int[] labelPositions, int[] wordPositions) {

  private static final String ENTITIES = "entities";
  private static final String DESCRIPTION_MARKER = "[DESCRIPTION]";
  private static final List<String> CLOSING = List.of(")", ")", "[SEP_TEXT]");
  private static final String LABEL_MARKER = "[E]";

  static Prompt build(
      HuggingFaceTokenizer tokenizer,
      List<String> labels,
      Map<String, String> descriptions,
      List<Word> words) {
    var ids = new ArrayList<Long>();
    List.of("(", "[P]", entities(labels, descriptions), "(")
        .forEach(piece -> append(tokenizer, ids, piece));
    var labelPositions = new int[labels.size()];
    for (var i = 0; i < labelPositions.length; i++) {
      labelPositions[i] = append(tokenizer, ids, LABEL_MARKER);
      append(tokenizer, ids, labels.get(i));
    }
    CLOSING.forEach(piece -> append(tokenizer, ids, piece));
    var wordPositions = new int[words.size()];
    for (var i = 0; i < wordPositions.length; i++) {
      var lowerCased = words.get(i).text().toLowerCase(Locale.ROOT);
      wordPositions[i] = append(tokenizer, ids, lowerCased);
    }
    for (var i = 0; i < wordPositions.length; i++) {
      wordPositions[i] = Math.min(wordPositions[i], ids.size() - 1);
    }
    return new Prompt(
        ids.stream().mapToLong(Long::longValue).toArray(), labelPositions, wordPositions);
  }

  private static String entities(List<String> labels, Map<String, String> descriptions) {
    var piece = new StringJoiner(" ").add(ENTITIES);
    for (var label : labels) {
      var description = descriptions.get(label);
      if (description != null) {
        piece.add(DESCRIPTION_MARKER).add(label + ":").add(description);
      }
    }
    return piece.toString();
  }

  private static int append(HuggingFaceTokenizer tokenizer, List<Long> ids, String piece) {
    var position = ids.size();
    for (var id : tokenizer.encode(piece, false, false).getIds()) {
      ids.add(id);
    }
    return position;
  }
}
