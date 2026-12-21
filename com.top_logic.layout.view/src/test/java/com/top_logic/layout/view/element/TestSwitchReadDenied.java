/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.SwitchElement.SwitchCase;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.ReadDenied;

/**
 * Tests that a {@link ReactSwitchControl} whose case test reads a value the user must not read
 * ({@link ReadDenied}) shows nothing - neither a case nor the {@code <default>}, which might be the
 * permissive branch.
 */
public class TestSwitchReadDenied extends TestCase {

	private DefaultViewChannel _value;

	private ViewContext _context;

	/** How often the {@code <default>} content was built. */
	private int _defaultBuilt;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_value = new DefaultViewChannel("value");
		// The control is never attached and observes no object, so the window reports no model
		// scope.
		_context = new DefaultViewContext(new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test")) {
			@Override
			public ModelScope getModelScope() {
				return null;
			}
		});
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		_value = null;
		super.tearDown();
	}

	/**
	 * A test reading a value the user may not read shows nothing, not the {@code <default>}.
	 */
	public void testDeniedTestShowsNothing() {
		ReactSwitchControl control = switchControl(answering(null));

		assertTrue("A denied test shows nothing.", control.isHidden());
		assertEquals("The default is not built.", 0, _defaultBuilt);
	}

	/**
	 * A test that does not hold - and reads nothing denied - shows the {@code <default>}.
	 */
	public void testFailingTestShowsTheDefault() {
		_value.set("readable");
		ReactSwitchControl control = switchControl(answering(Boolean.FALSE));

		assertFalse("Without a matching case, the default is shown.", control.isHidden());
		assertEquals(1, _defaultBuilt);
	}

	/**
	 * The switch leaves the empty branch of a denied test when its input changes to a value the
	 * test can decide on.
	 */
	public void testLeavesTheDeniedBranch() {
		_value.set("denied");
		ReactSwitchControl control = switchControl(answering(null));
		assertTrue(control.isHidden());

		_value.set("readable");
		assertFalse("The default is shown for the readable value.", control.isHidden());
		assertEquals(1, _defaultBuilt);
	}

	private ReactSwitchControl switchControl(Function<Object, Object> test) {
		UIElement defaultContent = context -> {
			_defaultBuilt++;
			return new ReactTextControl(context, "default", null);
		};
		return new ReactSwitchControl(_context, _value, List.of(new SwitchCase(null, test, List.of())),
			List.of(defaultContent), Set.of(), false);
	}

	/**
	 * A test reading a value the user must not read for the input value {@code "denied"} or
	 * {@code null}, answering the given result otherwise.
	 */
	private static Function<Object, Object> answering(Object result) {
		return input -> {
			if (input == null || "denied".equals(input)) {
				throw ReadDenied.INSTANCE;
			}
			return result;
		};
	}

	/**
	 * Suite starting the resource bundles the controls are built with.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestSwitchReadDenied.class, TypeIndex.Module.INSTANCE,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
