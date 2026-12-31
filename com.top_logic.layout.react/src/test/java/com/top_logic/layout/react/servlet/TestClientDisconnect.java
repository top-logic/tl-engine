/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.io.IOException;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpSession;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.servlet.FakeAsyncRequest;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitClient;

import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.services.simpleajax.PingServlet;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that every asynchronous request {@link SSEServlet} and {@link PollServlet} start is
 * completed without an error in the log when its client closes the connection.
 */
public class TestClientDisconnect extends BasicTestCase {

	private static final String LOGIN = "login";

	private static final String EVENTS = "events";

	private static final String POLL = "poll";

	private static final String WINDOW = "vDisconnect";

	private ServletRunner _runner;

	private ServletUnitClient _client;

	private HttpSession _session;

	private SSEUpdateQueue _queue;

	private AssertNoErrorLogListener _log;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_runner = new ServletRunner();
		_runner.registerServlet(LOGIN, PingServlet.class.getName());
		_runner.registerServlet(EVENTS, SSEServlet.class.getName());
		_runner.registerServlet(POLL, PollServlet.class.getName());
		_client = _runner.newClient();
		InvocationContext login = invocation(LOGIN);
		_session = ThreadContext.inSystemContext(TestClientDisconnect.class,
			() -> SessionService.getInstance().loginUser(login.getRequest(), login.getResponse(),
				PersonManager.getManager().getRoot()));
		_client.getResponse(login);
		_queue = ReactWindowRegistry.forSession(_session).getOrCreateQueue(WINDOW);
		_log = new AssertNoErrorLogListener(false);
	}

	@Override
	protected void tearDown() throws Exception {
		_log.deactivate();
		ThreadContext.inSystemContext(TestClientDisconnect.class,
			() -> SessionService.getInstance().terminateSession(_session.getId()));
		_runner.shutDown();
		super.tearDown();
	}

	/** The event stream of a window. */
	public void testEventStream() throws Exception {
		FakeAsyncRequest stream = get(EVENTS + "?windowName=" + WINDOW);
		assertTrue("The stream is connected.", _queue.hasClient(System.currentTimeMillis()));

		assertEndsSilently(stream);

		assertFalse("The stream is dropped.", _queue.hasClient(System.currentTimeMillis()));
	}

	/** A poll naming its window. */
	public void testPollOfWindow() throws Exception {
		assertEndsSilently(get(POLL + "?windowName=" + WINDOW));
	}

	/** A poll naming its window by the token. */
	public void testPollWithToken() throws Exception {
		assertEndsSilently(get(POLL + "?token=" + _queue.getPollToken()));
	}

	private void assertEndsSilently(FakeAsyncRequest request) throws Exception {
		assertFalse("The request waits for events.", request.done(0));

		request.fail(new IOException("Broken pipe"));

		assertTrue("The request must be completed by its listener.", request.done(0));
		_log.assertNoErrorLogged("The client closed the connection.");
	}

	private FakeAsyncRequest get(String url) throws Exception {
		FakeAsyncRequest result = new FakeAsyncRequest();
		InvocationContext invocation = invocation(url);
		((HttpServlet) invocation.getServlet()).service(new HttpServletRequestWrapper(invocation.getRequest()) {
			@Override
			public AsyncContext startAsync() {
				return result.context();
			}
		}, invocation.getResponse());
		return result;
	}

	private InvocationContext invocation(String url) throws Exception {
		return _client.newInvocation(new GetMethodWebRequest("http://ignore/" + url));
	}

	/**
	 * Suite of tests.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestClientDisconnect.class),
			SessionService.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
