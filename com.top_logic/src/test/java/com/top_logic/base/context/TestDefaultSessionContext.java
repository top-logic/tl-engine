/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.context;

import java.lang.reflect.Proxy;

import jakarta.servlet.http.HttpSession;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.services.simpleajax.RequestLockFactory;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.internal.SubsessionHandler;
import com.top_logic.layout.internal.WindowId;

/**
 * Tests for {@link DefaultSessionContext}: when the last window of the
 * {@link DefaultSessionContext#getHandlersRegistry()} goes away, the HTTP session ends only if no
 * other {@link TLSubSessionContext} is left.
 */
public class TestDefaultSessionContext extends TestCase {

	/** Window name of the window of the {@link ContentHandlersRegistry}. */
	private static final String CLASSIC_WINDOW = "w1";

	/** ID of a sub-session that belongs to no window of the {@link ContentHandlersRegistry}. */
	private static final String OTHER_SUB_SESSION = "v1";

	private int _invalidations;

	private DefaultSessionContext _sessionContext;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_invalidations = 0;
		_sessionContext = DefaultSessionContext.newDefaultSessionContext(httpSession());
	}

	/**
	 * Removing the last window keeps the HTTP session while another sub-session exists.
	 */
	public void testLastWindowRemovedWithOtherSubSession() {
		addSubSession(CLASSIC_WINDOW);
		addSubSession(OTHER_SUB_SESSION);

		removeWindow(CLASSIC_WINDOW);

		assertEquals("Session must be kept while another sub-session exists.", 0, _invalidations);
	}

	/**
	 * Removing the last window ends the HTTP session when its own sub-session is the only one left.
	 */
	public void testLastWindowRemovedWithOwnSubSessionOnly() {
		addSubSession(CLASSIC_WINDOW);

		removeWindow(CLASSIC_WINDOW);

		assertEquals("Session must end with its last sub-session.", 1, _invalidations);
	}

	/**
	 * Removing the last window ends the HTTP session when no sub-session is left at all.
	 */
	public void testLastWindowRemovedWithoutSubSessions() {
		removeWindow(CLASSIC_WINDOW);

		assertEquals("Session must end without sub-sessions.", 1, _invalidations);
	}

	/**
	 * After the other sub-session has gone, removing the last window ends the HTTP session again.
	 */
	public void testLastWindowRemovedAfterOtherSubSessionEnded() {
		addSubSession(CLASSIC_WINDOW);
		addSubSession(OTHER_SUB_SESSION);
		_sessionContext.removeSubSession(OTHER_SUB_SESSION);

		removeWindow(CLASSIC_WINDOW);

		assertEquals("Session must end when the other sub-session has gone.", 1, _invalidations);
	}

	private void addSubSession(String id) {
		TLSubSessionContext subSession =
			(TLSubSessionContext) ThreadContextManager.getManager().newSubSessionContext();
		subSession.setSessionContext(_sessionContext);
		_sessionContext.setIfAbsent(id, subSession);
	}

	private void removeWindow(String windowName) {
		ContentHandlersRegistry registry = _sessionContext.getHandlersRegistry();
		SubsessionHandler window = new SubsessionHandler(registry, new WindowId(windowName), "root", null);
		registry.deregisterContentHandler(window);
	}

	private HttpSession httpSession() {
		return (HttpSession) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] { HttpSession.class },
			(proxy, method, args) -> {
				switch (method.getName()) {
					case "invalidate":
						_invalidations++;
						return null;
					case "hashCode":
						return System.identityHashCode(proxy);
					case "equals":
						return proxy == args[0];
					case "toString":
						return "TestHttpSession";
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestDefaultSessionContext.class,
				TypeIndex.Module.INSTANCE, ThreadContextManager.Module.INSTANCE,
				RequestLockFactory.Module.INSTANCE));
	}
}
