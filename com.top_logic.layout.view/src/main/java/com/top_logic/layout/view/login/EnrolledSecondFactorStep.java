/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.login;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.knowledge.wrap.person.MfaRequirement;

/**
 * {@link SecondFactorLoginStep} confirming the account with one of the {@link SecondFactor}s it has
 * set up, without ever setting one up.
 *
 * <p>
 * Applies when the account has set up a second factor; the account confirms itself with it exactly
 * as in the login (one method directly, several in the choice dialog). An account without a second
 * factor passes the step, also when it is {@link MfaRequirement#REQUIRED required} to use one: the
 * step proves the account holder, and setting a factor up proves nothing. This is the step for a
 * flow that must not end in a set-up, e.g. the replacement of a forgotten password, which confirms
 * the second factor before the new password is chosen.
 * </p>
 *
 * @implNote The decision is {@link SecondFactorStep#verify(com.top_logic.knowledge.wrap.person.Person, java.util.List)}.
 *           Being a {@link SecondFactorLoginStep}, the step is finished by the dialogs of the
 *           second-factor methods, as in the login.
 */
public class EnrolledSecondFactorStep extends SecondFactorLoginStep {

	/**
	 * Configuration of an {@link EnrolledSecondFactorStep}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config<I extends EnrolledSecondFactorStep> extends SecondFactorLoginStep.Config<I> {

		/** Configuration tag of an {@link EnrolledSecondFactorStep}. */
		String TAG_NAME = "enrolled-second-factor-step";

		@Override
		@ClassDefault(EnrolledSecondFactorStep.class)
		Class<? extends I> getImplementationClass();
	}

	/**
	 * Creates an {@link EnrolledSecondFactorStep} from configuration.
	 */
	@CalledByReflection
	public EnrolledSecondFactorStep(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	protected SecondFactorStep decide(LoginFlow flow) {
		return SecondFactorStep.verify(flow.getAccount(), methods());
	}

}
