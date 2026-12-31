/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.interaction;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import junit.framework.TestCase;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionOption;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.Tool;

/**
 * The options of {@code askUser} in every form a model writes them, through the tool as an agent calls
 * it: each option reaches the question, and a call whose options cannot be read asks nothing.
 */
public class TestAskUserOptions extends TestCase {

	private static final List<InteractionOption> LABELS =
		List.of(new InteractionOption("Monthly", null), new InteractionOption("Yearly", null));

	private static final List<InteractionOption> DESCRIBED =
		List.of(new InteractionOption("Monthly", "Twelve \"small\" ones"), new InteractionOption("Yearly", null));

	private final Tool _tool = AnnotatedTools.from(new AskUserTool()).get(0);

	/** The array itself, although the parameter is declared as text. */
	public void testAnArrayOfStrings() throws Exception {
		assertEquals(LABELS, asked(List.of("Monthly", "Yearly")));
	}

	/** The array itself with an object per option. */
	public void testAnArrayOfObjects() throws Exception {
		assertEquals(DESCRIBED, asked(List.of(
			Map.of("label", "Monthly", "description", "Twelve \"small\" ones"), Map.of("label", "Yearly"))));
	}

	/** The JSON text the parameter describes, with strings. */
	public void testATextWithStrings() throws Exception {
		assertEquals(LABELS, asked("[\"Monthly\", \"Yearly\"]"));
	}

	/** The JSON text the parameter describes, with an object per option. */
	public void testATextWithObjects() throws Exception {
		assertEquals(DESCRIBED, asked("[{\"label\":\"Monthly\",\"description\":\"Twelve \\\"small\\\" ones\"},"
			+ "{\"label\":\"Yearly\"}]"));
	}

	/** Nobody is asked an open question in place of a choice. */
	public void testOptionsThatCannotBeReadAreAnError() throws Exception {
		for (Object options : new Object[] { "[Monthly, Yearly]", "Monthly, Yearly", "[\"Monthly\", {\"label\":",
			"[\"Monthly\", {\"title\":\"Yearly\"}]", List.of("Monthly", Map.of("title", "Yearly")),
			Map.of("label", "Monthly"), "", "[]", List.of() }) {
			assertRefused(String.valueOf(options), choice(options));
		}
		assertRefused("no options", choice(null));
	}

	/** A question for a text needs no options. */
	public void testATextQuestionNeedsNoOptions() throws Exception {
		Map<String, Object> arguments = choice(null);
		arguments.put("type", "text");
		assertEquals(List.of(), asked(arguments));
	}

	private void assertRefused(String message, Map<String, Object> arguments) throws Exception {
		UserInteractionStore store = new UserInteractionStore();
		String answer;
		try {
			answer = call(store, arguments).get(5, TimeUnit.SECONDS);
		} finally {
			store.getPendingRequests().forEach(
				pending -> store.end(pending.getId(), InteractionAnswer.resolved("", null, null, "test"), null));
		}
		assertTrue(message + ": " + answer, answer.startsWith("error: The user was not asked"));
		assertTrue(message + ": " + answer, answer.contains("[{\"label\":\"Option A\""));
	}

	private List<InteractionOption> asked(Object options) throws Exception {
		return asked(choice(options));
	}

	/** The options of the question the call asks. */
	private List<InteractionOption> asked(Map<String, Object> arguments) throws Exception {
		UserInteractionStore store = new UserInteractionStore();
		CompletableFuture<String> answer = call(store, arguments);
		long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
		while (System.nanoTime() < deadline) {
			for (UserInteractionRequest pending : store.getPendingRequests()) {
				store.end(pending.getId(), InteractionAnswer.resolved("Monthly", null, null, "test"), null);
				assertEquals("Monthly", answer.get(10, TimeUnit.SECONDS));
				return pending.getOptions();
			}
			if (answer.isDone()) {
				fail("Nobody was asked: " + answer.get());
			}
			Thread.sleep(20);
		}
		throw new AssertionError("No question was registered.");
	}

	/** Calls the tool on a thread of its own, as an agent does. */
	private CompletableFuture<String> call(UserInteractionStore store, Map<String, Object> arguments) {
		CompletableFuture<String> result = new CompletableFuture<>();
		Thread agent = new Thread(() -> {
			try (UserInteractionStoreBinding.Binding binding = UserInteractionStoreBinding.bind(store)) {
				result.complete(_tool.execute(arguments, ToolContext.unrestricted()).text());
			} catch (Exception ex) {
				result.completeExceptionally(ex);
			}
		}, "TestAskUserOptions-agent");
		agent.setDaemon(true);
		agent.start();
		return result;
	}

	private static Map<String, Object> choice(Object options) {
		Map<String, Object> arguments = new HashMap<>();
		arguments.put("question", "How often should the report run?");
		arguments.put("header", "Schedule");
		arguments.put("type", "choice");
		arguments.put("options", options);
		return arguments;
	}

}
