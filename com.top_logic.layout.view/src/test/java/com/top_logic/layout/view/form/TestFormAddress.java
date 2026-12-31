/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.control.tabbar.TabDefinition;
import com.top_logic.layout.react.routing.RefusedNavigation;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.view.channel.DefaultViewChannel;

/**
 * Tests that the address of the page names the tab displayed in a {@link FormControl} as soon as the
 * form has an object, and no longer once it has none.
 *
 * <p>
 * An address the client was not told is taken for another page when the browser returns to it, which
 * closes the question about the unsaved input that kept the user on the page.
 * </p>
 */
public class TestFormAddress extends AbstractModelAccessTest {

	private static final String OVERVIEW = "overview";

	private ReactContext _context;

	private RouteManager _routes;

	private DefaultViewChannel _input;

	private FormControl _form;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new CommittedModelChanges.ScopedReactContext(CommittedModelChanges.modelScope());
		SSEUpdateQueue queue = _context.getSSEQueue();
		_routes = _context.getRouteManager();
		queue.setRouteManager(_routes);
		_routes.setUrlChangeHandler((url, title, replace) -> {
			// Only the URL recorded as shown matters.
		});
		_input = new DefaultViewChannel("input");
		_form = new FormControl(_context, null, "no model", NoTokenHandling.INSTANCE);
		_form.setInputChannel(_input);
		_form.addChild(new ReactTabBarControl(_context, null, List.of(new TabDefinition(OVERVIEW, OVERVIEW,
			() -> new ReactControl(_context, null, "TestContent"), null).withRoute(OVERVIEW)), OVERVIEW));
		queue.setRootControl(_form);
		_form.attach();
	}

	@Override
	protected void tearDown() throws Exception {
		_form.cleanupTree();
		_form = null;
		_input = null;
		_routes = null;
		_context = null;
		super.tearDown();
	}

	/** Tests selecting an object and selecting none. */
	public void testSelection() {
		assertEquals("", _routes.shownUrl());

		_input.set(_project);
		assertEquals(OVERVIEW, _routes.shownUrl());

		_input.set(null);
		assertEquals("", _routes.shownUrl());
	}

	/**
	 * Tests that the page the browser returns to after a refused move is the one displayed.
	 */
	public void testReturnAfterRefusal() {
		_input.set(_project);
		String address = _routes.shownUrl();

		_routes.adoptUrl("elsewhere");
		_routes.refuseAdoption();

		assertFalse(RefusedNavigation.leavesPage(_routes, address));
		assertTrue(RefusedNavigation.leavesPage(_routes, "elsewhere"));
	}

	/** The suite of tests to execute. */
	public static Test suite() {
		return suiteWith(TestFormAddress.class, TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE);
	}

}
