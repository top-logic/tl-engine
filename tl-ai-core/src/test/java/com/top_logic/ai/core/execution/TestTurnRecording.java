/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonWriter;

import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.TurnRating;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.Turn;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.messages.PersistedPart;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.session.persist.messages.ReadSourceDto;
import com.top_logic.ai.core.session.persist.messages.TextPartDto;
import com.top_logic.ai.core.session.persist.messages.TokenUsageDto;
import com.top_logic.ai.core.session.persist.messages.ToolCallPartDto;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.ai.tool.api.ReadSource;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.persistency.attribute.macro.MacroEvaluation;
import com.top_logic.util.model.ModelService;

/**
 * Tests the {@link Turn} objects the {@link AgentExecutionStore} records for a run: writing them,
 * writing them again as the run goes on, cutting the conversation back, and rating an answer.
 */
public class TestTurnRecording extends BasicTestCase {

	private static final String MODEL = "test-model";

	private static final String PROVIDER = "test-provider";

	/** Turns the writing direction. */
	private static final String INVISIBLE = "\u202E";

	/** The turns that carry a rating, as an evaluation asks for them. */
	private static final String RATED_TURNS =
		"all(`tl.ai.execution:Turn`).filter(t -> $t.get(`tl.ai.execution:Turn#rating`) != null)";

	/**
	 * Turns written for a run are read back unchanged, and their attributes hold what an evaluation
	 * filters by.
	 */
	public void testWrittenTurnsAreReadBack() throws IOException {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentExecution run = newRun(store, "turns-roundtrip");
		List<PersistedTurn> turns = List.of(
			turn("rt-1", 1, "What is the weather?", "It is sunny.", true),
			turn("rt-2", 2, "And tomorrow?", "Rain.", false));

		store.writeTurns(run, turns);
		run = reread(run);

		List<Turn> rows = store.turnsOf(run);
		assertEquals(2, rows.size());
		Turn first = rows.get(0);
		assertEquals("rt-1", first.getTurnId());
		assertEquals(Integer.valueOf(1), first.getTurnNumber());
		assertEquals(MODEL, first.getModel());
		assertEquals(PROVIDER, first.getProvider());
		assertEquals("What is the weather?", first.getQuestion());
		assertEquals("It is sunny.", first.getAnswer());
		assertEquals(Long.valueOf(100), first.getInputTokens());
		assertEquals(Long.valueOf(20), first.getOutputTokens());
		assertEquals(Long.valueOf(5), first.getThinkingTokens());
		assertEquals(Long.valueOf(30), first.getCacheReadTokens());
		assertEquals(Long.valueOf(7), first.getCacheWriteTokens());
		assertEquals(1000L, first.getStartedAt().getTime());
		assertNull("A written turn is not rated.", first.getRating());

		List<PersistedTurn> read = store.readTurns(run);
		assertEquals(json(turns), json(read));
	}

