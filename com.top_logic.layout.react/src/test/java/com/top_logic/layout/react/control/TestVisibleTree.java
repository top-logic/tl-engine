/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import java.io.IOException;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.control.tabbar.TabDefinition;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests the {@link VisibleTree#lookup(ReactControl, String) lookup} of a value anchored at the
 * controls the user sees.
 */
public class TestVisibleTree extends TestCase {

	/** The key the tested values are anchored under. */
	private static final String KEY = "help";

	/** The React module of the controls standing for displayed content. */
	private static final String CONTENT_MODULE = "TestContent";

	private SSEUpdateQueue _queue;

	private ReactContext _context;

	private ReactDialogManagerControl _dialogs;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
		_dialogs = new ReactDialogManagerControl(_context);
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		super.tearDown();
	}

	/**
	 * Without a control anchoring a value, there is none.
	 */
	public void testNone() {
		ReactControl root = stack(content(null), content(null));
		display(root);
		assertNull(VisibleTree.lookup(root, KEY));
		assertNull("A window displays what its root control displays.", _queue.displayedValue(KEY));
	}

	/**
	 * A value anchored inside the part of the display another value describes wins, even where
	 * another branch of the display lies deeper in the control tree without being nested in a
	 * value of its own.
	 */
	public void testMostDeeplyNestedWins() {
		ReactControl editing = anchored(content(null), "orders/editing");
		ReactControl orders = anchored(stack(content(null), editing), "orders");
		ReactControl deepWithoutNesting = anchored(stack(stack(stack(content(null)))), "deep");
		ReactControl root = stack(orders, deepWithoutNesting);
		display(root);

		assertEquals("orders/editing", VisibleTree.lookup(root, KEY));
		assertEquals("orders/editing", _queue.displayedValue(KEY));
	}

	/**
	 * Of values equally deeply nested, the first in display order wins.
	 */
	public void testFirstOfEquallyNested() {
		ReactControl root = anchored(stack(anchored(content(null), "first"), anchored(content(null), "second")), "page");
		display(root);
		assertEquals("first", VisibleTree.lookup(root, KEY));
	}

	/**
	 * The content of a tab that is not selected does not count, although the tab bar keeps it.
	 */
	public void testHiddenTabDoesNotCount() {
		ReactTabBarControl tabs = new ReactTabBarControl(_context, null, List.of(
			new TabDefinition("first", "first", () -> anchored(content(null), "first"), null),
			new TabDefinition("second", "second", () -> content(null), null)), "first");
		ReactControl root = anchored(stack(tabs), "page");
		display(root);
		assertEquals("first", VisibleTree.lookup(root, KEY));

		tabs.selectTab("second");
		render(root);
		assertEquals("The hidden tab keeps its value out of the display.", "page", VisibleTree.lookup(root, KEY));

		tabs.selectTab("first");
		render(root);
		assertEquals("first", VisibleTree.lookup(root, KEY));
	}

	/**
	 * The topmost open dialog with a value wins over the dialogs below it and over the page.
	 */
	public void testTopmostDialogWins() {
		ReactControl root = stack(anchored(stack(content(null)), "page"), _dialogs);
		display(root);
		assertEquals("page", VisibleTree.lookup(root, KEY));

		DialogHandle first = open(root, anchored(content(null), "first-dialog"));
		assertEquals("first-dialog", VisibleTree.lookup(root, KEY));

		DialogHandle second = open(root, stack(content(null)));
		assertEquals("A dialog without a value leaves the decision to the dialog below it.", "first-dialog",
			VisibleTree.lookup(root, KEY));

		DialogHandle third = open(root, anchored(stack(content(null)), "third-dialog"));
		assertEquals("third-dialog", VisibleTree.lookup(root, KEY));

		third.close(DialogResult.cancelled());
		second.close(DialogResult.cancelled());
		first.close(DialogResult.cancelled());
		render(root);
		assertEquals("page", VisibleTree.lookup(root, KEY));
	}

	/**
	 * A dialog without a value leaves the decision to the page it was opened on.
	 */
	public void testDialogWithoutValue() {
		ReactControl root = stack(anchored(stack(content(null)), "page"), _dialogs);
		display(root);
		open(root, content(null));
		assertEquals("page", VisibleTree.lookup(root, KEY));
	}

	/**
	 * Anchoring {@code null} removes the value.
	 */
	public void testRemoveValue() {
		ReactControl control = anchored(content(null), "value");
		assertEquals("value", control.anchoredValue(KEY));
		control.anchorValue(KEY, null);
		assertNull(control.anchoredValue(KEY));
	}

	private DialogHandle open(ReactControl root, ReactControl content) {
		DialogHandle handle = _dialogs.openDialog(false, content, result -> {
			// No result to process.
		});
		render(root);
		return handle;
	}

	private void display(ReactControl root) {
		_queue.setRootControl(root);
		root.attach();
		render(root);
	}

	private ReactControl stack(ReactControl... children) {
		return new ReactStackControl(_context, List.of(children));
	}

	private ReactControl content(Object model) {
		return new ReactControl(_context, model, CONTENT_MODULE);
	}

	private static ReactControl anchored(ReactControl control, String value) {
		control.anchorValue(KEY, value);
		return control;
	}

	private static void render(ReactControl root) {
		try {
			root.write(new TagWriter());
		} catch (IOException ex) {
			throw new AssertionError("Rendering the page failed.", ex);
		}
	}

	/**
	 * The suite of tests, with the services the dialogs and tab bars resolve their labels with.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestVisibleTree.class),
				ResourcesModule.Module.INSTANCE));
	}

}
