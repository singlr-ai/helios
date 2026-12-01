/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */
package com.standardapplied.helios.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import com.standardapplied.helios.core.model.ModelChunk;
import com.standardapplied.helios.core.model.Response.Usage;
import com.standardapplied.helios.core.model.ToolCall;
import com.standardapplied.helios.core.tool.ToolResult;
import com.standardapplied.helios.session.tools.ToolBinding;
import com.standardapplied.helios.session.tools.ToolCategory;
import com.standardapplied.helios.testing.ModelStreams;
import com.standardapplied.helios.testing.ScriptedModel;
import com.standardapplied.helios.testing.ScriptedTool;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A {@link ScriptedTool} in a real session, driven by a {@link ScriptedModel}. */
final class ScriptedToolSessionTest {

  private static final ToolCall SEARCH = new ToolCall("c1", "search", Map.of("q", "helios"));

  private static ScriptedModel streamingTheArgumentsOfSearch() {
    return ScriptedModel.newBuilder()
        .withStreamTurn(
            ModelStreams.of(
                new ModelChunk.ToolUseStart("c1", "search"),
                new ModelChunk.ToolUseDelta("c1", "{\"q\":\"he"),
                new ModelChunk.ToolUseDelta("c1", "lios\"}"),
                new ModelChunk.ToolUseStop(SEARCH),
                new ModelChunk.MessageStop("TOOL_CALLS", Usage.of(0, 0), Map.of())))
        .withTextTurn("done")
        .build();
  }

  private static SessionOptions.Builder searching(ScriptedModel model) {
    var search = ScriptedTool.newBuilder("search").withSuccess("3 hits").build();
    return SessionOptions.newBuilder()
        .withModel(model)
        .withTool(ToolBinding.newBuilder(search.tool()).withCategory(ToolCategory.READ).build());
  }

  @Test
  void withToolInputDeltasTheFragmentsArriveInOrderBeforeTheCompleteCallOfTheSameId() {
    var model = streamingTheArgumentsOfSearch();

    var run = WriteToolSessions.run(model, searching(model).withToolInputDeltas());

    var shapes =
        run.events().events().stream()
            .filter(
                event ->
                    event instanceof QueryEvent.ToolInputDelta
                        || event instanceof QueryEvent.ToolUse)
            .map(
                event ->
                    switch (event) {
                      case QueryEvent.ToolInputDelta d ->
                          "delta " + d.toolCallId() + " " + d.toolName() + " " + d.partialJson();
                      case QueryEvent.ToolUse use -> "use " + use.call().id();
                      default -> throw new AssertionError(event);
                    })
            .toList();
    assertEquals(
        List.of("delta c1 search {\"q\":\"he", "delta c1 search lios\"}", "use c1"), shapes);
    assertInstanceOf(ResultMessage.Success.class, run.terminal());
  }

  @Test
  void withoutToolInputDeltasNoFragmentIsEmitted() {
    var model = streamingTheArgumentsOfSearch();

    var run = WriteToolSessions.run(model, searching(model));

    assertEquals(List.of(), run.events().eventsOf(QueryEvent.ToolInputDelta.class));
    assertEquals(1, run.events().eventsOf(QueryEvent.ToolUse.class).size());
  }

  @Test
  void aSessionReceivesEachScriptedOutcomeInOrderAndTheToolRecordsEachCall() {
    var search =
        ScriptedTool.newBuilder("search").withSuccess("3 hits").withFailure("no index").build();
    var model =
        ScriptedModel.newBuilder()
            .withToolCallsTurn(new ToolCall("c1", "search", Map.of("q", "helios")))
            .withToolCallsTurn(new ToolCall("c2", "search", Map.of("q", "sessions")))
            .withTextTurn("done")
            .build();
    var options =
        SessionOptions.newBuilder()
            .withModel(model)
            .withTool(
                ToolBinding.newBuilder(search.tool()).withCategory(ToolCategory.READ).build());

    var run = WriteToolSessions.run(model, options);

    assertEquals(List.of(Map.of("q", "helios"), Map.of("q", "sessions")), search.calls());
    assertEquals(
        List.of(ToolResult.success("3 hits"), ToolResult.failure("no index")),
        run.events().eventsOf(QueryEvent.ToolResult.class).stream()
            .map(QueryEvent.ToolResult::result)
            .toList());
    assertEquals(
        List.of("c1", "c2"),
        run.events().eventsOf(QueryEvent.ToolResult.class).stream()
            .map(result -> result.call().id())
            .toList());
    assertInstanceOf(ResultMessage.Success.class, run.terminal());
  }
}
