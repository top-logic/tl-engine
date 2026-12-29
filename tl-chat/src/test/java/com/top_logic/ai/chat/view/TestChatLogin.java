/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.HashMap;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;

/**
 * The chat of a window states the account that is signed in now, not the one it was first
 * rendered for (#30109).
 *
 * <p>
 * A login in a window keeps its sub-session while the control tree is built anew. A chat control
 * that wrote down the visitor's anonymity kept showing the sign-in note to the account that had
 * just signed in. The state is therefore read from the acting account on every render
 * ({@link ChatControl#writeRenderState(java.util.function.BiConsumer)}).
 * </p>
 */
public class TestChatLogin extends BasicTestCase {

	private Person _previousPerson;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_previousPerson = window().getPerson();
	}

	@Override
	protected void tearDown() throws Exception {
		window().setPerson(_previousPerson);
		super.tearDown();
	}

	/** A chat first rendered for a visitor states the account that signed in afterwards. */
	public void testChatOfTheVisitorFollowsTheLogin() {
		window().setPerson(null);
		assertEquals("A visitor sees the sign-in note.", Boolean.FALSE,
			render().get(ChatControl.STATE_AUTHENTICATED));

		Person root = PersonManager.getManager().getRoot();
		window().setPerson(root);
		Map<String, Object> after = render();
		assertEquals("The account that signed in gets the composer.", Boolean.TRUE,
			after.get(ChatControl.STATE_AUTHENTICATED));
		assertEquals(root.getName(), after.get(ChatControl.STATE_USER_NAME));
	}

	/** A chat first rendered for an account states that the visitor is signed out after a logout. */
	public void testChatOfTheAccountFollowsTheLogout() {
		window().setPerson(PersonManager.getManager().getRoot());
		assertEquals(Boolean.TRUE, render().get(ChatControl.STATE_AUTHENTICATED));

		window().setPerson(null);
		assertEquals("A signed-out window shows the sign-in note again.", Boolean.FALSE,
			render().get(ChatControl.STATE_AUTHENTICATED));
	}

	private static TLSubSessionContext window() {
		return TLContextManager.getSubSession();
	}

	private static Map<String, Object> render() {
		Map<String, Object> state = new HashMap<>();
		ChatControl.writeRenderState(state::put);
		return state;
	}

	/** Test suite. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(new TestSuite(TestChatLogin.class));
	}

}
