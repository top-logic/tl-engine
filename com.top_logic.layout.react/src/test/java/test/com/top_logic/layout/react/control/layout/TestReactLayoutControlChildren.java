/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.layout;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactLayoutControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests the exchange of the children of a {@link ReactLayoutControl} while it is displayed.
 */
@SuppressWarnings("javadoc")
public class TestReactLayoutControlChildren extends TestCase {

	/** Name of the state of {@link ReactStackControl#setFullLine(boolean)}. */
	private static final String FULL_LINE = "fullLine";

	/**
	 * A stack that hands out its own state, which is otherwise visible to the control only.
	 */
	private static final class StackProbe extends ReactStackControl {

		StackProbe(ReactContext context, List<? extends ReactControl> children) {
			super(context, children);
		}

		Object state(String key) {
			return getState(key);
		}

		Object children() {
			return getState(CHILDREN);
		}
	}

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * The children are reported in display order, following a replacement.
	 */
	public void testGetChildren() {
		ReactControl a = text("a");
		ReactControl b = text("b");
		StackProbe stack = new StackProbe(_context, List.of(a));
		List<ReactControl> children = stack.getChildren();
		assertEquals(List.of(a), children);

		stack.setChildren(List.of(b, a));

		assertEquals(List.of(b, a), stack.getChildren());
		assertEquals("The view follows the replacement.", List.of(b, a), children);
		assertEquals(List.of(b, a), stack.children());
		try {
			children.add(text("c"));
			fail("The children are changed through setChildren() only.");
		} catch (UnsupportedOperationException ex) {
			// Expected.
		}
	}

	/**
	 * A displayed container detaches a dropped child and attaches a new one; a child kept keeps
	 * its display state.
	 */
	public void testReplaceHandsOverDisplay() {
		ReactControl kept = text("kept");
		ReactControl dropped = text("dropped");
		StackProbe stack = new StackProbe(_context, List.of(kept, dropped));
		stack.attach();
		assertTrue(kept.isAttached());
		assertTrue(dropped.isAttached());

		ReactControl added = text("added");
		stack.setChildren(List.of(kept, added));

		assertTrue(kept.isAttached());
		assertTrue(added.isAttached());
		assertFalse("A dropped child is no longer displayed.", dropped.isAttached());
		assertFalse("A dropped child is not disposed, it may come back.", dropped.isDisposed());
	}

	/**
	 * A container that is not displayed does not display its new children.
	 */
	public void testReplaceWhileNotDisplayed() {
		StackProbe stack = new StackProbe(_context, List.of());
		ReactControl added = text("added");

		stack.setChildren(List.of(added));

		assertFalse(added.isAttached());
	}

	/**
	 * A stack spans the whole row of a form grid on request.
	 */
	public void testFullLine() {
		StackProbe stack = new StackProbe(_context, List.of());
		assertNull(stack.state(FULL_LINE));

		stack.setFullLine(true);

		assertEquals(Boolean.TRUE, stack.state(FULL_LINE));
	}

	private ReactControl text(String text) {
		return new ReactTextControl(_context, text);
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactLayoutControlChildren.class,
				TypeIndex.Module.INSTANCE, ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
