/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.scripting.runtime.action;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.scripting.action.ActionChain;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.action.ConditionalAction;
import com.top_logic.layout.scripting.action.DynamicAction;
import com.top_logic.layout.scripting.action.IncludeScriptAction;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.util.Resources;

/**
 * {@link ApplicationActionOp} that triggers an inner action and expects that the action fails.
 *
 * <p>
 * The {@link ExpectedFailureAction#getFailureAction() failure action} is a single atomic action:
 * exactly the step that is expected to fail. An {@link ActionChain} (also a
 * {@link ConditionalAction}) or a {@link DynamicAction} (e.g. an {@link IncludeScriptAction
 * included script} or a script template) is rejected with a configuration error when the script is
 * loaded. A chain is not accepted, because "some step of the chain fails" is also satisfied when an
 * earlier step fails for an unrelated reason. The steps leading to the expected failure are written
 * as regular actions in front of the {@link ExpectedFailureAction}; only the step that is expected
 * to fail is wrapped:
 * </p>
 *
 * <pre>
 * &lt;action class="...SomeSetupAction" .../&gt;
 * &lt;action class="com.top_logic.layout.scripting.runtime.action.ExpectedFailureActionOp"
 *     expected-failure-message="..."&gt;
 *     &lt;failure-action class="...TheFailingAction" .../&gt;
 * &lt;/action&gt;
 * </pre>
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class ExpectedFailureActionOp
		extends AbstractApplicationActionOp<ExpectedFailureActionOp.ExpectedFailureAction> {

	/**
	 * Configuration of an {@link ExpectedFailureActionOp}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface ExpectedFailureAction extends ApplicationAction {

		/**
		 * The single atomic {@link ApplicationAction} expected to fail.
		 *
		 * <p>
		 * An {@link ActionChain} or a {@link DynamicAction} is rejected with a configuration error.
		 * Steps that lead to the expected failure are written as regular actions in front of this
		 * action, only the step that is expected to fail is placed here.
		 * </p>
		 */
		@Mandatory
		ApplicationAction getFailureAction();

		/**
		 * @see #getFailureAction()
		 */
		void setFailureAction(ApplicationAction value);

		/**
		 * The message that must occur in the failure message when the {@link #getFailureAction()}
		 * fails.
		 *
		 * <p>
		 * By default, the value is matched as a literal substring of the failure message. If
		 * {@link #isRegexpMode()} is set, the value is instead interpreted as a regular expression
		 * that must be {@link java.util.regex.Matcher#find() found} somewhere in the failure message;
		 * in that case regex metacharacters (e.g. <code>. ( ) [ ] { } * + ? \ ^ $ |</code>) must be
		 * escaped to match literally. When empty, any failure is accepted.
		 * </p>
		 */
		String getExpectedFailureMessage();

		/**
		 * @see #getExpectedFailureMessage()
		 */
		void setExpectedFailureMessage(String value);

		/**
		 * Whether {@link #getExpectedFailureMessage()} is interpreted as a regular expression.
		 *
		 * <p>
		 * If not set (the default), {@link #getExpectedFailureMessage()} is matched as a literal
		 * substring of the failure message. If set, it is interpreted as a regular expression.
		 * </p>
		 */
		boolean isRegexpMode();

		/**
		 * @see #isRegexpMode()
		 */
		void setRegexpMode(boolean value);

	}

	private final ApplicationActionOp<?> _failureAction;

	private final String _expectedFailureMessage;

	private final Pattern _expectedFailurePattern;

	/**
	 * Ceates a new {@link ExpectedFailureActionOp}.
	 */
	public ExpectedFailureActionOp(InstantiationContext context, ExpectedFailureAction config) {
		super(context, config);
		checkAtomic(context, config.getFailureAction());
		_failureAction = context.getInstance(config.getFailureAction());
		_expectedFailureMessage = config.getExpectedFailureMessage() == null ? "" : config.getExpectedFailureMessage();
		_expectedFailurePattern = config.isRegexpMode() ? compilePattern(context, _expectedFailureMessage) : null;
	}

	private static void checkAtomic(InstantiationContext context, ApplicationAction failureAction) {
		if (failureAction instanceof ActionChain || failureAction instanceof DynamicAction) {
			context.asI18NLog(Resources.getLogInstance()).error(
				I18NConstants.ERROR_COMPOSITE_FAILURE_ACTION__ACTION__LOCATION.fill(
					failureAction.getConfigurationInterface().getName(), failureAction.location()));
		}
	}

	private static Pattern compilePattern(InstantiationContext context, String regex) {
		try {
			return Pattern.compile(regex);
		} catch (PatternSyntaxException ex) {
			context.error("Invalid regular expression '" + regex + "' for 'expected-failure-message'.", ex);
			// Degrade to a literal match so that the action stays usable if the (already reported)
			// configuration error is ignored.
			return Pattern.compile(Pattern.quote(regex));
		}
	}

	@Override
	protected Object processInternal(ActionContext context, Object argument) throws Throwable {
		try {
			_failureAction.process(context, argument);
		} catch (ApplicationAssertion ex) {
			Throwable problem = ex;
			Set<String> allMessages = new LinkedHashSet<>();
			while (problem != null) {
				if (problem instanceof I18NFailure) {
					ResKey errorKey = ((I18NFailure) problem).getErrorKey();
					String i18nFailure = context.getDisplayContext().getResources().getString(errorKey);
					if (matches(i18nFailure)) {
						return argument;
					}
					allMessages.add(i18nFailure);
				}
				String failureMsg = problem.getMessage();
				if (matches(failureMsg)) {
					return argument;
				}
				if (failureMsg != null) {
					allMessages.add(failureMsg);
				}
				problem = problem.getCause();
			}

			ApplicationAssertions.fail(getConfig(),
				"Expected failure matching '" + _expectedFailureMessage + "', but was: "
					+ String.join(" ", allMessages));
		}
		ApplicationAssertions.fail(getConfig(),
			"Expected failure matching '" + _expectedFailureMessage + "', but action was successful.");
		return argument;
	}

	private boolean matches(String message) {
		if (message == null) {
			return false;
		}
		if (_expectedFailurePattern != null) {
			return _expectedFailurePattern.matcher(message).find();
		}
		return message.contains(_expectedFailureMessage);
	}

}

