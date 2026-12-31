/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.routing;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.accordion.AccordionSection;
import com.top_logic.layout.react.control.accordion.ReactAccordionControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.control.tabbar.TabDefinition;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that the address bar follows a routed participant a container covers and uncovers while the
 * participant stays attached.
 *
 * @see RouteManager#displayedParticipantsChanged()
 */
public class TestCoveredParticipant extends TestCase {

	private static final String DETAILS = "details";

	private static final String SECTION = "section";

	private ReactContext _context;

	private SSEUpdateQueue _queue;

	private RouteManager _routes;

	/** The URLs reported to the client. */
	private List<String> _reported;

	/** Whether each report replaces the URL rather than adding a history entry. */
	private List<Boolean> _replaced;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
		_routes = _context.getRouteManager();
		_queue.setRouteManager(_routes);
		_reported = new ArrayList<>();
		_replaced = new ArrayList<>();
		_routes.setUrlChangeHandler((url, title, replace) -> {
			_reported.add(url);
			_replaced.add(Boolean.valueOf(replace));
		});
	}

	/** Tests a group the user expands and collapses. */
	public void testGroup() {
		ReactFormGroupControl group = group();
		show(group);
		assertEquals("", _routes.shownUrl());

		group.toggleCollapsed();
		assertShown(DETAILS);
		group.toggleCollapsed();
		assertShown("");
	}

	/** Tests an accordion section the user collapses and expands again. */
	public void testAccordion() {
		ReactAccordionControl accordion = new ReactAccordionControl(_context, null,
			List.of(new AccordionSection(SECTION, SECTION, this::tabs)), true);
		accordion.setExpanded(SECTION, true);
		show(accordion);
		assertEquals(DETAILS, _routes.shownUrl());

		accordion.setExpanded(SECTION, false);
		assertShown("");
		accordion.setExpanded(SECTION, true);
		assertShown(DETAILS);
	}

	/** Tests that nothing is reported while the display settles into a URL, but once it has. */
	public void testAdoption() {
		ReactFormGroupControl group = group();
		show(group);
		_routes.adoptUrl("");
		_reported.clear();

		group.toggleCollapsed();
		assertEquals(List.of(), _reported);
		_routes.finishAdoption();
		assertEquals(_routes.currentUrl(), _routes.shownUrl());
	}

	/** Tests that a container that is not displayed reports nothing. */
	public void testDetached() {
		ReactFormGroupControl group = group();
		show(group);
		group.detach();
		_reported.clear();

		group.toggleCollapsed();
		assertEquals(List.of(), _reported);
	}

	private ReactFormGroupControl group() {
		return new ReactFormGroupControl(_context, null, true, true, ReactFormGroupControl.GroupBorder.NONE, false,
			List.of(), List.of(tabs()));
	}

	private ReactTabBarControl tabs() {
		return new ReactTabBarControl(_context, null, List.of(new TabDefinition(DETAILS, DETAILS,
			() -> new ReactControl(_context, null, "TestContent"), null).withRoute(DETAILS)), DETAILS);
	}

	private void show(ReactControl root) {
		_queue.setRootControl(root);
		root.attach();
		_reported.clear();
		_replaced.clear();
	}

	private void assertShown(String url) {
		assertEquals(url, _routes.currentUrl());
		assertEquals(List.of(url), _reported);
		assertEquals("Nobody navigated there.", List.of(Boolean.TRUE), _replaced);
		_reported.clear();
		_replaced.clear();
	}

	/** The suite of tests to execute. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestCoveredParticipant.class), ResourcesModule.Module.INSTANCE));
	}

}
