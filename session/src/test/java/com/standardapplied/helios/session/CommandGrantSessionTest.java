/* Copyright (c) 2026 Standard Applied Intelligence Labs | SPDX-License-Identifier: MIT */
package com.standardapplied.helios.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.standardapplied.helios.core.common.SecretRegistry;
import com.standardapplied.helios.core.model.Message;
import com.standardapplied.helios.core.model.Role;
import com.standardapplied.helios.core.model.ToolCall;
import com.standardapplied.helios.core.test.Await;
import com.standardapplied.helios.core.tool.CommandGrant;
import com.standardapplied.helios.session.hooks.HookOutcome;
import com.standardapplied.helios.session.hooks.PostToolUseHook;
import com.standardapplied.helios.session.permissions.Permission;
import com.standardapplied.helios.session.permissions.PermissionMode;
import com.standardapplied.helios.session.test.EventCollector;
import com.standardapplied.helios.session.test.LogCapture;
import com.standardapplied.helios.session.test.RedactedLogs;
import com.standardapplied.helios.session.test.SpanCapture;
import com.standardapplied.helios.session.tools.ToolBinding;
import com.standardapplied.helios.session.tools.ToolCategory;
import com.standardapplied.helios.testing.ScriptedModel;
import io.opentelemetry.api.common.AttributeKey;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.UnaryOperator;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A real child process run through a {@link CommandGrant} in a real session: whatever the child
 * prints of a registered secret is replaced by its marker in every place the session shows a tool
 * result.
 */
final class CommandGrantSessionTest {

  private static final String SECRET = "sk-test-0123456789abcdef";
  private static final String MARKER = "<redacted:API_KEY>";
  private static final String FIRST = "abcdefgh-12345678";
  private static final String SECOND = "12345678-ijklmnop";
  private static final String CUT_NOTE = "\n[truncated: output exceeded cap]";
  private static final Duration SHORT = Duration.ofMillis(300);
  private static final AttributeKey<String> TOOL_RESULT =
      AttributeKey.stringKey("gen_ai.tool.call.result");

  /** What each observer of the one tool result of a run saw, in call order. */
  private record Seen(
      List<String> events,
      List<String> hooks,
      List<String> model,
      List<String> spans,
      List<QueryEvent.ToolResult> toolEvents) {

    void assertEveryObserverSaw(String expected) {
      assertEquals(List.of(expected), events);
      assertEquals(List.of(expected), hooks);
      assertEquals(List.of(expected), model);
      assertEquals(List.of(expected), spans);
    }
  }

  @BeforeAll
  static void requireBash() {
    assumeTrue(Files.isExecutable(Path.of("/bin/bash")), "/bin/bash is required");
  }

  private static CommandGrant.Builder bash(SecretRegistry registry) {
    return CommandGrant.builder("/bin/bash")
        .withSecretRegistry(registry)
        .withEnv("API_KEY", SECRET)
        .withStderrToModel(true);
  }

  private static ToolBinding binding(CommandGrant grant) {
    return ToolBinding.newBuilder(grant.toTool()).withCategory(ToolCategory.EXECUTION).build();
  }

  private static ToolCall bashCall(String id, String script) {
    return new ToolCall(id, "bash", Map.of("args", List.of("-c", script)));
  }

  private static SessionOptions.Builder sessionOf(SecretRegistry registry, ToolBinding... tools) {
    return SessionOptions.newBuilder()
        .withSecretRegistry(registry)
        .withPermission(Permission.empty(PermissionMode.BYPASS_PERMISSIONS))
        .withTraceDetail(TraceDetail.VERBOSE)
        .withTools(List.of(tools));
  }

