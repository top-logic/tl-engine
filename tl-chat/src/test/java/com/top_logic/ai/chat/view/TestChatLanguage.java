/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.util.TLContext;

/**
 * The chat speaks the language the session has now, not the one it had when the chat was first
 * rendered (Gitea #662).
 *
 * <p>
 * A chat control lives as long as the window's tree, so a language captured in its constructor would
 * stay in force until the next login: a switch in the account menu would leave the chat in the
 * old language, while the rest of the window followed the new one.
 * </p>
 */
public class TestChatLanguage extends BasicTestCase {

	/** A language switched after the first render reaches the next one. */
	public void testTheNextRenderSpeaksTheSwitchedLanguage() {
		TLContext context = TLContext.getContext();
		Locale previous = context.getCurrentLocale();
		try {
			context.setCurrentLocale(Locale.GERMAN);
			assertEquals("de", render().get(ChatControl.STATE_LANGUAGE));

			context.setCurrentLocale(Locale.ENGLISH);
			assertEquals("A render re-reads the language chosen since.", "en", render().get(ChatControl.STATE_LANGUAGE));
		} finally {
			context.setCurrentLocale(previous);
		}
	}

	private static Map<String, Object> render() {
		Map<String, Object> state = new HashMap<>();
		ChatControl.writeRenderState(state::put);
		return state;
	}

	/** Test suite. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(new TestSuite(TestChatLanguage.class));
	}

}
