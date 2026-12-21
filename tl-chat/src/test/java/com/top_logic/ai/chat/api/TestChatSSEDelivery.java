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

import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.api.messages.RunStartedEvent;
import com.top_logic.ai.chat.api.messages.SignInDto;
import com.top_logic.ai.chat.api.messages.UserInteractionEvent;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.agent.approval.SignInRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.provider.I18NConstants;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.util.Resources;

/**
 * Drives {@link ChatSSEHandler} over its real delivery path - register, resolve through
 * {@link ChatEventHandlerRegistry}, buffer, flush, write - and asserts the frames that reach the
 * window's event stream.
 *
 * <p>
 * Only the last step is stubbed: the handler runs with its real scheduled flush task and a real
 * window, and each patch it would put on the window's queue is written into a {@link StringWriter}
 * instead, one {@code event: <name>} line per frame followed by the patch. The browser must keep
 * seeing the same frames, produced by the same lookup, in the same order.
 * </p>
 */
public class TestChatSSEDelivery extends TestCase {

	/** Generous enough for the handler's 50ms flush cycle on a loaded machine. */
	private static final long FLUSH_TIMEOUT_MS = 5000;

	private TaskProgressTracker _tracker;

	private StringWriter _wire;

	/** The patches the handler delivered, in their order. */
	private final List<String> _patches = new ArrayList<>();

	private ChatSSEHandler _handler;

	private ReactWindowRegistry _registry;

	@Override
	protected void setUp() {
		_tracker = new TaskProgressTracker();
		_wire = new StringWriter();
		_registry = new ReactWindowRegistry("test-session");
		_handler = newHandler(_tracker, "t1", Locale.ENGLISH);
		_handler.start();
	}

	/** A handler of window {@code w1} that writes its patches into {@link #_patches} and {@link #_wire}. */
	private ChatSSEHandler newHandler(TaskProgressTracker tracker, String token, Locale locale) {
		return new ChatSSEHandler(tracker, null, _registry, "w1", _registry.getOrCreateQueue("w1"), token, locale) {
			@Override
			void deliver(String patch) {
				synchronized (_patches) {
					_patches.add(patch);
				}
				_wire.write(render(patch));
			}
		};
	}

	@Override
	protected void tearDown() {
		_handler.stop();
		ChatEventHandlerRegistry.unregister(_handler);
	}

	/**
	 * A started handler is the one {@link ChatProcessor} resolves for its tracker, and the events
	 * routed to it that way - streaming text, a tool call, an approval, the run lifecycle - reach
	 * the wire as the same SSE frames as before the seam was extracted.
	 */
	public void testAgentEventsReachTheWire() throws InterruptedException {
		ChatEventHandler resolved = ChatEventHandlerRegistry.find(_tracker);
		assertSame("ChatProcessor must resolve the started SSE handler for its tracker.",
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

	/**
	 * The frame of a run's start carries the turn the run answers: its ID, by which the browser
	 * recognizes one it shows already, its number, its message and the mark.
	 */
	public void testRunStartedCarriesTheTurn() throws InterruptedException {
		ChatEventHandlerRegistry.find(_tracker).onRunStarted(
			new AgentEvent.RunStarted("run1", 0, Instant.now(), "claude-opus-5"),
			new ChatEventHandler.AnsweredTurn("turn-7", "Other", 2, true, true));

		awaitFrame("event: run_started");
		Map<String, Object> frame = frameData("run_started");
		assertEquals("turn-7", frame.get(RunStartedEvent.TURN_ID__PROP));
		assertEquals("Other", frame.get(RunStartedEvent.USER_TEXT__PROP));
		assertEquals(2, ((Number) frame.get(RunStartedEvent.TURN_NUMBER__PROP)).intValue());
		assertEquals(Boolean.TRUE, frame.get(RunStartedEvent.EDITED__PROP));
		assertEquals(Boolean.TRUE, frame.get(RunStartedEvent.FROM_USER__PROP));
	}

	/** The end-of-run notification reaches the wire. */
	public void testMessageCompleteReachesTheWire() throws InterruptedException {
		ChatEventHandlerRegistry.find(_tracker).sendMessageComplete(MessageCompleteEvent.create()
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
		ChatEventHandler resolved = ChatEventHandlerRegistry.find(_tracker);
		resolved.onEvent(new AgentEvent.TextDelta("run1", 1, Instant.now(), "Die Hauptstadt ist"));
		resolved.onEvent(new AgentEvent.TextDelta("run1", 1, Instant.now(), " L"));
		resolved.sendMessageComplete(MessageCompleteEvent.create()
			.setContentText("Die Hauptstadt ist Lissabon."));

		String wire = awaitFrame("event: message_complete");
		assertFrames(wire, "event: text_delta", "event: text_delta", "event: message_complete");
	}

	/** A provider error keeps its place in the stream too. */
	public void testProviderErrorKeepsItsPlace() throws InterruptedException {
		ChatEventHandler resolved = ChatEventHandlerRegistry.find(_tracker);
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
		ChatEventHandler resolved = ChatEventHandlerRegistry.find(_tracker);
		ThreadContext.inSystemContext(TestChatSSEDelivery.class, () -> {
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
	 * the window the stream was opened for, although the frame is written by a worker without a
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

		TaskProgressTracker tracker = new TaskProgressTracker();
		UserInteractionStore store = new UserInteractionStore();
		ChatProcessor.AIProcessingState run = new ChatProcessor.AIProcessingState();
		run.setUserInteractionStore(store);
		tracker.addProcessingState("run1", run);
		ChatSSEHandler window = newHandler(tracker, "t2", Locale.GERMAN);
		window.start();
		try {
			store.createSignInRequest(
				new SignInRequest("events", service, null, SignInRequest.METHOD_TOKEN, agent),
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

		assertNull("A stopped handler must not be resolved for its tracker.",
			ChatEventHandlerRegistry.find(_tracker));
		_handler.sendMessageComplete(MessageCompleteEvent.create().setContentText("late"));
		Thread.sleep(3 * 50);
		assertEquals("A stopped handler must not write to its window any more.",
			written, _wire.toString().length());
	}

	/** Suite providing the resources the message of a provider error is resolved with. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestChatSSEDelivery.class, ResourcesModule.Module.INSTANCE, ThreadContextManager.Module.INSTANCE, ChatThreads.Module.INSTANCE));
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
			assertTrue("Missing SSE frame '" + frame + "' (in order) on the wire:\n" + wire,
				found >= 0);
			position = found + frame.length();
		}
	}
}
