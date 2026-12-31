/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.util.List;
import java.util.Locale;

import junit.framework.TestCase;

import com.top_logic.ai.chat.api.messages.InteractionOptionDto;
import com.top_logic.ai.chat.api.messages.UserInteractionEvent;
import com.top_logic.ai.core.agent.approval.InteractionOption;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;

/**
 * Verifies that the options {@link InteractionOption#parseAll(String)} reads reach the
 * {@link DtoMapper#toUserInteractionEvent(UserInteractionRequest, Locale) event} regardless of whether
 * the model emitted them as a JSON array of bare strings ({@code ["A","B"]}) or as a JSON array of
 * objects ({@code [{"label":"A"}]}).
 */
public class TestInteractionOptions extends TestCase {

	private static UserInteractionRequest choiceRequest(String options) {
		return new UserInteractionRequest(
			"interaction-test-1", "Shall I proceed with updating the tool?", "Approve", "choice",
			InteractionOption.parseAll(options), false, 0L, null);
	}

	/**
	 * String-array form as produced by the agent prompts, e.g.
	 * {@code askUser(type="choice", options=["Approve", "Revise"])}.
	 */
	public void testStringArrayOptions() {
		UserInteractionEvent event =
			DtoMapper.toUserInteractionEvent(choiceRequest("[\"Approve\", \"Revise\"]"), Locale.ENGLISH);

		List<InteractionOptionDto> options = event.getOptions();
		assertEquals("Both string options must be parsed into selectable options.", 2, options.size());
		assertEquals("Approve", options.get(0).getLabel());
		assertEquals("Revise", options.get(1).getLabel());
	}

	/** Object-array form as documented on the tool, e.g. {@code [{"label":"Approve"}]}. */
	public void testObjectArrayOptions() {
		UserInteractionEvent event = DtoMapper.toUserInteractionEvent(
			choiceRequest("[{\"label\":\"Approve\"},{\"label\":\"Revise\",\"description\":\"Change it\"}]"), Locale.ENGLISH);

		List<InteractionOptionDto> options = event.getOptions();
		assertEquals(2, options.size());
		assertEquals("Approve", options.get(0).getLabel());
		assertEquals("Revise", options.get(1).getLabel());
		assertEquals("Change it", options.get(1).getDescription());
	}

	/** A mixed array (strings and objects) must still yield one option per element. */
	public void testMixedOptions() {
		UserInteractionEvent event = DtoMapper.toUserInteractionEvent(
			choiceRequest("[\"Approve\", {\"label\":\"Revise\"}]"), Locale.ENGLISH);

		List<InteractionOptionDto> options = event.getOptions();
		assertEquals(2, options.size());
		assertEquals("Approve", options.get(0).getLabel());
		assertEquals("Revise", options.get(1).getLabel());
	}

	/** What cannot be read is reported and never leaves a card with fewer options than the model gave. */
	public void testUnreadableOptionsAreRefused() {
		for (String options : new String[] {
			"[\"Approve\", {\"label\":\"Revise\"}, {\"label\":", "not json", "[Approve, Revise]", "{\"label\":\"Approve\"}",
			"[\"Approve\", {\"name\":\"Revise\"}]", "[\"Approve\", \"\"]", "[\"Approve\", null]", "[\"Approve\"] or not" }) {
			try {
				List<InteractionOption> read = InteractionOption.parseAll(options);
				fail(options + " was read as " + read);
			} catch (IllegalArgumentException expected) {
				assertFalse(options, expected.getMessage().isBlank());
			}
		}
	}

	/** A question without options has none, whatever the model writes for "nothing". */
	public void testNoOptions() {
		for (String options : new String[] { null, "", " ", "null", "[]" }) {
			assertTrue(options, InteractionOption.parseAll(options).isEmpty());
		}
	}
}
