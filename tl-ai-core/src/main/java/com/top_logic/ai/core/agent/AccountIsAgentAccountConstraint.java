/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.util.Pointer;

/**
 * {@link ConstraintCheck} of the account of a stored agent, which refuses an account that is no
 * {@link Person#isAgentAccount() agent account}.
 *
 * <p>
 * The runs of an agent without a person must not act as an account with which a person logs in.
 * </p>
 */
@FrameworkInternal
public class AccountIsAgentAccountConstraint implements ConstraintCheck {

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		if (object.tValue(attribute) instanceof Person account && !account.isAgentAccount()) {
			return I18NConstants.ERROR_NO_AGENT_ACCOUNT_LINKED__ACCOUNT.fill(account.getName());
		}
		return null;
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		// Depends on the value only: the mark of the named account is no value of the checked object.
	}

}
