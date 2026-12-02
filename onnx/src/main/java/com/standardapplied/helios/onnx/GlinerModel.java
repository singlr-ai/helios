/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The two ONNX graphs of a GLiNER model and the tokenizer that feeds them: the encoder turns a
 * prompt into one hidden state per token, and the boundary head scores, for each label, every
 * candidate span of words and whether the label is absent. It holds native resources until closed,
 * and any number of threads may run it at once.
 */
final class GlinerModel implements AutoCloseable {

  /**
   * One span of words the boundary head scored for a label.
   *
   * @param start index of the first word
   * @param end index after the last word
   * @param logit the head's raw score, before the sigmoid
   */
  record Candidate(int start, int end, float logit) {}

  /**
   * What the boundary head scored for one label.
   *
   * @param nullLogit the raw score for the label being absent from the text
   * @param candidates the spans the head considers valid
   */
  record LabelScores(float nullLogit, List<Candidate> candidates) {}

  private static final Map<String, String> TOKENIZER_OPTIONS =
      Map.of("addSpecialTokens", "false", "truncation", "false");

  private final OrtEnvironment environment = OrtEnvironment.getEnvironment();
  private final NativeModel encoder;
  private final OrtSession boundary;
  private final AtomicBoolean closed = new AtomicBoolean();

  private GlinerModel(NativeModel encoder, OrtSession boundary) {
    this.encoder = encoder;
    this.boundary = boundary;
  }

  /**
   * Downloads the model if it is not cached under {@code workingDirectory} and loads it.
   *
   * @throws OnnxEmbeddingException if a file is missing after the download, or the download or ONNX
   *     Runtime failed
   */
  static GlinerModel load(OnnxDetectorModelId model, String workingDirectory) {
    try {
      OnnxModelDownloader.ModelFiles files;
      try (var downloader =
          new OnnxModelDownloader(model.id(), workingDirectory, model.fileSelection())) {
        files = downloader.downloadModel();
      }
      var boundaryPath = files.model().resolveSibling(OnnxDetectorModelId.BOUNDARY_FILE + ".onnx");
      requireFile(files.model(), "ONNX model file");
      requireFile(boundaryPath, "ONNX boundary file");
      requireFile(files.tokenizer(), "Tokenizer file");
      return open(files.tokenizer(), files.model(), boundaryPath);
    } catch (IOException | OrtException e) {
      throw new OnnxEmbeddingException(
          "Failed to initialize ONNX detector model: %s".formatted(e.getMessage()), e);
    }
  }

  static GlinerModel open(Path tokenizerPath, Path encoderPath, Path boundaryPath)
      throws IOException, OrtException {
    var encoder = NativeModel.open(tokenizerPath, TOKENIZER_OPTIONS, encoderPath);
    try {
      var boundary =
          OrtEnvironment.getEnvironment().createSession(boundaryPath.toString(), encoder.options());
      return new GlinerModel(encoder, boundary);
    } catch (OrtException | RuntimeException | Error e) {
      NativeModel.release(e::addSuppressed, encoder);
      throw e;
    }
  }

  HuggingFaceTokenizer tokenizer() {
    return encoder.tokenizer();
  }

  /**
   * Scores every label of {@code prompt}.
   *
   * @param prompt at least two words and one label
   * @return one entry per label, in the order of the prompt's labels
   * @throws OnnxEmbeddingException if ONNX Runtime fails
   */
  List<LabelScores> run(Prompt prompt) {
    try {
      var hidden = encode(prompt.ids());
      return score(pick(hidden, prompt.wordPositions()), pick(hidden, prompt.labelPositions()));
    } catch (OrtException e) {
      throw new OnnxEmbeddingException(
          "Failed to run the ONNX detector model: %s".formatted(e.getMessage()), e);
    }
  }

  @Override
  public void close() {
    if (closed.compareAndSet(false, true)) {
      NativeModel.closeAll(boundary, encoder);
    }
  }

  private float[][] encode(long[] ids) throws OrtException {
    var attention = new long[ids.length];
    Arrays.fill(attention, 1);
    try (var inputIds = OnnxTensor.createTensor(environment, new long[][] {ids});
        var attentionMask = OnnxTensor.createTensor(environment, new long[][] {attention});
        var result =
            encoder.session().run(Map.of("input_ids", inputIds, "attention_mask", attentionMask))) {
      return ((float[][][]) result.get(0).getValue())[0];
    }
  }

  private List<LabelScores> score(float[][] tokenStates, float[][] queryStates)
      throws OrtException {
    try (var tokens = OnnxTensor.createTensor(environment, new float[][][] {tokenStates});
        var tokenMask = OnnxTensor.createTensor(environment, allTrue(tokenStates.length));
        var queries = OnnxTensor.createTensor(environment, new float[][][] {queryStates});
        var queryMask = OnnxTensor.createTensor(environment, allTrue(queryStates.length));
        var result =
            boundary.run(
                Map.of(
                    "token_states", tokens,
                    "text_mask", tokenMask,
                    "query_states", queries,
                    "query_mask", queryMask))) {
      return scores(
          (long[][][][]) result.get("candidate_indices").orElseThrow().getValue(),
          (float[][][]) result.get("pair_logits").orElseThrow().getValue(),
          (boolean[][][]) result.get("candidate_valid").orElseThrow().getValue(),
          (float[][]) result.get("null_logits").orElseThrow().getValue());
    }
  }

  private static List<LabelScores> scores(
      long[][][][] indices, float[][][] logits, boolean[][][] valid, float[][] nullLogits) {
    var labels = new ArrayList<LabelScores>();
    for (var label = 0; label < nullLogits[0].length; label++) {
      var candidates = new ArrayList<Candidate>();
      for (var c = 0; c < valid[0][label].length; c++) {
        if (valid[0][label][c]) {
          var span = indices[0][label][c];
          candidates.add(new Candidate((int) span[0], (int) span[1], logits[0][label][c]));
        }
      }
      labels.add(new LabelScores(nullLogits[0][label], candidates));
    }
    return labels;
  }

  private static float[][] pick(float[][] hidden, int[] positions) {
    return Arrays.stream(positions).mapToObj(position -> hidden[position]).toArray(float[][]::new);
  }

  private static boolean[][] allTrue(int length) {
    var mask = new boolean[1][length];
    Arrays.fill(mask[0], true);
    return mask;
  }

  private static void requireFile(Path file, String description) {
    if (!Files.exists(file)) {
      throw new OnnxEmbeddingException("%s not found: %s".formatted(description, file));
    }
  }
}