	/**
	 * A conversation of several turns - with tool calls, a failed call, a subagent, a turn context
	 * and the sources the run read - that a run writes when it ends is read back unchanged as its
	 * conversation log.
	 */
	public void testConversationLogIsReadBackUnchanged() throws IOException {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentExecution run = newRun(store, "turns-log-roundtrip");
		Instant start = Instant.parse("2026-09-30T08:00:00Z");
		ConversationLog log = new ConversationLog();

		com.top_logic.ai.core.session.Turn first = log.startTurn("log-1", start);
		first.setModel(MODEL);
		first.setProvider(PROVIDER);
		first.setTurnContext("Today is Wednesday.");
		first.setUserParts(List.of(new Part.TextPart("q-1", start, "Which offers are open?")));
		first.addAssistantPart(new Part.ThinkingPart("th-1", start.plusSeconds(1), "Look them up first.", null));
		first.addAssistantPart(
			new Part.ThinkingPart("th-2", start.plusSeconds(1), "", "opaque", PROVIDER, "v1:abc", true));
		first.addAssistantPart(
			new Part.ThinkingPart("th-3", start.plusSeconds(1), "", "opaque", PROVIDER, "v1:abc", false));
		first.addAssistantPart(Part.ToolCallPart.started("call-1", start.plusSeconds(2), "search", "{\"q\":\"open\"}",
			ToolMode.READ).completed("3 offers", Duration.ofMillis(40)));
		first.addAssistantPart(Part.ToolCallPart.started("call-2", start.plusSeconds(3), "fetch", "{}",
			ToolMode.READ).failed("Not reachable.", Duration.ofMillis(12)));
		first.addAssistantPart(new Part.TextPart("a-1", start.plusSeconds(4), "Three offers are open."));
		first.setSources(List.of(new ReadSource("web", "src-1", "Offers", "https://example.com/offers",
			"The open offers.", "", start.plusSeconds(2))));
		first.addUsage(new TokenUsage(100, 20, 5, 30, 7));
		log.completeTurn();

		com.top_logic.ai.core.session.Turn second = log.startTurn("log-2", start.plusSeconds(60));
		second.setModel(MODEL);
		second.setProvider(PROVIDER);
		second.setUserParts(List.of(new Part.TextPart("q-2", start.plusSeconds(60), "Check them in the background.")));
		second.addAssistantPart(new Part.SubagentPart("sa-part", start.plusSeconds(61), "sa-1", "worker",
			"Check the offers", "call-3", "run-sa-1", Part.SubagentStatus.DONE, "All valid."));
		second.addAssistantPart(new Part.TextPart("a-2", start.plusSeconds(62), "All three are valid."));
		second.addUsage(new TokenUsage(200, 40, 0, 0, 0));
		log.completeTurn();

		com.top_logic.ai.core.session.Turn third = log.startTurn("log-3", start.plusSeconds(120));
		third.setEdited(true);
		third.setUserParts(List.of(new Part.TextPart("q-3", start.plusSeconds(120), "Thanks.")));
		third.addAssistantPart(new Part.TextPart("a-3", start.plusSeconds(121), "You are welcome."));
		log.completeTurn();

		store.finishExecution(run, ExecutionStatus.COMPLETE, StopReason.COMPLETE, null, TokenUsage.EMPTY,
			ConversationLogSerializer.toDtos(log.turns()), "You are welcome.");
		run = reread(run);

		assertEquals(3, store.turnsOf(run).size());
		ConversationLog read = ConversationLogSerializer.fromDtos(store.readTurns(run));
		assertEquals(ConversationLogSerializer.toJson(log), ConversationLogSerializer.toJson(read));

		assertEquals(List.of(false, false, true), read.turns().stream().map(turn -> turn.edited()).toList());

		String html = transcriptHtml(run);
		assertFalse("The rendering fails nowhere: " + html, html.contains("errorFragmentContainer"));
		assertTrue("The rendered transcript shows the turns: " + html,
			html.contains("Three offers are open.") && html.contains("Check them in the background.")
				&& html.contains("Today is Wednesday.") && html.contains("search"));
		assertEquals("Thinking without text is not shown: " + html, 2, html.split("aiTrThinking", -1).length);
		assertFalse(html, html.contains("opaque"));
	}

	/** The transcript names a background subagent and shows its task, state and answer, all as text. */
	public void testTranscriptShowsSubagents() {
		String html = transcriptOf(new Part.SubagentPart("sa-part", Instant.now(), "sa-<7>", "<b>worker</b>",
			"<img src=x onerror=alert(1)>", "call-3", "run-sa-1", Part.SubagentStatus.DONE, "<script>alert(2)</script>"));

		assertFalse(html, html.contains("errorFragmentContainer"));
		assertFalse(html, html.contains("<img") || html.contains("<script") || html.contains("<b>worker"));
		assertTrue(html, html.contains("&lt;b>worker") || html.contains("&lt;b&gt;worker"));
		assertTrue(html, html.contains("&lt;img src=x onerror=alert(1)"));
		assertTrue(html, html.contains("&lt;script"));
		assertTrue(html, html.contains("sa-&lt;7") && html.contains("aiTrState-DONE"));
	}

