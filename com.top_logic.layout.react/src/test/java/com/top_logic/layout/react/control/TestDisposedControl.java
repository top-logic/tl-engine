/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that a {@link ReactControl#isDisposed() disposed} {@link ReactControl} is detached for good.
 */
public class TestDisposedControl extends TestCase {

	private final List<String> _calls = new ArrayList<>();

	private SSEUpdateQueue _queue;

	private ReactControl _child;

	private ReactControl _control;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		DefaultReactContext context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
		_child = new ReactStackControl(context, List.of());
		_control = new ReactStackControl(context, List.of(_child));
		_control.addAttachListener(() -> _calls.add("attach"));
		_control.addDetachListener(() -> _calls.add("detach"));
	}

	/**
	 * Attaching a control that was disposed while it was displayed does nothing: neither the control
	 * nor its children come back, and the client cannot address them.
	 */
	public void testAttachAfterDisposal() {
		_control.attach();
		_control.cleanupTree();
		assertEquals(List.of("attach", "detach"), _calls);

		_control.attach();

		assertDetachedForGood();
		assertEquals(List.of("attach", "detach"), _calls);
	}

	/**
	 * Attaching a control that was disposed before it was displayed does nothing either.
	 */
	public void testAttachDisposedBeforeDisplay() {
		_control.cleanupTree();

		_control.attach();

		assertDetachedForGood();
		assertEquals(List.of(), _calls);
	}

	private void assertDetachedForGood() {
		assertTrue(_control.isDisposed());
		assertFalse(_control.isAttached());
		assertFalse(_child.isAttached());
		assertNull(_queue.getControl(_control.getID()));
		assertNull(_queue.getControl(_child.getID()));
	}

}
