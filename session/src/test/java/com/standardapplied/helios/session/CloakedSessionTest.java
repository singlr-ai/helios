/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */

package com.standardapplied.helios.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.standardapplied.helios.core.cloak.Cloak;
import com.standardapplied.helios.core.cloak.PatternDetector;
import com.standardapplied.helios.core.cloak.SecretDetector;
import com.standardapplied.helios.core.common.SecretRegistry;
import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.ToolCall;
import com.standardapplied.helios.core.test.Await;
import com.standardapplied.helios.core.tool.ToolResult;
import com.standardapplied.helios.session.permissions.Permission;
import com.standardapplied.helios.session.permissions.PermissionMode;
import com.standardapplied.helios.session.permissions.PermissionRule;
import com.standardapplied.helios.session.test.EventCollector;
import com.standardapplied.helios.session.tools.ToolBinding;
import com.standardapplied.helios.session.tools.ToolCategory;
import com.standardapplied.helios.testing.ScriptedModel;
import com.standardapplied.helios.testing.ScriptedTool;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * A session on a cloaked model: the model is sent placeholders, while the tool, the events, the
 * result and the history hold the real values.
 */
final class CloakedSessionTest {

  private static final String KEY = "sk-test-0123456789abcdef";

  @Test
  void theModelSeesPlaceholdersWhileToolsEventsAndTheResultHoldTheValues() {
    var lookup = ScriptedTool.newBuilder("lookup").withSuccess("SSN on file: 078-05-1120").build();
    var model =
        ScriptedModel.newBuilder()
            .withToolCallsTurn(new ToolCall("c1", "lookup", Map.of("email", "[EMAIL_2]")))
            .withTextTurn("[EMAIL_2] has SSN [SSN_1]")
            .build();
    var secrets = new SecretRegistry();
    secrets.register("API_KEY", KEY);
    var cloak =
        Cloak.newBuilder()
            .withDetector(PatternDetector.standard())
            .withDetector(new SecretDetector(secrets))
            .build();
    var options =
        SessionOptions.newBuilder()
            .withModel(model)
            .withCloak(cloak)
            .withSystemPrompt("Support desk. Escalations go to lead@example.com.")
            .withSecretRegistry(secrets)
            .withTool(
                ToolBinding.newBuilder(lookup.tool()).withCategory(ToolCategory.READ).build());

    List<ToolResult> results;
    ResultMessage terminal;
    try (var session = AgentSession.open(options.build())) {
      var events = new EventCollector(event -> {});
      events.read(session.events());
      terminal =
          Await.value(
              "the session to end",
              session.send(UserMessage.text("Look up ann@example.com with key " + KEY)));
      events.awaitRunEnded();
      results =
          events.eventsOf(QueryEvent.ToolResult.class).stream()
              .map(QueryEvent.ToolResult::result)
              .toList();
    }

    assertEquals(List.of(Map.of("email", "ann@example.com")), lookup.calls());
    assertEquals(List.of(ToolResult.success("SSN on file: 078-05-1120")), results);
    assertEquals(
        "ann@example.com has SSN 078-05-1120",
        assertInstanceOf(ResultMessage.Success.class, terminal).result());
    assertEquals(
        List.of(
            "Support desk. Escalations go to [EMAIL_1].",
            "Look up [EMAIL_2] with key [SECRET_1]",
            "",
            "SSN on file: [SSN_1]"),
        model.calls().getLast().stream().map(Message::content).toList());
    assertEquals(
        List.of(Map.of("email", "[EMAIL_2]")),
        model.calls().getLast().stream()
            .flatMap(message -> message.toolCalls().stream())
            .map(ToolCall::arguments)
            .toList());
  }

  private static Cloak cloaking(String label) {
    return Cloak.newBuilder()
        .withDetector(
            PatternDetector.newBuilder()
                .withPattern(label, Pattern.compile("ann@example\\.com"))
                .build())
        .build();
  }

  private static String promptSeenBy(ScriptedModel child) {
    return child.calls().getFirst().getLast().content();
  }

  private static ResultMessage delegate(Subagent subagent, Cloak parentCloak) {
    var parent =
        ScriptedModel.newBuilder()
            .withToolCallsTurn(
                new ToolCall(
                    "c1",
                    AgentTool.NAME,
                    Map.of("agent", subagent.name(), "prompt", "[PARENT_1] needs a reply")))
            .withTextTurn("done")
            .build();
    var options =
        SessionOptions.newBuilder()
            .withModel(parent)
            .withCloak(parentCloak)
            .withPermission(
                Permission.newBuilder(PermissionMode.DEFAULT)
                    .withAllow(PermissionRule.any(AgentTool.NAME))
                    .build())
            .withSubagent(subagent)
            .build();
    try (var session = AgentSession.open(options)) {
      return session.runBlocking(UserMessage.text("Write to ann@example.com"));
    }
  }

  @Test
  void aSubagentWithoutACloakRunsUnderItsParents() {
    var child = ScriptedModel.newBuilder().withTextTurn("replied").build();
    var subagent =
        new Subagent(
            "writer", "Writes replies", SessionOptions.newBuilder().withModel(child).build());

    var terminal = delegate(subagent, cloaking("PARENT"));

    assertInstanceOf(ResultMessage.Success.class, terminal);
    assertEquals("[PARENT_1] needs a reply", promptSeenBy(child));
  }

  @Test
  void aSubagentWithItsOwnCloakKeepsIt() {
    var child = ScriptedModel.newBuilder().withTextTurn("replied").build();
    var subagent =
        new Subagent(
            "writer",
            "Writes replies",
            SessionOptions.newBuilder().withModel(child).withCloak(cloaking("CHILD")).build());

    var terminal = delegate(subagent, cloaking("PARENT"));

    assertInstanceOf(ResultMessage.Success.class, terminal);
    assertEquals("[CHILD_1] needs a reply", promptSeenBy(child));
  }

  @Test
  void optionsCarryTheirCloakIntoABuilderMadeFromThem() {
    var cloak = cloaking("PARENT");
    var options =
        SessionOptions.newBuilder()
            .withModel(ScriptedModel.newBuilder().build())
            .withCloak(cloak)
            .build();

    assertSame(cloak, options.toBuilder().build().cloak().orElseThrow());
    assertEquals(
        "cloak must not be null",
        assertThrows(NullPointerException.class, () -> SessionOptions.newBuilder().withCloak(null))
            .getMessage());
  }
}
