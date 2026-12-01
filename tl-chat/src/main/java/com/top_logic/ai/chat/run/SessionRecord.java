/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.Objects;

import com.top_logic.model.TLObject;

/**
 * The chat session a {@link HeadlessChatRun} is recorded in.
 *
 * <p>
 * Every run creates a session of its own, owned by the account it runs as, so that the run
 * appears in that account's chat history and can be opened and continued there.
 * </p>
 *
 * @param title
 *        The title of the session.
 * @param subject
 *        What the session is about, <code>null</code> for a session without a subject. Whoever may
 *        read the subject may be given access to the session by a role rule over its subject, so
 *        the transcript of a run that acts as another account is recorded about an object only on
 *        purpose. The object the run itself is about is
 *        {@link com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions#subject()}.
 */
public record SessionRecord(String title, TLObject subject) {

	/** Checks the title. */
	public SessionRecord {
		Objects.requireNonNull(title, "A recorded session needs a title.");
	}
}
