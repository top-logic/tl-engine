/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Arrays;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.thread.DryRun;
import com.top_logic.basic.thread.DryRun.SkippedCall;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.configured.ConfiguredTLScriptFunctions;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.readonly.SideEffects;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the execution of TL-Script functions in a {@link DryRun}, and of their
 * {@link SideEffect}s.
 */
@SuppressWarnings("javadoc")
public class TestDryRunFunctions extends AbstractSearchExpressionTest {

	private static final String SEND = DryRunFunctions.PREFIX + "Send";

	private static final String WRITE = DryRunFunctions.PREFIX + "Write";

	private static final String OBSERVE = DryRunFunctions.PREFIX + "Observe";

	private static final String BLANK = DryRunFunctions.PREFIX + "Blank";

	/** Configured function calling {@link #SEND} and {@link #WRITE}. */
	private static final String NOTIFY = "testNotify";

	/** Configured function calling {@link #NOTIFY}. */
	private static final String CALLS_NOTIFY = "testCallsNotify";

	/** Configured function calling {@link #WRITE}. */
	private static final String STORE = "testStore";

	/** Configured function calling a function without a lasting effect. */
	private static final String CONVERT = "testConvert";

	/** Type with a change handler in TL-Script that calls {@link #SEND}. */
	private static final String NOTIFIER = "TestHandlersByExpression:Notifier";

	private static final String STATUS = "status";

	private static final String PRIORITY = "priority";

	private static final String LOG = "log";

