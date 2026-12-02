/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.onnx;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Which files of a Hugging Face repository an ONNX model is downloaded from: the pinned revision,
 * the subfolder holding the ONNX files and the stem of each ONNX file to fetch.
 *
 * @param revision the full commit SHA of the repository every file is downloaded from, so every
 *     user of a Helios release gets the same files
 * @param onnxSubfolder subfolder within the repository containing the ONNX files; blank for the
 *     repository root
 * @param onnxFilenamePrefixes the stem of each ONNX file to fetch (e.g. "model" picks "model.onnx"
 *     + "model.onnx_data" and skips "model_fp16.onnx", "model_quantized.onnx", etc.); the first is
 *     the model {@link OnnxModelDownloader.ModelFiles#model()} names
 */
record OnnxFileSelection(String revision, String onnxSubfolder, List<String> onnxFilenamePrefixes) {

  private static final Pattern COMMIT_SHA = Pattern.compile("[0-9a-f]{40}");

  OnnxFileSelection {
    requireCommitSha(revision);
    onnxFilenamePrefixes = List.copyOf(onnxFilenamePrefixes);
    if (onnxFilenamePrefixes.isEmpty()) {
      throw new IllegalArgumentException("at least one ONNX file stem is required");
    }
  }

  static void requireCommitSha(String revision) {
    if (revision == null || !COMMIT_SHA.matcher(revision).matches()) {
      throw new IllegalArgumentException(
          "revision must be a 40-character lowercase hex commit SHA, got: " + revision);
    }
  }
}
