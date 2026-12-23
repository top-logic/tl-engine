/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.internal;

import java.lang.reflect.Proxy;
import java.util.concurrent.ScheduledFuture;

import jakarta.servlet.http.HttpSession;

import junit.framework.Test;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.context.DefaultSessionContext;
import com.top_logic.base.services.simpleajax.RequestLockFactory;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.gui.layout.LayoutConfig;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;

/**
 * Tests that a {@link ContentHandlersRegistry} manages the windows created by the
 * {@link LayoutConfig#getWindowFactory() configured factory}.
 */
public class TestWindowFactory extends BasicTestCase {

	private static final String WINDOW = "w1";

	/**
	 * {@link SubsessionWindow.Factory} creating windows without any content.
	 */
	public static class EmptyWindows implements SubsessionWindow.Factory {
		@Override
		public SubsessionWindow createWindow(ContentHandlersRegistry registry, WindowId windowId,
				String rootLayoutName, ScheduledFuture<?> cancelTimer) {
			cancelTimer.cancel(false);
			return (SubsessionWindow) Proxy.newProxyInstance(TestWindowFactory.class.getClassLoader(),
				new Class<?>[] { SubsessionWindow.class }, (proxy, method, args) -> {
					switch (method.getName()) {
						case "getWindowId":
							return windowId;
						case "hashCode":
							return System.identityHashCode(proxy);
						case "equals":
							return proxy == args[0];
						case "toString":
							return "Window(" + rootLayoutName + ")";
						default:
							throw new UnsupportedOperationException(method.getName());
					}
				});
		}
	}

	private PolymorphicConfiguration<? extends SubsessionWindow.Factory> _before;

	private DefaultSessionContext _session;

	private Person _account;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_before = config().getWindowFactory();
		_account = ThreadContext.inSystemContext(TestWindowFactory.class, () -> PersonManager.getManager().getRoot());
		_session = DefaultSessionContext.newDefaultSessionContext(httpSession());
	}

	@Override
	protected void tearDown() throws Exception {
		setFactory(_before);
		super.tearDown();
	}

	/**
	 * The default configuration displays layouts in {@link SubsessionHandler}s.
	 */
	public void testConfiguredFactory() {
		SubsessionWindow window = startLogin();

		assertTrue(window.toString(), window instanceof SubsessionHandler);
		assertSame(window, registry().getContentHandler(WINDOW));
		assertNotNull(_session.getSubSession(WINDOW));
	}

	/**
	 * A window of any other kind is managed the same way.
	 */
	public void testOtherFactory() throws ConfigurationException {
		setFactory(TypedConfiguration.createConfigItemForImplementationClass(EmptyWindows.class));

		SubsessionWindow window = startLogin();

		assertEquals("Window(root)", window.toString());
		assertSame(window, registry().getContentHandler(WINDOW));
		assertSame("A second login to the same window name delivers the existing window.", window, startLogin());
		assertSame(_account, _session.getSubSession(WINDOW).getPerson());
	}

	/**
	 * Without factory, neither a window nor a sub-session is created.
	 */
	public void testNoFactory() {
		setFactory(null);

		try {
			startLogin();
			fail("No layouts can be displayed.");
		} catch (IllegalStateException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(LayoutConfig.WINDOW_FACTORY));
		}
		assertNull(registry().getContentHandler(WINDOW));
		assertNull(_session.getSubSession(WINDOW));
	}

	private SubsessionWindow startLogin() {
		return registry().startLogin(_session, "root", new WindowId(WINDOW), _account, null, null);
	}

	private ContentHandlersRegistry registry() {
		return _session.getHandlersRegistry();
	}

	private static LayoutConfig config() {
		return ApplicationConfig.getInstance().getConfig(LayoutConfig.class);
	}

	private static void setFactory(PolymorphicConfiguration<?> factory) {
		ConfigurationItem config = config();
		config.update(config.descriptor().getProperty(LayoutConfig.WINDOW_FACTORY), factory);
	}

	private static HttpSession httpSession() {
		return (HttpSession) Proxy.newProxyInstance(TestWindowFactory.class.getClassLoader(),
			new Class<?>[] { HttpSession.class }, (proxy, method, args) -> {
				switch (method.getName()) {
					case "hashCode":
						return System.identityHashCode(proxy);
					case "equals":
						return proxy == args[0];
					case "toString":
						return "TestHttpSession";
					default:
						return null;
				}
			});
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(TestWindowFactory.class,
			SchedulerService.Module.INSTANCE, RequestLockFactory.Module.INSTANCE));
	}

}
