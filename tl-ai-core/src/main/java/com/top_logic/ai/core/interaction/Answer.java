/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.interaction;

/**
 * The answer of a person to what a run asks, see {@link Interactions#answer(String,
 * com.top_logic.knowledge.wrap.person.Person, Answer)}.
 *
 * <p>
 * An approval takes {@link Approve}, {@link ApproveForConversation} or {@link Decline}; a question
 * or a choice takes {@link Reply}. An answer that does not fit the kind of the request is refused.
 * </p>
 */
public sealed interface Answer {

	/** Approves the tool call once. */
	record Approve() implements Answer {
		// Plain data.
	}

	/** Approves the tool of the call for the rest of the conversation. */
	record ApproveForConversation() implements Answer {
		// Plain data.
	}

	/**
	 * Declines the tool call.
	 *
	 * @param comment
	 *        Why the call is declined; the model reads it. May be <code>null</code>.
	 */
	record Decline(String comment) implements Answer {
		// Plain data.
	}

	/**
	 * Answers a question or a choice.
	 *
	 * @param text
	 *        The answer to a question, or the picked labels of a choice; may be empty when the
	 *        person only wrote in their own words.
	 * @param ownWords
	 *        What the person wrote in their own words for a choice, or <code>null</code>.
	 */
	record Reply(String text, String ownWords) implements Answer {
		// Plain data.
	}
}