	private final DryRun _dryRun = new DryRun();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		DryRunFunctions.EXECUTED.clear();
	}

	/**
	 * A secured evaluation as user tells the arguments of its calls.
	 */
	@Override
	protected boolean checksSecurity() {
		return true;
	}

	public void testExecutedWithoutDryRun() throws Exception {
		assertEquals("a", execute(search(SEND + "('a')")));
		assertEquals("notified:a", execute(search(NOTIFY + "('a')")));
		assertExecuted("send:a", "write:a", "send:a");
	}

	public void testSkippedInDryRun() throws Exception {
		assertNull(dryRun(SEND + "('a')"));
		assertNull(dryRun(SEND + "(null)"));
		assertExecuted();
		assertSkipped(call(SEND, "a"), call(SEND, (Object) null));

		assertEquals("The dry run ends with its binding.", "b", execute(search(SEND + "('b')")));
		assertExecuted("send:b");
	}

	public void testOnlyEffectOutsideSkipped() throws Exception {
		assertEquals("a", dryRun(WRITE + "('a')"));
		assertEquals("b", dryRun(OBSERVE + "('b')"));
		assertEquals(Boolean.FALSE, dryRun(BLANK + "('c')"));
		assertExecuted("write:a", "observe:b");
		assertSkipped();
	}

	/**
	 * The arguments of a skipped call are evaluated, each function in them decides for itself.
	 */
	public void testArgumentsEvaluated() throws Exception {
		assertNull(dryRun(SEND + "(" + WRITE + "('a'))"));
		assertExecuted("write:a");
		assertSkipped(call(SEND, "a"));
	}

	public void testConfiguredFunctionExecuted() throws Exception {
		assertEquals("notified:a", dryRun(NOTIFY + "('a')"));
		assertEquals("notified:b", dryRun(CALLS_NOTIFY + "('b')"));
		assertExecuted("write:a", "write:b");
		assertSkipped(call(SEND, "a"), call(SEND, "b"));
	}

	/**
	 * A handler is executed. Its arguments may be values the user must not see, therefore they are not
	 * told.
	 */
	public void testHandlerInScript() throws Exception {
		TLObject notifier = ThreadContext.withoutSecurityChecks(() -> newObject(NOTIFIER, "n"));
		try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(_dryRun);
				Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			notifier.tUpdateByName(STATUS, "open");
			kb().runModificationListeners();
			assertEquals("The handler is executed.", "notified:open", notifier.tValueByName(LOG));
		}
		assertExecuted();
		assertSkipped(new SkippedCall(SEND, false, List.of()));
		assertNull(notifier.tValueByName(LOG));

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			notifier.tUpdateByName(STATUS, "open");
			tx.commit();
		}
		assertExecuted("send:open");
		assertEquals("notified:open", notifier.tValueByName(LOG));
	}

	/**
	 * A handler that checks the rights of the user is nevertheless passed the changed values by the
	 * system, therefore its arguments are not told either.
	 */
	public void testSecuredHandler() throws Exception {
		TLObject notifier = ThreadContext.withoutSecurityChecks(() -> newObject(NOTIFIER, "n"));
		try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(_dryRun);
				Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			notifier.tUpdateByName(PRIORITY, "high");
			kb().runModificationListeners();
			assertNull(execute(search(SEND + "('own')")));
		}
		assertExecuted();
		assertSkipped(new SkippedCall(SEND, false, List.of()), call(SEND, "own"));
	}

	public void testArgumentsOfUnsecuredEvaluationNotTold() throws Exception {
		QueryExecutor unsecured = QueryExecutor.compile(search(SEND + "('secret')"));
		unsecured.disableSecurity();
		try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(_dryRun)) {
			assertNull(unsecured.execute());
			ThreadContext.withoutSecurityChecks(() -> {
				assertNull(QueryExecutor.compile(parseUnchecked(SEND + "('secret')")).execute());
			});
		}
		assertExecuted();
		SkippedCall withoutArguments = new SkippedCall(SEND, false, List.of());
		assertSkipped(withoutArguments, withoutArguments);
	}

	/**
	 * A script that computes with the missing result either goes on with <code>null</code>, or fails
	 * with an error that names the skipped functions.
	 */
	public void testMissingResultInChain() throws Exception {
		assertEquals("-", dryRun("{ x = " + SEND + "('a'); toString($x, '-'); }"));
		assertNull(dryRun(SEND + "('a').get(`TestHandlersByExpression:Notifier#name`)"));

		try {
			dryRun(BLANK + "(" + SEND + "('a'))");
			fail("The function needs a value.");
		} catch (TopLogicException ex) {
			assertEquals(
				com.top_logic.model.search.expr.I18NConstants.ERROR_EVALUATION_FAILED_IN_DRY_RUN__EXPR_FUNCTIONS
					.getKey(),
				ex.getErrorKey().plain().getKey());
			assertTrue(ex.getMessage(), ex.getMessage().contains(SEND));
		}
		assertEquals("The script can handle the error.", "failed",
			dryRun("try(" + BLANK + "(" + SEND + "('a')), msg -> 'failed')"));
	}

	/**
	 * An error is reported as usual, as long as no function was skipped.
	 */
	public void testErrorWithoutSkippedCall() throws Exception {
		try {
			dryRun(BLANK + "(null)");
			fail("The function needs a value.");
		} catch (TopLogicException ex) {
			assertEquals(
				com.top_logic.model.search.expr.I18NConstants.ERROR_EVALUATION_FAILED__EXPR_ARGS_DEFS.getKey(),
				ex.getErrorKey().plain().getKey());
		}
	}

	public void testOutsideKnowledgeBase() throws Exception {
		assertOutside(SEND, SEND + "('a')");
		assertOutside(SEND, "list(1, 2).map(x -> " + SEND + "('a'))");
		assertOutside(SEND + " (through the configured function " + NOTIFY + ")", NOTIFY + "('a')");
		assertOutside(SEND + " (through the configured function " + CALLS_NOTIFY + ")", CALLS_NOTIFY + "('a')");

		assertOutside(null, WRITE + "('a')");
		assertOutside(null, OBSERVE + "('a')");
		assertOutside(null, STORE + "('a')");
		assertOutside(null, CONVERT + "(null)");
	}

	public void testFirstEffect() throws Exception {
		assertEffect(SEND, SEND + "('a')");
		assertEffect(WRITE, WRITE + "('a')");
		assertEffect(STORE, STORE + "('a')");
		assertEffect(NOTIFY, NOTIFY + "('a')");
		assertEffect(null, OBSERVE + "('a')");
		assertEffect(null, CONVERT + "(null)");
	}

	/**
	 * Functions of the engine that write only on the connection of the transaction, functions that act
	 * outside, and functions that leave nothing behind.
	 */
	public void testEngineFunctions() throws Exception {
		for (String script : List.of(
			"revertChanges(null)", "nextId('x')", "generateSequenceId('x')", "resetSequence('x')",
			"instanceImport(null)", "new(`TestHandlersByExpression:Counter`)", "null.delete()", "null.copy()",
			"null.set(`TestHandlersByExpression:Counter#log`, 'x')")) {
			assertNotNull(script, SideEffects.firstEffect(search(script)));
			assertOutside(null, script);
		}
		assertOutside("info", "info('x')");
		assertOutside("log", "log('x')");
		assertOutside("sleep", "sleep(1)");
		assertOutside("storeInSession", "storeInSession('x', 'key')");
		assertOutside("translate", "translate('x', 'de')");
		assertOutside("internationalize", "internationalize('x', translate: true)");

		for (String script : List.of("mathRandom()", "toUserCalendar(null)", "toSystemCalendar(null)", "throw('x')",
			"internationalize('x')", "internationalize('x', 'en')")) {
			assertEffect(null, script);
		}
	}

	private Object dryRun(String script) throws Exception {
		SearchExpression expression = search(script);
		try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(_dryRun)) {
			return execute(expression);
		}
	}

	private static SearchExpression parseUnchecked(String script) {
		try {
			return search(script);
		} catch (Exception ex) {
			throw new RuntimeException(ex);
		}
	}

	private static void assertOutside(String expected, String script) throws Exception {
		assertEquals(script, expected, SideEffects.outsideKnowledgeBase(search(script)));
	}

	private static void assertEffect(String expected, String script) throws Exception {
		assertEquals(script, expected, SideEffects.firstEffect(search(script)));
	}

	private static void assertExecuted(String... calls) {
		assertEquals(List.of(calls), DryRunFunctions.EXECUTED);
	}

	private void assertSkipped(SkippedCall... calls) {
		assertEquals(List.of(calls), _dryRun.getSkippedCalls());
	}

	private static SkippedCall call(String function, Object... arguments) {
		return new SkippedCall(function, true, Arrays.asList(arguments));
	}

	public static Test suite() {
		return suite(TestDryRunFunctions.class,
			CommandGroupRegistry.Module.INSTANCE,
			ConfiguredTLScriptFunctions.Module.INSTANCE);
	}

}
