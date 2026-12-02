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
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.control.tabbar.TabDefinition;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that {@link AnchoredValueVisibility} shows a control exactly while its region displays a
 * value anchored under its key, following the display.
 */
public class TestAnchoredValueVisibility extends TestCase {

	private static final String KEY = "help";

	private SSEUpdateQueue _queue;

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		super.tearDown();
	}

	/**
	 * A region anchoring no value keeps the control hidden.
	 */
	public void testNoValue() {
		ReactControl region = stack(content(), content());
		ReactControl button = content();
		AnchoredValueVisibility.bind(button, KEY, region);
		display(region, button);
		assertTrue(button.isHidden());
	}

	/**
	 * A region anchoring a value itself shows the control as soon as it is displayed.
	 */
	public void testRegionAnchorsValue() {
		ReactControl region = stack(content());
		region.anchorValue(KEY, "projects/create");
		ReactControl button = content();
		AnchoredValueVisibility.bind(button, KEY, region);
		assertTrue("Hidden until the region is displayed.", button.isHidden());

		display(region, button);
		assertFalse(button.isHidden());
	}

	/**
	 * A tab naming a value selected later shows the control; switching back hides it.
	 */
	public void testFollowsTabSwitch() {
		ReactTabBarControl tabs = new ReactTabBarControl(_context, null, List.of(
			new TabDefinition("first", "first", this::content, null),
			new TabDefinition("second", "second", () -> anchored(content(), "projects/team"), null)), "first");
		ReactControl region = stack(tabs);
		ReactControl button = content();
		AnchoredValueVisibility.bind(button, KEY, region);
		display(region, button);
		assertTrue("The tab naming a value is not displayed.", button.isHidden());

		interaction(() -> tabs.selectTab("second"));
		assertFalse("The tab naming a value is displayed now.", button.isHidden());

		interaction(() -> tabs.selectTab("first"));
		assertTrue("The tab naming a value is left again.", button.isHidden());
	}

	/**
	 * A region no longer displayed does not follow the display.
	 */
	public void testDetachedRegion() {
		ReactTabBarControl tabs = new ReactTabBarControl(_context, null, List.of(
			new TabDefinition("first", "first", this::content, null),
			new TabDefinition("second", "second", () -> anchored(content(), "projects/team"), null)), "first");
		ReactControl region = stack(tabs);
		ReactControl button = content();
		AnchoredValueVisibility.bind(button, KEY, region);
		ReactControl root = display(region, button);

		root.detach();
		interaction(() -> tabs.selectTab("second"));
		assertTrue(button.isHidden());
	}

	private ReactControl display(ReactControl region, ReactControl button) {
		ReactControl root = stack(region, button);
		interaction(() -> {
			_queue.setRootControl(root);
			root.attach();
			render(root);
		});
		return root;
	}

	/**
	 * Runs the given change of the display as one interaction, as a command of the window does.
	 */
	private static void interaction(Runnable change) {
		DeliveryScope.enter();
		try {
			change.run();
		} finally {
			DeliveryScope.exit();
		}
	}

	private ReactControl stack(ReactControl... children) {
		return new ReactStackControl(_context, List.of(children));
	}

	private ReactControl content() {
		return new ReactControl(_context, null, "TestContent");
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
	 * The suite of tests, with the services the tab bars resolve their labels with.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestAnchoredValueVisibility.class),
				ResourcesModule.Module.INSTANCE));
	}

}
