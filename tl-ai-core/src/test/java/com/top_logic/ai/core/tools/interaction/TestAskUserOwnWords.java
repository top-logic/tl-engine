/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.interaction;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.core.interaction.Answer;
import com.top_logic.ai.core.interaction.Interactions;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * That a choice question of {@code askUser} takes an answer in the user's own words, and that the
 * agent gets it marked as such (#679).
 */
public class TestAskUserOwnWords extends BasicTestCase {

	private static Person anna;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-own-words");
		}
	}

	private static final String OPTIONS = "[\"Monthly\", \"Quarterly\", \"Yearly\"]";

	private final AskUserTool _tool = new AskUserTool();

	/**
	 * The point of the ticket: options that do not fit no longer leave the user only "skip". What
	 * they wrote reaches the agent, and cannot be taken for one of the labels.
	 */
	public void testOwnWordsInsteadOfAnOption() throws Exception {
		String answer = askAndAnswer(Boolean.FALSE, "", "Every two weeks, on Fridays");

		assertEquals("The user picked none of the offered options and answered in their own words:\n"
			+ "Every two weeks, on Fridays", answer);
	}

	/** In a multi select the picked options and the own words arrive side by side. */
	public void testOwnWordsBesideThePickedOptions() throws Exception {
		String answer = askAndAnswer(Boolean.TRUE, "Monthly, Yearly", "and a summary in December");

		assertEquals("The user picked: Monthly, Yearly\n"
			+ "In addition, the user wrote in their own words:\n"
			+ "and a summary in December", answer);
	}

	/** A picked option alone is answered exactly as before. */
	public void testPickedOptionIsUnchanged() throws Exception {
		assertEquals("Quarterly", askAndAnswer(Boolean.FALSE, "Quarterly", null));
	}

	/**
	 * Asks a choice question on a thread of its own, as the agent does, and answers it from this one,
	 * as the chat servlet does.
	 */
	private String askAndAnswer(Boolean multiSelect, String picked, String ownWords) throws Exception {
		UserInteractionStore store = new UserInteractionStore();
		ToolContext context = RecordedAsking.contextOf(anna);
		CompletableFuture<String> asking = new CompletableFuture<>();
		Thread agent = new Thread(() -> {
			try (UserInteractionStoreBinding.Binding binding = UserInteractionStoreBinding.bind(store)) {
				asking.complete(_tool.askUser("How often should the report run?", "Schedule", "choice",
					OPTIONS, multiSelect, context));
			} catch (RuntimeException ex) {
				asking.completeExceptionally(ex);
			}
		}, "TestAskUserOwnWords-agent");
		agent.setDaemon(true);
		agent.start();
		try {
			UserInteractionRequest pending = awaitPending(store);
			assertTrue(Interactions.answer(pending.getId(), anna, new Answer.Reply(picked, ownWords)));
			return asking.get(10, TimeUnit.SECONDS);
		} finally {
			agent.interrupt();
		}
	}

	private static UserInteractionRequest awaitPending(UserInteractionStore store)
			throws InterruptedException, TimeoutException {
		long deadline = System.currentTimeMillis() + Duration.ofSeconds(10).toMillis();
		while (System.currentTimeMillis() < deadline) {
			for (UserInteractionRequest pending : store.getPendingRequests()) {
				return pending;
			}
			Thread.sleep(20);
		}
		throw new TimeoutException("No question was registered within 10 s.");
	}

	/** The suite, on a knowledge base with persons and the execution store. */
	public static Test suite() {
		return RecordedAsking.suite(TestAskUserOwnWords.class);
	}
}
