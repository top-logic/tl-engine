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
 * {@link ConstraintCheck} of the attribute {@link Person#AGENT_ACCOUNT_ATTR} that refuses an
 * {@link Person#isAgentAccount() agent account} that is also an {@link Person#isAdmin()
 * administrator}.
 *
 * <p>
 * An administrator bypasses every check of the model rights. A run of an agent account acts with
 * the rights of the account, without a person who watches it, so its rights must come from its
 * roles only.
 * </p>
 *
 * <p>
 * Each commit checks all attributes of a changed account, so this check also refuses an agent
 * account that becomes an administrator.
 * </p>
 */
@FrameworkInternal
public class AgentAccountNoAdministrator implements ConstraintCheck {

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		if (Boolean.TRUE.equals(object.tValue(attribute)) && Boolean.TRUE.equals(admin(object))) {
			return I18NConstants.ERROR_AGENT_ACCOUNT_IS_ADMINISTRATOR;
		}
		return null;
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		TLStructuredTypePart admin = adminPart(object);
		if (admin != null) {
			trace.add(Pointer.create(object, admin));
		}
	}

	private static Object admin(TLObject object) {
		TLStructuredTypePart admin = adminPart(object);
		return admin == null ? null : object.tValue(admin);
	}

	private static TLStructuredTypePart adminPart(TLObject object) {
		return object.tType().getPart(Person.ADMIN_ATTR);
	}

}
