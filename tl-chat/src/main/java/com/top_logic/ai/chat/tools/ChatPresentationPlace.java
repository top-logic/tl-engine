/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.tools;

import com.top_logic.ai.core.agent.PresentationPlace;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.tool.api.ToolExecutionContext;

/**
 * The {@link PresentationPlace} of a chat page: the channel the {@code present} tool writes, bounded
 * the same way.
 *
 * <p>
 * A page offering several such channels is answered with their names, since a tool showing what it
 * made names none.
 * </p>
 */
public final class ChatPresentationPlace implements PresentationPlace {

	/** The single instance. */
	public static final ChatPresentationPlace INSTANCE = new ChatPresentationPlace();

	private ChatPresentationPlace() {
		// Singleton.
	}

	@Override
	public String noPlace(ToolExecutionContext context) {
		return ChatPresentTool.noPlaceOnPage(context);
	}

	@Override
	public String show(Object value, ToolContext context) {
		return ChatPresentTool.showOnPage(value, "", context);
	}

}