	/**
	 * Every kind of part a run records has a name and a rendering in the transcript: a part of a new
	 * kind needs an entry here, and with it one in the macro.
	 */
	public void testTranscriptShowsEveryKindOfPart() {
		Instant now = Instant.now();
		Map<Part, String> parts = new LinkedHashMap<>();
		parts.put(new Part.TextPart("p-text", now, "SHOWN"), "text");
		parts.put(new Part.FilePart("p-file", now, "AgentFile:1", "SHOWN", "text/csv", 3), "file");
		parts.put(new Part.ThinkingPart("p-thinking", now, "SHOWN", null), "thinking");
		parts.put(Part.ToolCallPart.started("p-call", now, "SHOWN", "{}", ToolMode.READ), "tool_call");
		parts.put(new Part.ApprovalPart("p-approval", now, "p-call", "SHOWN", "{}", "", ToolMode.READ, "", null, null,
			null, null), "approval");
		parts.put(new Part.InteractionPart("p-interaction", now, "QUESTION", "SHOWN", "", List.of(), false, null, null),
			"interaction");
		parts.put(new Part.SystemPart("p-system", now, Part.SystemEventType.USER_MESSAGE, "SHOWN"), "system");
		parts.put(Part.DelegationPart.started("p-delegation", now, "lead", "SHOWN", "", "call"), "delegation");
		parts.put(new Part.SubagentPart("p-subagent", now, "sa-1", "SHOWN", "", "call", "",
			Part.SubagentStatus.RUNNING, ""), "subagent");
		parts.put(new Part.CompactionPart("p-compaction", now, 100, 10, "SHOWN", null), "compaction");
		parts.put(new Part.ErrorPart("p-error", now, "kind", "SHOWN"), "error");
		parts.put(new Part.TransactionPart("p-transaction", now, Part.TransactionType.COMMITTED, 1, "SHOWN", null),
			"transaction");

		assertEquals(Set.of(Part.class.getPermittedSubclasses()),
			parts.keySet().stream().map(Object::getClass).collect(Collectors.toSet()));
		parts.forEach((part, type) -> {
			String html = transcriptOf(part);
			assertFalse(html, html.contains("errorFragmentContainer"));
			assertTrue(type + " is not rendered: " + html, html.contains("SHOWN"));
			assertTrue(html, html.contains("aiTrKind"));
			assertFalse(type + " has no name: " + html, html.contains("aiTrKind\">" + type + "<"));
		});
	}

	/**
	 * Every text a part holds is text in the transcript: markup in it is no markup, and its invisible
	 * characters are named. The names and arguments of the tools are among these texts.
	 */
	public void testTranscriptShowsTextsAsText() throws ReflectiveOperationException {
		Map<Class<?>, Set<String>> shown = Map.ofEntries(
			Map.entry(Part.TextPart.class, Set.of("text")),
			Map.entry(Part.FilePart.class, Set.of("fileId", "name", "mediaType")),
			Map.entry(Part.ThinkingPart.class, Set.of("text")),
			Map.entry(Part.ToolCallPart.class,
				Set.of("toolName", "argsJson", "result", "errorMessage", "denyReason")),
			Map.entry(Part.ApprovalPart.class, Set.of("toolName", "argsJson", "displayReason", "userComment")),
			Map.entry(Part.InteractionPart.class,
				Set.of("interactionType", "question", "header", "options", "userResponse")),
			Map.entry(Part.SystemPart.class, Set.of("details")),
			Map.entry(Part.DelegationPart.class,
				Set.of("fromAgent", "toAgent", "inputSummary", "resultSummary", "text")),
			Map.entry(Part.SubagentPart.class, Set.of("subagentId", "agentName", "task", "summary")),
			Map.entry(Part.CompactionPart.class, Set.of("trigger")),
			Map.entry(Part.ErrorPart.class, Set.of("kind", "message")),
			Map.entry(Part.TransactionPart.class, Set.of("reason")));
		assertEquals(Set.of(Part.class.getPermittedSubclasses()), shown.keySet());

		for (Map.Entry<Class<?>, Set<String>> entry : shown.entrySet()) {
			String html = transcriptOf((Part) hostilePart(entry.getKey()));
			assertShownAsText(html, entry.getValue());
		}
	}

	/** The same for the message of the user, the context of the turn and the name of the model. */
	public void testTranscriptShowsTextsOfTheTurnAsText() {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentExecution run = newRun(store, "turns-hostile");
		ConversationLog log = new ConversationLog();
		com.top_logic.ai.core.session.Turn turn = log.startTurn();
		turn.setModel(hostile("model"));
		turn.setTurnContext(hostile("context"));
		turn.setUserParts(List.of(new Part.TextPart("q", Instant.now(), hostile("question"))));
		log.completeTurn();
		store.writeTurns(run, ConversationLogSerializer.toDtos(log.turns()));

		assertShownAsText(transcriptHtml(reread(run)), Set.of("model", "context", "question"));
		assertEquals("The recorded text is unchanged.", hostile("question"),
			store.turnsOf(run).get(0).getQuestion());
	}

	private static void assertShownAsText(String html, Set<String> names) {
		assertFalse(html, html.contains("errorFragmentContainer"));
		assertFalse("Markup of a text is markup: " + html, html.contains("<img"));
		assertFalse("An invisible character is not named: " + html, html.contains(INVISIBLE));
		for (String name : names) {
			assertTrue(name + " is not shown as text: " + html,
				html.contains(TagUtil.encodeXML("<img src=x onerror=" + name + "()>") + "U+202E"));
		}
	}

	/** A text with markup and a character that turns the writing direction. */
	private static String hostile(String name) {
		return "<img src=x onerror=" + name + "()>" + INVISIBLE + "\"'";
	}

