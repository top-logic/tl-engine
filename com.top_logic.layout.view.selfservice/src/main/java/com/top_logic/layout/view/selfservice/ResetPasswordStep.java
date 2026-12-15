/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.login.ChangePasswordApplyAction;
import com.top_logic.layout.view.login.ChangePasswordStep;
import com.top_logic.layout.view.login.LoginFlow;

/**
 * {@link ChangePasswordStep} of a {@link PasswordResetFlow}: the user replaces the forgotten
 * password in the change-password dialog.
 *
 * <p>
 * The step always applies and tells the user that a new password is chosen for the account. As any
 * {@link ChangePasswordStep}, it is finished by {@link ChangePasswordApplyAction} once the new
 * password is stored, and only when it is the due step of the flow - after the second factor has
 * been confirmed.
 * </p>
 */
public class ResetPasswordStep extends ChangePasswordStep {

	/**
	 * Configuration of a {@link ResetPasswordStep}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config<I extends ResetPasswordStep> extends ChangePasswordStep.Config<I> {

		/** Configuration tag of a {@link ResetPasswordStep}. */
		String TAG_NAME = "reset-password-step";

		@Override
		@ClassDefault(ResetPasswordStep.class)
		Class<? extends I> getImplementationClass();
	}

	/**
	 * Creates a {@link ResetPasswordStep} from configuration.
	 */
	@CalledByReflection
	public ResetPasswordStep(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public boolean appliesTo(LoginFlow flow) {
		return true;
	}

	@Override
	protected ResKey reason(LoginFlow flow) {
		return I18NConstants.RESET_PASSWORD_REASON;
	}

}
