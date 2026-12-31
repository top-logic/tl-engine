/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.io.StringWriter;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.messages.ApprovalFieldDto;
import com.top_logic.ai.chat.api.messages.ApprovalFileDto;
import com.top_logic.ai.chat.api.messages.ApprovalPreviewDto;
import com.top_logic.ai.chat.api.messages.ApprovalRequiredEvent;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.MessageFileDto;
import com.top_logic.ai.chat.api.messages.MessageSentEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.api.messages.RunStartedEvent;
import com.top_logic.ai.chat.api.messages.SignInDto;
import com.top_logic.ai.chat.api.messages.UserInteractionEvent;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ChatRuns;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.tool.api.ApprovalPreview;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.agent.approval.SignInRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.provider.I18NConstants;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.session.Part;
import com.top_logic.util.Resources;

/**
 * Drives {@link ConversationFrames} over its real delivery path - observe, resolve through
 * {@link com.top_logic.ai.chat.layout.ConversationRuntime}, buffer, flush, hand to the sink - and
 * asserts the frames that reach the sink.
 *
 * <p>
 * Only the sink is a stand-in for the chat control: the encoder runs with its real scheduled flush
 * task, and each batch it delivers is written into a {@link StringWriter}, one
 * {@code event: <name>} line per frame followed by the batch. The browser must keep seeing the same
 * frames, produced by the same lookup, in the same order.
 * </p>
 */
public class TestConversationFramesDelivery extends TestCase {

	/** Generous enough for the handler's 50ms flush cycle on a loaded machine. */
	private static final long FLUSH_TIMEOUT_MS = 5000;

	private ConversationRuntime _runtime;

	private StringWriter _wire;

	/** The patches the handler delivered, in their order. */
	private final List<String> _patches = new ArrayList<>();

	private ConversationFrames _handler;

	@Override
	protected void setUp() {
		_runtime = ConversationRuntimes.detached();
		_wire = new StringWriter();
		_handler = newHandler(_runtime, Locale.ENGLISH);
		_handler.start();
	}

	/** An encoder that writes its batches into {@link #_patches} and {@link #_wire}. */
	private ConversationFrames newHandler(ConversationRuntime runtime, Locale locale) {
		return new ConversationFrames(runtime, null, locale, null, frames -> {
			String patch = "{\"frames\":[" + String.join(",", frames) + "]}";
			synchronized (_patches) {
				_patches.add(patch);
			}
			synchronized (_wire) {
				_wire.write(render(patch));
			}
			return true;
		});
	}

	@Override
	protected void tearDown() {
		_handler.stop();
	}

	/**
	 * A started encoder is one {@link ChatProcessor} resolves for its conversation, and the events
	 * routed to it that way - streaming text, a tool call, an approval, the run lifecycle - reach
	 * the wire as frames, in their order.
	 */
	public void testAgentEventsReachTheWire() throws InterruptedException {
		ChatEventHandler resolved = Observers.find(_runtime);
		assertSame("ChatProcessor must resolve the started encoder for its conversation.",
			_handler, resolved);

		for (AgentEvent event : List.of(
			new AgentEvent.RunStarted("run1", 0, Instant.now(), "claude-opus-5"),
			new AgentEvent.TurnStarted("run1", 1, Instant.now()),
			new AgentEvent.TextDelta("run1", 1, Instant.now(), "Hello"),
			new AgentEvent.ToolCallStarted("run1", 1, Instant.now(), "tc-1", "search", "{}", ToolMode.READ),
			new AgentEvent.ApprovalRequired("run1", 1, Instant.now(), "tc-2", "ar-1", "write", "{}",
				"Writes data", Duration.ofMinutes(30)),
			new AgentEvent.ApprovalResolved("run1", 1, Instant.now(), "tc-2", "ar-1",
				ApprovalOutcome.APPROVED, null, null))) {
			resolved.onEvent(event);
		}

		String wire = awaitFrame("event: approval_resolved");
		assertFrames(wire,
			"event: run_started",
			"event: turn_started",
			"event: text_delta",
			"event: tool_started",
			"event: approval_required",
			"event: approval_resolved");
		assertTrue("The streamed text must reach the wire.", wire.contains("Hello"));
		assertTrue("The tool name must reach the wire.", wire.contains("search"));
	}

