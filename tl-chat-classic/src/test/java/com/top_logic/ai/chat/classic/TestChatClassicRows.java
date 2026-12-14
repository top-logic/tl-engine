/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import junit.framework.Test;

import com.top_logic.ai.chat.view.AbstractChatPageRowsTest;

/**
 * Tests the rows of the list of chats of the classic tab, {@code tl-chat-classic/chat.view.xml}.
 */
public class TestChatClassicRows extends AbstractChatPageRowsTest {

	@Override
	protected String viewPath() {
		return "/WEB-INF/views/tl-chat-classic/chat.view.xml";
	}

	/** See {@link AbstractChatPageRowsTest#suite(Class)}. */
	public static Test suite() {
		return suite(TestChatClassicRows.class);
	}

}
