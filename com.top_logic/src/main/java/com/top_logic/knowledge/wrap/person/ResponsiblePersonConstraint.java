/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.person;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.util.Pointer;

/**
 * {@link ConstraintCheck} of the responsible person of an account, which refuses a responsible
 * person of an account that is no {@link Person#isAgentAccount() agent account}, the account
 * itself, and an agent account.
 *
 * <p>
 * The responsible person answers the requests of the runs of an agent account and reads its runs.
 * An agent account never logs in, so it cannot do this. The read right comes from a role rule over
 * this attribute, and a role rule cannot ask whether the account is an agent account. Thus only an
 * agent account has a responsible person: else the responsible person of a person would read the
 * chats of that person.
 * </p>
 *
 * @see AgentAccountConstraint
 */
@FrameworkInternal
public class ResponsiblePersonConstraint implements ConstraintCheck {

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		Object value = object.tValue(attribute);
		if (value == null) {
			return null;
		}
		if (value.equals(TLFormObjectBase.editedObject(object))) {
			return I18NConstants.ERROR_RESPONSIBLE_PERSON_IS_ACCOUNT_ITSELF;
		}
		if (value instanceof Person responsible && responsible.isAgentAccount()) {
			return I18NConstants.ERROR_RESPONSIBLE_PERSON_IS_AGENT_ACCOUNT__ACCOUNT.fill(responsible.getName());
		}
		TLStructuredTypePart mark = object.tType().getPart(Person.AGENT_ACCOUNT_ATTR);
		if (mark == null || !Boolean.TRUE.equals(object.tValue(mark))) {
			return I18NConstants.ERROR_RESPONSIBLE_PERSON_OF_NO_AGENT_ACCOUNT;
		}
		return null;
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		// The mark of the named account is no value of the checked object, but its own mark is.
		TLStructuredTypePart mark = object.tType().getPart(Person.AGENT_ACCOUNT_ATTR);
		if (mark != null) {
			trace.add(Pointer.create(object, mark));
		}
	}

}
