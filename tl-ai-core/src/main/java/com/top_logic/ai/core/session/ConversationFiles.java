/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.session;

import com.top_logic.basic.io.binary.BinaryData;

/**
 * The stored files that belong to a conversation.
 *
 * <p>
 * The files are read on behalf of the conversation, not of the account that is just signed in: what the
 * model is given of a conversation must be the same for everybody who continues it.
 * </p>
 *
 * @see ConversationLog#files()
 * @see com.top_logic.ai.core.execution.AgentExecutionStore#filesOf(com.top_logic.ai.core.execution.model.AgentSession)
 */
@FunctionalInterface
public interface ConversationFiles {

	/** The files of a conversation that has none. */
	ConversationFiles NONE = fileId -> null;

	/**
	 * The content of the file with the given identifier.
	 *
	 * @param fileId
	 *        The {@link Part.FilePart#fileId() identifier} of a file.
	 * @return The content, <code>null</code> if no file of this conversation has the identifier. That
	 *         holds for a deleted file as well as for one that belongs to another conversation.
	 */
	BinaryData file(String fileId);

}
