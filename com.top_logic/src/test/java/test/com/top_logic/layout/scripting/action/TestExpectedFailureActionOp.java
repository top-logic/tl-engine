/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.scripting.action;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigBuilder;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.scripting.action.ActionChain;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.action.ConditionalAction;
import com.top_logic.layout.scripting.action.IncludeScriptAction;
import com.top_logic.layout.scripting.recorder.ref.ReferenceInstantiator;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.action.AbstractApplicationActionOp;
import com.top_logic.layout.scripting.runtime.action.ApplicationActionOp;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertion;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertions;
import com.top_logic.layout.scripting.runtime.action.ExpectedFailureActionOp;
import com.top_logic.layout.scripting.runtime.action.ExpectedFailureActionOp.ExpectedFailureAction;

/**
 * Test case for {@link ExpectedFailureActionOp}.
 */
@SuppressWarnings("javadoc")
public class TestExpectedFailureActionOp extends BasicTestCase {

	private static final String FAILURE_MESSAGE = "Value (42) is not allowed.";

	private static final String COMPOSITE_MESSAGE_PART = "single atomic action";

	public void testRejectsActionChain() {
		ActionChain chain = TypedConfiguration.newConfigItem(ActionChain.class);
		chain.getActions().add(atomic(null));
		chain.getActions().add(atomic(FAILURE_MESSAGE));
		assertRejected(chain);
	}

	public void testRejectsConditionalAction() {
		ConditionalAction conditional = TypedConfiguration.newConfigItem(ConditionalAction.class);
		conditional.setCondition(atomic(null));
		conditional.getActions().add(atomic(FAILURE_MESSAGE));
		assertRejected(conditional);
	}

	public void testRejectsIncludedScript() {
		ConfigBuilder builder = TypedConfiguration.createConfigBuilder(IncludeScriptAction.class);
		builder.update(builder.descriptor().getProperty(IncludeScriptAction.SCRIPT),
			ReferenceInstantiator.stringValue("included.script.xml"));
		assertRejected((IncludeScriptAction) builder.createConfig(new DefaultInstantiationContext(getClass())));
	}

	public void testAtomicFailureSatisfies() {
		run(op(atomic(FAILURE_MESSAGE), null, false));
	}

	public void testAtomicSuccessFails() {
		assertFails(op(atomic(null), null, false), "action was successful");
		assertFails(op(atomic(null), "(42)", false), "action was successful");
	}

	public void testLiteralMessage() {
		run(op(atomic(FAILURE_MESSAGE), "(42) is not", false));
		assertFails(op(atomic(FAILURE_MESSAGE), "(43) is not", false), FAILURE_MESSAGE);
		// Regex metacharacters are taken literally without regexp mode.
		assertFails(op(atomic(FAILURE_MESSAGE), "\\(\\d+\\)", false), FAILURE_MESSAGE);
	}

	public void testRegexpMessage() {
		run(op(atomic(FAILURE_MESSAGE), "\\(\\d+\\) is not", true));
		assertFails(op(atomic(FAILURE_MESSAGE), "^is not", true), FAILURE_MESSAGE);
	}

	private void assertRejected(ApplicationAction failureAction) {
		BufferingProtocol protocol = new BufferingProtocol();
		InstantiationContext context = new DefaultInstantiationContext(protocol);
		new TestingExpectedFailureActionOp(context, expectedFailure(failureAction, null, false));

		assertTrue("Composite failure action not rejected: " + failureAction, protocol.hasErrors());
		String error = protocol.getError();
		assertContains(COMPOSITE_MESSAGE_PART, error);
		assertContains(failureAction.getConfigurationInterface().getName(), error);
	}

	private void assertFails(TestingExpectedFailureActionOp op, String expectedMessagePart) {
		try {
			run(op);
		} catch (ApplicationAssertion ex) {
			assertContains(expectedMessagePart, ex.getMessage());
			return;
		}
		fail("Expected failure check did not fail.");
	}

	private static void run(TestingExpectedFailureActionOp op) {
		Object argument = new Object();
		assertSame(argument, op.run(argument));
	}

	private static TestingExpectedFailureActionOp op(ApplicationAction failureAction, String expectedMessage,
			boolean regexp) {
		BufferingProtocol protocol = new BufferingProtocol();
		InstantiationContext context = new DefaultInstantiationContext(protocol);
		TestingExpectedFailureActionOp result =
			new TestingExpectedFailureActionOp(context, expectedFailure(failureAction, expectedMessage, regexp));
		assertFalse(protocol.getError(), protocol.hasErrors());
		return result;
	}

	private static ExpectedFailureAction expectedFailure(ApplicationAction failureAction, String expectedMessage,
			boolean regexp) {
		ExpectedFailureAction result = TypedConfiguration.newConfigItem(ExpectedFailureAction.class);
		result.setFailureAction(failureAction);
		result.setExpectedFailureMessage(expectedMessage);
		result.setRegexpMode(regexp);
		return result;
	}

	private static AtomicAction atomic(String failureMessage) {
		AtomicAction result = TypedConfiguration.newConfigItem(AtomicAction.class);
		result.setFailure(failureMessage);
		return result;
	}

	/**
	 * {@link ExpectedFailureActionOp} that checks its inner action without a running application.
	 */
	public static class TestingExpectedFailureActionOp extends ExpectedFailureActionOp {

		public TestingExpectedFailureActionOp(InstantiationContext context, ExpectedFailureAction config) {
			super(context, config);
		}

		Object run(Object argument) {
			try {
				return processInternal(null, argument);
			} catch (ApplicationAssertion ex) {
				throw ex;
			} catch (Throwable ex) {
				throw new AssertionError(ex);
			}
		}

	}

	/**
	 * Configuration of {@link AtomicActionOp}.
	 */
	public interface AtomicAction extends ApplicationAction {

		@Override
		@ClassDefault(AtomicActionOp.class)
		Class<? extends AbstractApplicationActionOp<?>> getImplementationClass();

		/**
		 * The message of the failure the action fails with, empty for success.
		 */
		String getFailure();

		/**
		 * @see #getFailure()
		 */
		void setFailure(String value);

	}

	/**
	 * Atomic action that fails with {@link AtomicAction#getFailure()}, or succeeds, without
	 * accessing the {@link ActionContext}.
	 */
	public static class AtomicActionOp implements ApplicationActionOp<AtomicAction> {

		private final AtomicAction _config;

		public AtomicActionOp(InstantiationContext context, AtomicAction config) {
			_config = config;
		}

		@Override
		public AtomicAction getConfig() {
			return _config;
		}

		@Override
		public Object process(ActionContext context, Object argument) throws ApplicationAssertion {
			String failure = _config.getFailure();
			if (!StringServices.isEmpty(failure)) {
				throw ApplicationAssertions.fail(_config, "Script execution failed",
					new IllegalStateException(failure));
			}
			return argument;
		}

	}

	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestExpectedFailureActionOp.class);
	}

}