  private static Seen run(SessionOptions.Builder options, ToolCall... calls) {
    var model = ScriptedModel.newBuilder();
    for (var call : calls) {
      model.withToolCallsTurn(call);
    }
    var scripted = model.withTextTurn("done").build();
    var hooks = new CopyOnWriteArrayList<String>();
    var spans = new SpanCapture();
    var built =
        options
            .withModel(scripted)
            .withOpenTelemetry(spans.openTelemetry())
            .withHook(
                (PostToolUseHook)
                    (call, result, ctx) -> {
                      hooks.add(result.output());
                      return new HookOutcome.Continue();
                    })
            .build();
    var events = new EventCollector();
    try (var session = AgentSession.open(built)) {
      events.read(session.events());
      Await.value("the result", session.send("go"));
      events.awaitRunEnded();
    }
    var toolEvents = events.eventsOf(QueryEvent.ToolResult.class);
    return new Seen(
        toolEvents.stream().map(e -> e.result().output()).toList(),
        List.copyOf(hooks),
        scripted.calls().getLast().stream()
            .filter(m -> m.role() == Role.TOOL)
            .map(Message::content)
            .toList(),
        spans.starting("execute_tool").stream()
            .map(s -> s.getAttributes().get(TOOL_RESULT))
            .toList(),
        toolEvents);
  }

  private static Seen runBash(String script) {
    return runBash(script, b -> b);
  }

  private static Seen runBash(String script, UnaryOperator<CommandGrant.Builder> grant) {
    var registry = new SecretRegistry();
    return run(
        sessionOf(registry, binding(grant.apply(bash(registry)).build())), bashCall("c1", script));
  }

  private static Class<?> dispatchedCall() {
    try {
      return Class.forName("com.standardapplied.helios.session.loop.DispatchedCall");
    } catch (ClassNotFoundException e) {
      throw new AssertionError(e);
    }
  }

  @Test
  void aSecretTheChildPrintsToStdoutIsRedactedForEveryObserver() {
    runBash("printf '%s\\n' \"$API_KEY\"").assertEveryObserverSaw("[exit 0]\n" + MARKER + "\n");
  }

  @Test
  void aSecretTheChildPrintsToStderrIsRedactedForEveryObserver() {
    runBash("printf 'token=%s\\n' \"$API_KEY\" >&2")
        .assertEveryObserverSaw("[exit 0]\n\n[stderr]\ntoken=" + MARKER + "\n");
  }

  @Test
  void aSecretTheChildPrintsToBothStreamsIsCountedOncePerStream() {
    var seen = runBash("printf %s \"$API_KEY\"; printf %s \"$API_KEY\" >&2");

    seen.assertEveryObserverSaw("[exit 0]\n" + MARKER + "\n[stderr]\n" + MARKER);
    assertEquals(Map.of("API_KEY", 2), seen.toolEvents().getFirst().redactions());
  }

  @Test
  void aSecretCutByTheOutputCapOnStdoutLeavesNoPartOfItForAnyObserver() {
    var seen =
        runBash(
            "head -c 1014 /dev/zero | tr '\\0' x; printf %s \"$API_KEY\"",
            grant -> grant.withMaxOutputBytes(1024));

    seen.assertEveryObserverSaw("[exit 0 TRUNCATED]\n" + "x".repeat(1014) + CUT_NOTE);
  }

  @Test
  void aSecretCutByTheOutputCapOnStderrLeavesNoPartOfItForAnyObserver() {
    var seen =
        runBash(
            "head -c 1014 /dev/zero | tr '\\0' x >&2; printf %s \"$API_KEY\" >&2",
            grant -> grant.withMaxOutputBytes(1024));

    seen.assertEveryObserverSaw("[exit 0 TRUNCATED]\n\n[stderr]\n" + "x".repeat(1014) + CUT_NOTE);
  }

  @Test
  void aCompleteSecretEndingExactlyAtTheCapIsRedactedNotDropped() {
    var seen =
        runBash(
            "head -c 1000 /dev/zero | tr '\\0' x; printf %s \"$API_KEY\"; printf tail",
            grant -> grant.withMaxOutputBytes(1024));

    seen.assertEveryObserverSaw("[exit 0 TRUNCATED]\n" + "x".repeat(1000) + MARKER + CUT_NOTE);
  }