	/** The frame of an approval says whether its tool asks at every call. */
	public void testAnApprovalSaysWhetherItsToolAsksAtEveryCall() throws InterruptedException {
		Observers.find(_runtime).onEvent(new AgentEvent.ApprovalRequired("run1", 1, Instant.now(), "tc-1", "ar-1",
			"send", "{}", "Sends data", ToolMode.EXTERNAL, null, Duration.ofMinutes(30), true));

		awaitFrame("event: approval_required");
		assertEquals(Boolean.TRUE,
			frameData("approval_required").get(ApprovalRequiredEvent.CONFIRM_EVERY_CALL__PROP));
	}

	/** The frame of an approval carries what the call sends, the text as it is and the labels resolved. */
	@SuppressWarnings("unchecked")
	public void testAnApprovalShowsWhatItsCallSends() throws InterruptedException {
		ResKey label = com.top_logic.ai.tool.api.I18NConstants.TOOL_CALL__TOOL.fill("send");
		String text = "<!-- hidden --> a\u202Eb";
		Observers.find(_runtime).onEvent(new AgentEvent.ApprovalRequired("run1", 1, Instant.now(), "tc-1", "ar-1",
			"send", "{}", "Sends data", ToolMode.EXTERNAL, null, Duration.ofMinutes(30), true,
			new ApprovalPreview(List.of(new ApprovalPreview.Field(label, text)),
				List.of(new ApprovalPreview.File("shot.png", 7, "image/png", "AgentFile:1", null),
					new ApprovalPreview.File("log.html", 9, "text/html", null, label)))));

		awaitFrame("event: approval_required");
		String shownLabel = Resources.getInstance().getString(label);
		Map<String, Object> preview =
			(Map<String, Object>) frameData("approval_required").get(ApprovalRequiredEvent.PREVIEW__PROP);
		assertEquals(List.of(Map.of(ApprovalFieldDto.LABEL__PROP, shownLabel, ApprovalFieldDto.TEXT__PROP, text)),
			preview.get(ApprovalPreviewDto.FIELDS__PROP));
		assertEquals("No title of its own", "", preview.get(ApprovalPreviewDto.TITLE__PROP));
		assertEquals("Leaves the application", Boolean.FALSE, preview.get(ApprovalPreviewDto.STAYS_INSIDE__PROP));
		assertTrue(DtoMapper.toApprovalPreviewDto(new ApprovalPreview(null, List.of(), List.of(), true), Locale.ENGLISH)
			.isStaysInside());
		List<Map<String, Object>> files = (List<Map<String, Object>>) preview.get(ApprovalPreviewDto.FILES__PROP);
		Map<String, Object> picture = (Map<String, Object>) files.get(0).get(ApprovalFileDto.FILE__PROP);
		assertEquals("AgentFile:1", picture.get(MessageFileDto.FILE_ID__PROP));
		assertEquals("", files.get(0).get(ApprovalFileDto.NOTE__PROP));
		Map<String, Object> log = (Map<String, Object>) files.get(1).get(ApprovalFileDto.FILE__PROP);
		assertEquals("", log.get(MessageFileDto.FILE_ID__PROP));
		assertEquals(9, ((Number) log.get(MessageFileDto.SIZE__PROP)).intValue());
		assertEquals(shownLabel, files.get(1).get(ApprovalFileDto.NOTE__PROP));
	}

