/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.scripting.runtime.execution;

import java.lang.reflect.Proxy;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.accesscontrol.I18NConstants;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.Login.AccountLockedException;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.scripting.action.LoginAction;
import com.top_logic.layout.scripting.runtime.execution.LiveActionExecutor;

/**
 * Test that a script session of another account than the current one runs only for an account
 * that may log in.
 */
public class TestLiveActionExecutorLogin extends BasicTestCase {

	private static final String PASSWORD = "script-Test-1234";

	private Person _account;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_account = ThreadContext.inSystemContext(TestLiveActionExecutorLogin.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				Person result = Person.create(kb(), "scriptAgentAccount",
					PersonManager.getManager().getRoot().getAuthenticationDevice());
				result.getAuthenticationDevice().setPassword(result, PASSWORD.toCharArray());
				result.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
				tx.commit();
				return result;
			}
		});
	}

	@Override
	protected void tearDown() throws Exception {
		ThreadContext.inSystemContext(TestLiveActionExecutorLogin.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				_account.tDelete();
				tx.commit();
			}
		});
		super.tearDown();
	}

	/**
	 * The correct password of an agent account opens no script session: an agent account never
	 * logs in.
	 */
	public void testAgentAccountOpensNoSession() {
		LoginAction action = TypedConfiguration.newConfigItem(LoginAction.class);
		try {
			LiveActionExecutor.startSession(context(PersonManager.getManager().getRoot()), null, action,
				"agentProcess", _account.getName(), PASSWORD, false);
			fail("A script session of an agent account must be refused.");
		} catch (RuntimeException ex) {
			assertTrue("Refused for another reason: " + ex, ex.getCause() instanceof AccountLockedException);
			assertEquals(I18NConstants.ERROR_AGENT_ACCOUNT_LOGIN, ((AccountLockedException) ex.getCause()).getReason());
		}
	}

	/**
	 * A {@link DisplayContext} of a window of the given person that supports nothing else.
	 */
	private static DisplayContext context(Person person) {
		TLSubSessionContext window = (TLSubSessionContext) Proxy.newProxyInstance(
			TestLiveActionExecutorLogin.class.getClassLoader(), new Class<?>[] { TLSubSessionContext.class },
			(proxy, method, args) -> {
				if ("getPerson".equals(method.getName())) {
					return person;
				}
				throw new UnsupportedOperationException(method.getName());
			});
		return (DisplayContext) Proxy.newProxyInstance(TestLiveActionExecutorLogin.class.getClassLoader(),
			new Class<?>[] { DisplayContext.class },
			(proxy, method, args) -> {
				if ("getSubSessionContext".equals(method.getName())) {
					return window;
				}
				throw new UnsupportedOperationException(method.getName());
			});
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		Test innerTest = ServiceTestSetup.createSetup(new TestSuite(TestLiveActionExecutorLogin.class),
			Login.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(innerTest);
	}

}