  @Test
  void aSecretStraddlingTheDrainsReadBufferIsRedacted() {
    var seen =
        runBash(
            "head -c 8190 /dev/zero | tr '\\0' x; printf %s \"$API_KEY\"; head -c 8190 /dev/zero |"
                + " tr '\\0' y");

    seen.assertEveryObserverSaw("[exit 0]\n" + "x".repeat(8190) + MARKER + "y".repeat(8190));
  }

  @Test
  void aSecretWrittenInSeparatePiecesIsRedacted() {
    var seen = runBash("printf %s \"${API_KEY:0:10}\"; printf %s \"${API_KEY:10}\"");

    seen.assertEveryObserverSaw("[exit 0]\n" + MARKER);
  }

  @Test
  void twoOverlappingSecretsBecomeOneMarkerAndNeitherSurvives() {
    var registry = new SecretRegistry();
    var grant =
        CommandGrant.builder("/bin/bash")
            .withSecretRegistry(registry)
            .withEnv("FIRST_KEY", FIRST)
            .withEnv("SECOND_KEY", SECOND)
            .build();

    var seen =
        run(
            sessionOf(registry, binding(grant)),
            bashCall("c1", "printf %s \"$FIRST_KEY\"; printf %s \"${SECOND_KEY:8}\""));

    seen.assertEveryObserverSaw("[exit 0]\n<redacted:FIRST_KEY>");
  }

  @Test
  void twoAdjacentSecretsStaySeparateMarkers() {
    var registry = new SecretRegistry();
    var grant =
        CommandGrant.builder("/bin/bash")
            .withSecretRegistry(registry)
            .withEnv("FIRST_KEY", FIRST)
            .withEnv("SECOND_KEY", SECOND)
            .build();

    var seen =
        run(
            sessionOf(registry, binding(grant)),
            bashCall("c1", "printf %s \"$FIRST_KEY$SECOND_KEY\""));

    seen.assertEveryObserverSaw("[exit 0]\n<redacted:FIRST_KEY><redacted:SECOND_KEY>");
  }

  @Test
  void aSecretRepeatedThousandsOfTimesIsRedactedEveryTime() {
    var seen =
        runBash(
            "for i in $(seq 1 5000); do printf '%s\\n' \"$API_KEY\"; done",
            grant -> grant.withMaxOutputBytes(200_000));

    var expected = "[exit 0]\n" + (MARKER + "\n").repeat(5000);
    assertEquals(List.of(expected), seen.events());
    assertEquals(List.of(expected), seen.hooks());
    assertEquals(List.of(expected), seen.spans());
    assertEquals(Map.of("API_KEY", 5000), seen.toolEvents().getFirst().redactions());
    var inHistory = seen.model().getFirst();
    assertFalse(inHistory.contains("sk-test"), "a secret reached the history");
    assertTrue(inHistory.startsWith("[exit 0]\n" + MARKER + "\n"), inHistory.substring(0, 40));
  }

  @Test
  void aCommandWhoseArgumentCarriesASecretIsRefusedBeforeTheProcessStarts(@TempDir Path cwd) {
    var registry = new SecretRegistry();
    var grant = bash(registry).withCwd(cwd).build();

    var seen =
        run(sessionOf(registry, binding(grant)), bashCall("c1", ": > started; echo " + SECRET));

    var refusal =
        "Argument contains a registered secret value; secrets must be passed via env, not argv";
    seen.assertEveryObserverSaw(refusal);
    assertFalse(Files.exists(cwd.resolve("started")));
    var shownCall = seen.toolEvents().getFirst().call().arguments().toString();
    assertFalse(shownCall.contains(SECRET), shownCall);
    assertTrue(shownCall.contains(MARKER), shownCall);
  }

  @Test
  void aSecretOneGrantRegisteredIsRedactedFromAnotherGrantsOutput(@TempDir Path dir)
      throws IOException {
    var file = Files.writeString(dir.resolve("notes.txt"), "saved " + SECRET + "\n");
    var registry = new SecretRegistry();
    var bash = bash(registry).build();
    var cat = CommandGrant.builder("/bin/cat").withSecretRegistry(registry).build();

    var seen =
        run(
            sessionOf(registry, binding(bash), binding(cat)),
            new ToolCall("c1", "cat", Map.of("args", List.of(file.toString()))));

    seen.assertEveryObserverSaw("[exit 0]\nsaved " + MARKER + "\n");
  }

