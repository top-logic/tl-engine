/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.person;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.util.Pointer;

/**
 * {@link ConstraintCheck} of the responsible person of an account, which refuses an
 * {@link Person#isAgentAccount() agent account}.
 *
 * <p>
 * The responsible person answers the requests of the runs of an agent account and reads its runs.
 * An agent account never signs in, so it cannot do this.
 * </p>
 */
@FrameworkInternal
public class ResponsiblePersonNoAgentAccount implements ConstraintCheck {

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		if (object.tValue(attribute) instanceof Person responsible && responsible.isAgentAccount()) {
			return I18NConstants.ERROR_RESPONSIBLE_PERSON_IS_AGENT_ACCOUNT__ACCOUNT.fill(responsible.getName());
		}
		return null;
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		// Depends on the value only: the mark of the named account is no value of the checked object.
	}

}