	/**
	 * A live card has its texts in the language of the reader, whatever the language of the thread
	 * that writes the frames, also the card of a subagent.
	 */
	public void testALiveCardIsInTheLanguageOfTheReader() throws InterruptedException {
		ResKey label = com.top_logic.ai.tool.api.I18NConstants.TOOL_CALL__TOOL.fill("send");
		AgentEvent.ApprovalRequired asked = new AgentEvent.ApprovalRequired("run1", 1, Instant.now(), "tc-1", "ar-1",
			"send", "{}", "Sends data", ToolMode.EXTERNAL, null, Duration.ofMinutes(30), true,
			new ApprovalPreview(label, List.of(new ApprovalPreview.Field(label, "text")),
				List.of(new ApprovalPreview.File("log.html", 9, "text/html", null, label))));
		String english = Resources.getInstance(Locale.ENGLISH).getString(label);
		String german = Resources.getInstance(Locale.GERMAN).getString(label);
		assertFalse("The text differs between the languages.", english.equals(german));

		for (Locale reader : List.of(Locale.ENGLISH, Locale.GERMAN)) {
			ConversationRuntime runtime = ConversationRuntimes.detached();
			ConversationFrames handler = newHandler(runtime, reader);
			handler.start();
			try {
				synchronized (_wire) {
					_wire.getBuffer().setLength(0);
				}
				Observers.find(runtime).onEvent(asked);
				Observers.find(runtime).onEvent(new AgentEvent.DelegatedEvent("run1", 1, Instant.now(), "sa-1",
					"tc-0", asked));
				String wire = awaitFrame("event: delegation_event");

				String expected = reader == Locale.GERMAN ? german : english;
				String other = reader == Locale.GERMAN ? english : german;
				assertEquals("Title, label and note in each of the two cards: " + wire, 6, occurrences(wire, expected));
				assertEquals("No label in another language: " + wire, 0, occurrences(wire, other));
			} finally {
				handler.stop();
			}
		}
	}

	private static int occurrences(String text, String part) {
		return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
	}

	/**
	 * The frame of a run's start carries the turn the run answers: its ID, by which the browser
	 * recognizes one it shows already, its number, its message and the mark.
	 */
	public void testRunStartedCarriesTheTurn() throws InterruptedException {
		Observers.find(_runtime).onRunStarted(
			new AgentEvent.RunStarted("run1", 0, Instant.now(), "claude-opus-5"),
			new ChatEventHandler.AnsweredTurn("turn-7", "Other", 2, true, true, List.of()));

		awaitFrame("event: run_started");
		Map<String, Object> frame = frameData("run_started");
		assertEquals("turn-7", frame.get(RunStartedEvent.TURN_ID__PROP));
		assertEquals("Other", frame.get(RunStartedEvent.USER_TEXT__PROP));
		assertEquals(2, ((Number) frame.get(RunStartedEvent.TURN_NUMBER__PROP)).intValue());
		assertEquals(Boolean.TRUE, frame.get(RunStartedEvent.EDITED__PROP));
		assertEquals(Boolean.TRUE, frame.get(RunStartedEvent.FROM_USER__PROP));
	}

	/** The frame of a sent message carries the turn it opens with its files, and so does the run's start. */
	public void testMessageSentCarriesTheFiles() throws InterruptedException {
		ChatEventHandler.AnsweredTurn turn = new ChatEventHandler.AnsweredTurn("turn-7", "", 2, true, true,
			List.of(new Part.FilePart("part", Instant.now(), "AgentFile:7", null, "text/csv", 12)));
		ChatEventHandler window = Observers.find(_runtime);
		window.sendMessageSent(turn);
		window.onRunStarted(new AgentEvent.RunStarted("run1", 0, Instant.now(), "claude-opus-5"), turn);

		assertFrames(awaitFrame("event: run_started"), "event: message_sent", "event: run_started");
		Map<String, Object> frame = frameData(ConversationFrames.MESSAGE_SENT);
		assertEquals("turn-7", frame.get(MessageSentEvent.TURN_ID__PROP));
		assertEquals("", frame.get(MessageSentEvent.USER_TEXT__PROP));
		assertEquals(2, ((Number) frame.get(MessageSentEvent.TURN_NUMBER__PROP)).intValue());
		assertEquals(Boolean.TRUE, frame.get(MessageSentEvent.EDITED__PROP));
		Map<?, ?> file = (Map<?, ?>) ((List<?>) frame.get(MessageSentEvent.FILES__PROP)).get(0);
		assertEquals("AgentFile:7", file.get(MessageFileDto.FILE_ID__PROP));
		assertEquals("", file.get(MessageFileDto.NAME__PROP));
		assertEquals("text/csv", file.get(MessageFileDto.MEDIA_TYPE__PROP));
		assertEquals(12, ((Number) file.get(MessageFileDto.SIZE__PROP)).intValue());
		assertEquals(frame.get(MessageSentEvent.FILES__PROP),
			frameData(ConversationFrames.RUN_STARTED).get(RunStartedEvent.FILES__PROP));
	}