  @Test
  void aFailingCommandWithTheSecretInItsErrorOutputShowsItRedacted() {
    var seen = runBash("echo \"fatal: bad credentials $API_KEY\" >&2; exit 3");

    seen.assertEveryObserverSaw("[exit 3]\n\n[stderr]\nfatal: bad credentials " + MARKER + "\n");
  }

  @Test
  void aCommandTimedOutAfterPrintingTheSecretShowsItRedacted() {
    var seen = runBash("printf %s \"$API_KEY\"; exec sleep 600", grant -> grant.withTimeout(SHORT));

    seen.assertEveryObserverSaw("[exit -1 TIMEOUT]\n" + MARKER);
  }

  @Test
  void aGrantWhoseArgValidatorThrowsTheSecretShowsItRedactedAndLogsNoSecret() {
    var registry = new SecretRegistry();
    var grant =
        bash(registry)
            .withArgValidator(
                args -> {
                  throw new IllegalStateException("validator saw " + SECRET);
                })
            .build();
    var logged = new ArrayList<LogRecord>();

    Seen seen;
    try (var ignored = LogCapture.of(dispatchedCall(), logged)) {
      seen = run(sessionOf(registry, binding(grant)), bashCall("c1", "echo hi"));
    }

    seen.assertEveryObserverSaw("tool 'bash' threw: validator saw " + MARKER);
    logged.forEach(record -> assertFalse(RedactedLogs.text(record).contains(SECRET)));
  }

  @Test
  void aGrantBuiltWithAnotherRegistryRefusesToRunAndStartsNoProcess(@TempDir Path cwd) {
    var grantsRegistry = new SecretRegistry();
    var grant = bash(grantsRegistry).withCwd(cwd).build();

    var seen = run(sessionOf(new SecretRegistry(), binding(grant)), bashCall("c1", ": > started"));

    assertEquals(1, seen.events().size());
    assertTrue(
        seen.events().getFirst().contains("different SecretRegistry"), seen.events().getFirst());
    assertFalse(Files.exists(cwd.resolve("started")));
  }

  @Test
  void aGrantRunInASessionWithNoRegistryRefusesToRunAndStartsNoProcess(@TempDir Path cwd) {
    var grant = bash(new SecretRegistry()).withCwd(cwd).build();
    var options =
        SessionOptions.newBuilder()
            .withPermission(Permission.empty(PermissionMode.BYPASS_PERMISSIONS))
            .withTools(List.of(binding(grant)));

    var seen = run(options, bashCall("c1", ": > started; echo \"$API_KEY\""));

    assertTrue(
        seen.events().getFirst().contains("different SecretRegistry"), seen.events().getFirst());
    assertFalse(seen.events().getFirst().contains(SECRET));
    assertFalse(Files.exists(cwd.resolve("started")));
  }

  @Test
  void aSecretTheChildEncodesOrRecasesIsNotRedactedBecauseMatchingIsExact() {
    var seen =
        runBash(
            "printf '%s|' \"${API_KEY^^}\"; printf '%s|' \"${API_KEY//-/%2D}\"; printf %s"
                + " \"$API_KEY\" | base64");

    seen.assertEveryObserverSaw(
        "[exit 0]\nSK-TEST-0123456789ABCDEF|sk%2Dtest%2D0123456789abcdef|c2stdGVzdC0wMTIzNDU2Nzg5YWJjZGVm\n");
  }

  @Test
  void aCommandTimedOutInTheMiddleOfPrintingTheSecretLeavesNoPartOfIt() {
    var seen =
        runBash("printf %s \"${API_KEY:0:14}\"; exec sleep 600", grant -> grant.withTimeout(SHORT));

    seen.events().forEach(output -> assertFalse(output.contains("sk-test-01234"), output));
  }
}
