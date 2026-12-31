/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.Map;

import jakarta.servlet.http.HttpSession;

import com.meterware.httpunit.PostMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;

import junit.framework.Test;
import junit.framework.TestSuite;

import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.base.accesscontrol.FailedLoginCounts;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ReflectionUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.monitor.UserSessionCleanup;

import com.top_logic.base.accesscontrol.FailedLoginMetric;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.services.simpleajax.PingServlet;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;

/**
 * Tests {@link UserMetrics} and the metric of failed logins.
 */
@SuppressWarnings("javadoc")
public class TestUserMetrics extends BasicTestCase {

	private SimpleMeterRegistry _metrics;

	private UserSessionCleanup _userSessions;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_userSessions = UserSessionCleanup.snapshot(PersistencyLayer.getKnowledgeBase());
		_metrics = new SimpleMeterRegistry();
		Metrics.addRegistry(_metrics);
	}

	@Override
	protected void tearDown() throws Exception {
		Metrics.removeRegistry(_metrics);
		_metrics.close();
		_userSessions.deleteCreated();
		super.tearDown();
	}

	/** A user with several sessions is counted once, a visitor only as a session. */
	public void testSessions() throws Exception {
		new UserMetrics().bindTo(_metrics);
		double sessions = sessions();
		assertEquals(0.0, users());

		Person root = PersonManager.getManager().getRoot();
		HttpSession session1 = login(root);
		HttpSession session2 = login(root);
		HttpSession visitor = login(PersonManager.getManager().getAnonymous());
		try {
			assertEquals(sessions + 3, sessions());
			assertEquals(1.0, users());
		} finally {
			SessionService service = SessionService.getInstance();
			service.terminateSession(session1.getId());
			service.terminateSession(session2.getId());
			service.terminateSession(visitor.getId());
		}
		assertEquals(sessions, sessions());
		assertEquals(0.0, users());
	}

	/** Failed logins are counted, also if they are not logged. */
	public void testFailedLogins() throws Exception {
		Login login = Login.getInstance();
		Object formerValue = ReflectionUtils.getValue(login, "logFailedLogins");
		ReflectionUtils.setValue(login, "logFailedLogins", Boolean.FALSE);
		try (FailedLoginCounts failures = new FailedLoginCounts()) {
			String root = PersonManager.getManager().getRoot().getName();
			assertFalse(checkPassword(root, "wrong"));
			assertFalse(checkPassword("unknown-user", "wrong"));
			assertFalse(checkPassword(root, ""));
			failures.assertCounts(Map.of(FailedLoginMetric.PASSWORD, 3));
		} finally {
			ReflectionUtils.setValue(login, "logFailedLogins", formerValue);
		}
	}

	private double sessions() {
		return _metrics.get(UserMetrics.SESSIONS).gauge().value();
	}

	private double users() {
		return _metrics.get(UserMetrics.USERS).gauge().value();
	}

	private static boolean checkPassword(String user, String password) throws Exception {
		InvocationContext invocation = newInvocation();
		return ThreadContext.inSystemContext(TestUserMetrics.class, () -> {
			return Login.getInstance().checkUserPassword(user, password.toCharArray(), invocation.getRequest(),
				invocation.getResponse());
		});
	}

	private static HttpSession login(Person user) throws Exception {
		InvocationContext invocation = newInvocation();
		return ThreadContext.inSystemContext(TestUserMetrics.class, () -> {
			return SessionService.getInstance().loginUser(invocation.getRequest(), invocation.getResponse(), user);
		});
	}

	private static InvocationContext newInvocation() throws Exception {
		ServletRunner runner = new ServletRunner();
		runner.registerServlet("lpServlet", PingServlet.class.getName());
		return runner.newClient().newInvocation(new PostMethodWebRequest("http://ignore/lpServlet"));
	}

	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestUserMetrics.class), SessionService.Module.INSTANCE,
			Login.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