	/** A part of the given kind, each of its texts being the {@link #hostile(String)} one of its name. */
	private static Object hostilePart(Class<?> type) throws ReflectiveOperationException {
		RecordComponent[] components = type.getRecordComponents();
		Object[] values = new Object[components.length];
		for (int n = 0; n < components.length; n++) {
			values[n] = hostileValue(components[n]);
		}
		return type.getDeclaredConstructor(
			Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new)).newInstance(values);
	}

	private static Object hostileValue(RecordComponent component) {
		Class<?> type = component.getType();
		String name = component.getName();
		if (type == String.class) {
			return hostile(name);
		}
		if (type == Instant.class) {
			return Instant.now();
		}
		if (type == int.class) {
			return Integer.valueOf(1);
		}
		if (type == long.class) {
			return Long.valueOf(1);
		}
		if (type == boolean.class) {
			return Boolean.FALSE;
		}
		if (type.isEnum()) {
			return type.getEnumConstants()[0];
		}
		if (type == TokenUsage.class) {
			return TokenUsage.EMPTY;
		}
		if (type == List.class) {
			return switch (name) {
				case "options" -> List.of(hostile(name));
				case "childParts" -> List.of(new Part.TextPart("child", Instant.now(), hostile("text")));
				default -> List.of();
			};
		}
		return null;
	}

	/** The transcript of a run whose only turn holds the given part. */
	private static String transcriptOf(Part part) {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentExecution run = newRun(store, "turns-transcript-" + part.id());
		ConversationLog log = new ConversationLog();
		com.top_logic.ai.core.session.Turn turn = log.startTurn();
		turn.setUserParts(List.of());
		turn.addAssistantPart(part);
		log.completeTurn();
		store.writeTurns(run, ConversationLogSerializer.toDtos(log.turns()));
		return transcriptHtml(reread(run));
	}

	/** The derived attribute {@code transcriptHtml} of the given run, as the agent activity monitor shows it. */
	private static String transcriptHtml(AgentExecution run) {
		SearchExpression macro = (SearchExpression) run.tValueByName(AgentExecution.TRANSCRIPT_HTML_ATTR);
		return MacroEvaluation.toHtml(run, macro);
	}

	/**
	 * Writing the turns of a run again, as a run that goes on does, updates the turns that changed,
	 * adds the new ones, and keeps the rating the user gave meanwhile.
	 */
	public void testRewriteUpdatesTurnsAndKeepsRating() throws IOException {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentExecution run = newRun(store, "turns-rewrite");
		store.writeTurns(run, List.of(turn("rw-1", 1, "First?", "One.", false), turn("rw-2", 2, "Second?", "", false)));
		run = reread(run);
		Turn first = store.turnsOf(run).get(0);
		store.rateTurn(first, TurnRating.UP, "good");

		List<PersistedTurn> later = List.of(
			turn("rw-1", 1, "First?", "One.", false),
			turn("rw-2", 2, "Second?", "Two.", true),
			turn("rw-3", 3, "Third?", "Three.", false));
		store.writeTurns(run, later);
		run = reread(run);

		List<Turn> rows = store.turnsOf(run);
		assertEquals(3, rows.size());
		assertEquals("Two.", rows.get(1).getAnswer());
		assertEquals("Third?", rows.get(2).getQuestion());
		assertEquals("The rating is the user's, writing the run's turns keeps it.",
			TurnRating.UP, AgentExecutionStore.ratingOf(rows.get(0)));
		assertEquals("good", rows.get(0).getRatingNote());
		assertEquals(json(later), json(store.readTurns(run)));

		// A turn the run no longer holds goes.
		store.writeTurns(run, later.subList(0, 2));
		assertEquals(2, store.turnsOf(reread(run)).size());
	}

	/**
	 * Cutting a conversation back deletes the turns after the cut, a run left without a turn goes
	 * with them, and so do their ratings.
	 */
	public void testTruncateDeletesTurnsAndEmptyRuns() {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, null, "turns-truncate");
		AgentExecution first = store.beginExecution(session, "turns-truncate-1", "agent", MODEL, PROVIDER, null);
		store.writeTurns(first, List.of(turn("tr-1", 1, "One?", "1", false), turn("tr-2", 2, "Two?", "2", false)));
		AgentExecution second = store.beginExecution(session, "turns-truncate-2", "agent", MODEL, PROVIDER, null);
		store.writeTurns(second, List.of(turn("tr-3", 3, "Three?", "3", false)));
		HistoryUtils.updateSessionRevision();
		List<Turn> before = store.conversationTurns(session);
		assertEquals(3, before.size());
		store.rateTurn(before.get(2), TurnRating.DOWN, null);

		int removed = store.truncateConversation(session, 1);
		HistoryUtils.updateSessionRevision();

		assertEquals(2, removed);
		List<Turn> after = store.conversationTurns(session);
		assertEquals(1, after.size());
		assertEquals("tr-1", after.get(0).getTurnId());
		assertNotNull("The run that keeps a turn stays.", store.findExecutionByRunId("turns-truncate-1"));
		assertNull("A run without a turn is deleted.", store.findExecutionByRunId("turns-truncate-2"));
		assertFalse("The turns of a deleted run are deleted with it.", before.get(2).tValid());
		assertFalse("A turn after the cut is deleted.", before.get(1).tValid());
	}

	/**
	 * A rating sets value, note and time; withdrawing it clears all three. Neither touches the parts
	 * of the turn.
	 */
	public void testRateAndWithdraw() {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentExecution run = newRun(store, "turns-rate");
		store.writeTurns(run, List.of(turn("ra-1", 1, "Rate me?", "Sure.", true)));
		Turn row = store.turnsOf(reread(run)).get(0);
		String content = row.getContent();
		assertNotNull(content);

		store.rateTurn(row, TurnRating.DOWN, "too short");
		HistoryUtils.updateSessionRevision();
		assertEquals(TurnRating.DOWN, AgentExecutionStore.ratingOf(row));
		assertEquals("too short", row.getRatingNote());
		assertNotNull(row.getRatedAt());
		assertEquals("A rating does not change the parts of the turn.", content, row.getContent());
		assertEquals("Sure.", row.getAnswer());
		assertTrue("A rated turn is found by an evaluation.", ratedTurns().contains(row));

		store.rateTurn(row, null, null);
		HistoryUtils.updateSessionRevision();
		assertNull(row.getRating());
		assertNull(row.getRatingNote());
		assertNull(row.getRatedAt());
		assertEquals(content, row.getContent());
		assertFalse(ratedTurns().contains(row));
	}

	private static Collection<?> ratedTurns() {
		Object result = TLScriptExecutor.compile(RATED_TURNS).executeWith(Args.none());
		return result instanceof Collection<?> collection ? collection : List.of();
	}

	private static AgentExecution newRun(AgentExecutionStore store, String runId) {
		AgentSession session = store.createSession(SessionKind.CHAT, null, runId);
		return store.beginExecution(session, runId, "agent", MODEL, PROVIDER, null);
	}

	private static AgentExecution reread(AgentExecution run) {
		HistoryUtils.updateSessionRevision();
		return run;
	}

	/** A turn with a question, an answer, a tool call and, if asked for, a source. */
	private static PersistedTurn turn(String id, int number, String question, String answer, boolean withSource) {
		PersistedTurn turn = PersistedTurn.create()
			.setId(id)
			.setTurnNumber(number)
			.setTimestamp(1000L * number)
			.setModel(MODEL)
			.setProvider(PROVIDER)
			.setUsage(TokenUsageDto.create()
				.setInputTokens(100)
				.setOutputTokens(20)
				.setThinkingTokens(5)
				.setCacheReadTokens(30)
				.setCacheWriteTokens(7))
			.setTurnContext("context of " + id)
			.addUserPart(PersistedPart.create()
				.setId(id + "-u")
				.setType("text")
				.setTextData(TextPartDto.create().setText(question)))
			.addAssistantPart(PersistedPart.create()
				.setId(id + "-call")
				.setType("tool_call")
				.setToolCallData(ToolCallPartDto.create()
					.setToolName("search")
					.setArgsJson("{\"q\":\"" + id + "\"}")
					.setStatus("DONE")
					.setResult("found")
					.setDurationMs(12)));
		if (!answer.isEmpty()) {
			turn.addAssistantPart(PersistedPart.create()
				.setId(id + "-a")
				.setType("text")
				.setTextData(TextPartDto.create().setText(answer)));
		}
		if (withSource) {
			turn.addSource(ReadSourceDto.create()
				.setKind("web")
				.setId("src-" + id)
				.setTitle("A page")
				.setUrl("https://example.com/" + id));
		}
		return turn;
	}

	private static List<String> json(List<PersistedTurn> turns) throws IOException {
		List<String> result = new ArrayList<>();
		for (PersistedTurn turn : turns) {
			StringW buffer = new StringW();
			try (JsonWriter json = new JsonWriter(buffer)) {
				turn.writeTo(json);
			}
			result.add(buffer.toString());
		}
		return result;
	}

	/**
	 * The suite, against a real knowledge base with the model and the store.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestTurnRecording.class),
				ModelService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
