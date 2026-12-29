/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.protocol.ShowShortcutsEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests {@link ShowShortcutsAction}, the action telling the browser to open the overview of the
 * keyboard shortcuts.
 */
public class TestShowShortcutsAction extends TestCase {

	/**
	 * A window queue remembering the events enqueued to it, without a browser connected.
	 */
	private static final class Window extends SSEUpdateQueue {

		final List<SSEEvent> _events = new ArrayList<>();

		@Override
		public void enqueue(SSEEvent event) {
			_events.add(event);
			super.enqueue(event);
		}
	}

	private final Window _window = new Window();

	/**
	 * Tests that the action sends the event opening the overview, and that the chain goes on with
	 * its value.
	 */
	public void testShowsOverview() {
		Object value = new Object();

		Object result = run(new ShowShortcutsAction(), value);

		assertSame("The chain continues with its value.", value, result);
		assertEquals(1, _window._events.size());
		assertTrue(_window._events.get(0) instanceof ShowShortcutsEvent);
	}

	/**
	 * Tests that a chain without a window to show the overview in goes on.
	 */
	public void testWithoutWindow() {
		Object value = new Object();
		ReactContext headless = new DefaultReactContext("", "test", null, new ReactWindowRegistry("test"));
		Object[] result = new Object[1];

		ViewActionChain.run(headless, List.of(new ShowShortcutsAction()), ActionArguments.of("value", value),
			done -> result[0] = done);

		assertSame(value, result[0]);
		assertTrue("Nothing is sent.", _window._events.isEmpty());
	}

	/**
	 * Tests that the action changes the view, so that it is refused inside a transaction.
	 */
	public void testChangesViewState() {
		assertTrue(new ShowShortcutsAction().changesViewState());
	}

	/** Runs the given action on the given value, returning the value the chain goes on with. */
	private Object run(ShowShortcutsAction action, Object value) {
		ReactContext context = new DefaultReactContext("", "test", _window, new ReactWindowRegistry("test"));
		Object[] result = new Object[1];
		ViewActionChain.run(context, List.of(action), ActionArguments.of("value", value), done -> result[0] = done);
		return result[0];
	}
}