	/** The end-of-run notification reaches the wire. */
	public void testMessageCompleteReachesTheWire() throws InterruptedException {
		Observers.find(_runtime).sendMessageComplete(MessageCompleteEvent.create()
			.setContentHtml("<p>done</p>")
			.setContentText("done"));

		assertFrames(awaitFrame("event: message_complete"), "event: message_complete");
	}

	/**
	 * The end-of-run notification must not overtake the text it completes.
	 *
	 * <p>
	 * It used to be written straight to the stream while the deltas waited in the flush queue, so it
	 * arrived first and the browser - having closed the message on it - dropped every delta that
	 * followed. Every answer was rendered with its last fragment missing.
	 * </p>
	 */
	public void testMessageCompleteDoesNotOvertakeTheDeltas() throws InterruptedException {
		ChatEventHandler resolved = Observers.find(_runtime);
		resolved.onEvent(new AgentEvent.TextDelta("run1", 1, Instant.now(), "Die Hauptstadt ist"));
		resolved.onEvent(new AgentEvent.TextDelta("run1", 1, Instant.now(), " L"));
		resolved.sendMessageComplete(MessageCompleteEvent.create()
			.setContentText("Die Hauptstadt ist Lissabon."));

		String wire = awaitFrame("event: message_complete");
		assertFrames(wire, "event: text_delta", "event: text_delta", "event: message_complete");
	}

	/** A provider error keeps its place in the stream too. */
	public void testProviderErrorKeepsItsPlace() throws InterruptedException {
		ChatEventHandler resolved = Observers.find(_runtime);
		resolved.onEvent(new AgentEvent.TextDelta("run1", 1, Instant.now(), "Teil"));
		resolved.sendProviderError(ProviderErrorEvent.create()
			.setKind("OVERLOADED")
			.setErrorMessage("busy"));

		assertFrames(awaitFrame("event: provider_error"), "event: text_delta", "event: provider_error");
	}

	/**
	 * The message of a provider error reaches the wire in the language of the run that reported it,
	 * although the frame is written by a worker without a user.
	 */
	public void testProviderErrorInTheLanguageOfTheRun() throws InterruptedException {
		ResKey reason = I18NConstants.ERROR_PROVIDER_UNAVAILABLE__MODEL_PROVIDER_SECRET
			.fill("mistral-medium-latest", "mistral", ResKey.text("tl_mistral_api_key"));
		AgentEvent.ProviderError error = new AgentEvent.ProviderError("run1", 1, Instant.now(),
			ProviderException.Kind.NO_CREDENTIALS.name(), "logged text", reason);
		ChatEventHandler resolved = Observers.find(_runtime);
		ThreadContext.inSystemContext(TestConversationFramesDelivery.class, () -> {
			ThreadContextManager.getSubSession().setCurrentLocale(Locale.GERMAN);
			resolved.onEvent(error);
		});

		String german = Resources.getInstance(Locale.GERMAN).getString(reason);
		assertFalse("A thread without a user must not read German, or this test proves nothing.",
			german.equals(Resources.getInstance().getString(reason)));
		awaitFrame("event: provider_error");
		assertEquals(german, providerErrorMessage());
	}

