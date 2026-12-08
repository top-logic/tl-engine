/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.login;

import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewLoader;

/**
 * {@link LoginStep} showing a dialog view to the account logging in, e.g. to tell it something it
 * has to acknowledge before it gets into the application.
 *
 * <p>
 * The dialog receives the account on its {@link LoginAction#ACCOUNT_CHANNEL} channel and derives
 * what it shows from it. It ends with the action {@link ContinueLoginAction
 * <code>&lt;continue-login/&gt;</code>}, which finishes this step; closing it cancels the login.
 * Whether the step applies is the TL-Script {@link Config#getCondition() condition} over the
 * account.
 * </p>
 *
 * <p>
 * This step asks for nothing but confirmation. A step that has the account prove something must
 * not be a {@link DialogStep}: whatever dialog is due, the general
 * {@link ContinueLoginAction} finishes a step of this kind only.
 * </p>
 */
public class DialogStep extends AbstractConfiguredInstance<DialogStep.Config<?>> implements LoginStep {

	/**
	 * Configuration of a {@link DialogStep}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config<I extends DialogStep> extends LoginStep.Config<I> {

		/** Configuration tag of a {@link DialogStep}. */
		String TAG_NAME = "dialog-step";

		/** Configuration name for {@link #getView()}. */
		String VIEW = "view";

		/** Configuration name for {@link #getCondition()}. */
		String CONDITION = "condition";

		@Override
		@ClassDefault(DialogStep.class)
		Class<? extends I> getImplementationClass();

		/**
		 * The dialog view, relative to {@link ViewLoader#VIEW_BASE_PATH}.
		 *
		 * <p>
		 * The view declares the channel {@link LoginAction#ACCOUNT_CHANNEL}, which carries the
		 * account logging in, and ends with the action <code>&lt;continue-login/&gt;</code>.
		 * </p>
		 */
		@Name(VIEW)
		@Mandatory
		String getView();

		/**
		 * Decision whether the step applies to the account logging in, e.g.
		 * <code>account -> $account.get(`...`) != null</code>.
		 *
		 * <p>
		 * Without a condition, the step applies to every account.
		 * </p>
		 *
		 * <p>
		 * The condition is evaluated without access checks: it is part of the application
		 * configuration and runs before the account has a session, on behalf of the anonymous user,
		 * who may read nothing of the model. It decides only whether the step applies; what the
		 * dialog shows runs with the checks of the anonymous user.
		 * </p>
		 */
		@Name(CONDITION)
		PolymorphicConfiguration<? extends AccountCondition> getCondition();

		/**
		 * Decision whether a {@link DialogStep} applies to the account logging in.
		 *
		 * @see Config#getCondition()
		 */
		interface AccountCondition {

			/**
			 * Whether the step applies to the given account.
			 *
			 * @param account
			 *        The account logging in.
			 * @return Whether the dialog of the step is shown to the account.
			 */
			boolean appliesTo(Person account);

		}
	}

	private final Config.AccountCondition _condition;

	/**
	 * Creates a {@link DialogStep} from configuration.
	 */
	@CalledByReflection
	public DialogStep(InstantiationContext context, Config<?> config) {
		super(context, config);
		_condition = context.getInstance(config.getCondition());
	}

	@Override
	public boolean appliesTo(LoginFlow flow) {
		if (_condition == null) {
			return true;
		}
		// Trusted configuration deciding before the account has a session, see Config#getCondition().
		Person account = flow.getAccount();
		return ThreadContext.<Boolean, RuntimeException, RuntimeException> withoutSecurityChecks(
			() -> Boolean.valueOf(_condition.appliesTo(account))).booleanValue();
	}

	@Override
	public void start(ReactContext context, LoginFlow flow) {
		LoginFlow.replaceDialog(context, getConfig().getView(),
			Map.of(LoginAction.ACCOUNT_CHANNEL, flow.getAccount()));
	}

}
