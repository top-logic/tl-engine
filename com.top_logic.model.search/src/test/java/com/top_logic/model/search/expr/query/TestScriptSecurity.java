/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.query;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.DryRunFunctions;
import com.top_logic.model.search.expr.I18NConstants;
import com.top_logic.model.search.expr.ScriptAbort;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests what the failure of a script without security checks tells its caller, see
 * {@link ScriptSecurity}.
 */
public class TestScriptSecurity extends AbstractSearchExpressionTest {

	private static final String SECRET = "confidential";

	/** Function that fails for <code>null</code>. */
	private static final String BLANK = DryRunFunctions.PREFIX + "Blank";

	private static final String VAULT = "TestHandlersByExpression:Vault";

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	/** The expression and the kind of the problem are told, not the variables. */
	public void testVariablesAreNotTold() throws Exception {
		String messages = failure("x -> " + BLANK + "(null)", false);

		assertContains(BLANK, messages);
		assertContains(NullPointerException.class.getSimpleName(), messages);
		assertFalse(messages, messages.contains(SECRET));
	}

	/** A value in the reason of the failure is left out, the reason stays. */
	public void testValueInReasonIsNotTold() throws Exception {
		String messages = failure("x -> list($x, 'other').singleElement()", false);

		assertContains("singleElement", messages);
		assertContains(Resources.getInstance().getString(I18NConstants.VALUE_NOT_SHOWN), messages);
		assertFalse(messages, messages.contains(SECRET));
	}

	/** The end of a cancelled script can be told from an error, but it tells no values either. */
	public void testCancellationStaysOne() throws Exception {
		CancelScope scope = new CancelScope();
		scope.cancel("Reason with " + SECRET);
		QueryExecutor script = executor("x -> sleep(30000)", false);
		try (ThreadLocalBinding<CancelScope>.Handle handle = CancelScope.bind(scope)) {
			script.execute(SECRET);
			fail("Must be cancelled.");
		} catch (TopLogicException ex) {
			assertTrue(CancelScope.isCancellation(ex));
			assertFalse(messages(ex), messages(ex).contains(SECRET));
		}
	}

	/** A script with the rights of the user tells everything. */
	public void testSecuredScriptTellsValues() throws Exception {
		assertContains(SECRET, failure("x -> " + BLANK + "(null)", true));
		assertContains(SECRET, failure("x -> list($x, 'other').singleElement()", true));
	}

	/** The security checks can also be switched off around a script. */
	public void testScriptInContextWithoutSecurityChecks() throws Exception {
		becomeUser(PersonManager.getManager().getRoot());
		String messages = ThreadContext.<String, Exception, RuntimeException> withoutSecurityChecks(
			() -> failure("x -> list($x, 'other').singleElement()", true));

		assertFalse(messages, messages.contains(SECRET));
	}

	/** The text of <code>throw()</code> is written for the user. */
	public void testThrownTextStays() throws Exception {
		QueryExecutor script = executor("x -> throw(toString('Refused: ', $x))", false);
		try {
			script.execute(SECRET);
			fail("Must fail.");
		} catch (ScriptAbort ex) {
			assertEquals("Refused: " + SECRET, Resources.getInstance().getString(ex.getErrorKey()));
		}
	}

	/** The catch function of a script of the user is called with the message without values. */
	public void testCaughtFailureOfAHandler() throws Exception {
		// The user may delete the object.
		becomeUser(PersonManager.getManager().getRoot());
		TLObject vault = ThreadContext.withoutSecurityChecks(() -> newObject(VAULT, SECRET));
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			QueryExecutor script = executor("x -> try($x.delete(), msg -> $msg)", false);
			String nested = text(script.execute(vault));
			assertContains(SECRET, nested);
		}
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			String message = text(executor("x -> try($x.delete(), msg -> $msg)", true).execute(vault));
			assertContains("singleElement", message);
			assertFalse(message, message.contains(SECRET));
		}
		// Let the vault be deleted.
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			vault.tUpdateByName("name", null);
			tx.commit();
		}
	}

	private static String text(Object message) {
		return Resources.getInstance().getString((ResKey) message);
	}

	/** All messages of the failure of the given function for the {@link #SECRET}. */
	private static String failure(String function, boolean secured) throws Exception {
		QueryExecutor script = executor(function, secured);
		try {
			script.execute(SECRET);
		} catch (TopLogicException ex) {
			assertFalse(CancelScope.isCancellation(ex));
			return messages(ex);
		}
		throw new AssertionError("Must fail: " + function);
	}

	private static String messages(Throwable failure) {
		StringBuilder result = new StringBuilder();
		for (Throwable cause : ExceptionUtil.getCauseChain(failure)) {
			result.append(cause.getMessage()).append('\n');
		}
		return result.toString();
	}

	private static QueryExecutor executor(String function, boolean secured) throws Exception {
		QueryExecutor result = QueryExecutor.compile(search(function));
		if (!secured) {
			result.disableSecurity();
		}
		return result;
	}

	public static Test suite() {
		return suite(TestScriptSecurity.class);
	}

}