	/**
	 * A sign-in card reaches the wire with the names of the agent and the service in the language of
	 * the window the encoder was started for, although the frame is written by a worker without a
	 * session.
	 */
	@SuppressWarnings("unchecked")
	public void testSignInCardInTheLanguageOfTheWindow() throws InterruptedException {
		ResKey service = ResKey.builder()
			.add(Locale.ENGLISH, "Events")
			.add(Locale.GERMAN, "Veranstaltungen")
			.build();
		ResKey agent = ResKey.builder()
			.add(Locale.ENGLISH, "Events agent")
			.add(Locale.GERMAN, "Veranstaltungsagent")
			.build();
		assertFalse("A thread without a user must not read German, or this test proves nothing.",
			"Veranstaltungen".equals(Resources.getInstance().getString(service)));

		ConversationRuntime runtime = ConversationRuntimes.detached();
		UserInteractionStore store = new UserInteractionStore();
		ChatProcessor.AIProcessingState run = new ChatProcessor.AIProcessingState();
		run.setCurrentTaskId("run1");
		run.setUserInteractionStore(store);
		ChatRuns.add(runtime, run);
		ConversationFrames window = newHandler(runtime, Locale.GERMAN);
		window.start();
		try {
			store.createSignInRequest(
				new SignInRequest("events", service, null, SignInRequest.METHOD_TOKEN, agent, false, false, null),
				"Veranstaltungsagent möchte Veranstaltungen nutzen.", "Anmeldung");

			awaitFrame("event: user_interaction");
			Map<String, Object> signIn =
				(Map<String, Object>) frameData("user_interaction").get(UserInteractionEvent.SIGN_IN__PROP);
			assertEquals("Veranstaltungen", signIn.get(SignInDto.LABEL__PROP));
			assertEquals("Veranstaltungsagent", signIn.get(SignInDto.AGENT__PROP));
		} finally {
			window.stop();
		}
	}

	/** The message of the first provider error frame on the wire. */
	private String providerErrorMessage() {
		return (String) frameData("provider_error").get(ProviderErrorEvent.ERROR_MESSAGE__PROP);
	}

	/** The data of the first frame of the given name on the wire. */
	@SuppressWarnings("unchecked")
	private Map<String, Object> frameData(String name) {
		List<String> patches;
		synchronized (_patches) {
			patches = new ArrayList<>(_patches);
		}
		for (String patch : patches) {
			try {
				for (Map<String, Object> frame : (List<Map<String, Object>>) ((Map<String, Object>) JSON
					.fromString(patch)).get("frames")) {
					if (name.equals(frame.get("event"))) {
						Object data = frame.get("data");
						return (Map<String, Object>) (data instanceof String text ? JSON.fromString(text) : data);
					}
				}
			} catch (Exception ex) {
				throw new AssertionError("A patch must be JSON: " + patch, ex);
			}
		}
		throw new AssertionError("No " + name + " frame on the wire:\n" + _wire);
	}

	/** A stopped handler writes nothing further and is no longer resolvable. */
	public void testStoppedHandlerIsSilent() throws InterruptedException {
		_handler.stop();
		int written = _wire.toString().length();

		assertNull("A stopped handler must not be resolved for its conversation.",
			Observers.find(_runtime));
		_handler.sendMessageComplete(MessageCompleteEvent.create().setContentText("late"));
		Thread.sleep(3 * 50);
		assertEquals("A stopped handler must not write to its window any more.",
			written, _wire.toString().length());
	}

	/** Suite providing the resources the message of a provider error is resolved with. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestConversationFramesDelivery.class, ResourcesModule.Module.INSTANCE, ThreadContextManager.Module.INSTANCE, ChatThreads.Module.INSTANCE));
	}

	/** One {@code event: <name>} line per frame of the patch, then the patch itself. */
	@SuppressWarnings("unchecked")
	private static String render(String patch) {
		StringBuilder text = new StringBuilder();
		try {
			for (Map<String, Object> frame : (List<Map<String, Object>>) ((Map<String, Object>) JSON
				.fromString(patch)).get("frames")) {
				text.append("event: ").append(frame.get("event")).append('\n');
			}
		} catch (Exception ex) {
			throw new AssertionError("A patch must be JSON: " + patch, ex);
		}
		return text.append(patch).append("\n\n").toString();
	}

	private String awaitFrame(String frame) throws InterruptedException {
		long deadline = System.currentTimeMillis() + FLUSH_TIMEOUT_MS;
		while (System.currentTimeMillis() < deadline) {
			String wire = _wire.toString();
			if (wire.contains(frame)) {
				return wire;
			}
			Thread.sleep(20);
		}
		return _wire.toString();
	}

	private static void assertFrames(String wire, String... frames) {
		int position = 0;
		for (String frame : frames) {
			int found = wire.indexOf(frame, position);
			assertTrue("Missing frame '" + frame + "' (in order) on the wire:\n" + wire,
				found >= 0);
			position = found + frame.length();
		}
	}
}
