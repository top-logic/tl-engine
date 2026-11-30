/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.person;

import java.util.Set;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.util.Pointer;

/**
 * {@link ConstraintCheck} of the attribute {@link Person#AGENT_ACCOUNT_ATTR}, which refuses an
 * {@link Person#isAgentAccount() agent account} that is also an {@link Person#isAdmin()
 * administrator} or the responsible person of another account.
 *
 * <p>
 * An administrator bypasses every check of the model rights. A run of an agent account acts with
 * the rights of the account, without a person who watches it, so its rights must come from its
 * roles only. A responsible person answers the requests of the runs of an agent account, which an
 * agent account cannot do, since it never logs in.
 * </p>
 *
 * <p>
 * Each commit checks all attributes of a changed account, so this check also refuses an agent
 * account that becomes an administrator.
 * </p>
 */
@FrameworkInternal
public class AgentAccountConstraint implements ConstraintCheck {

	/**
	 * The name of the reference to the responsible person of an account.
	 */
	static final String RESPONSIBLE_PERSON_ATTR = "responsiblePerson";

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		if (!Boolean.TRUE.equals(object.tValue(attribute))) {
			return null;
		}
		TLStructuredTypePart admin = object.tType().getPart(Person.ADMIN_ATTR);
		if (admin != null && Boolean.TRUE.equals(object.tValue(admin))) {
			return I18NConstants.ERROR_AGENT_ACCOUNT_IS_ADMINISTRATOR;
		}
		TLObject responsibleFor = responsibleFor(object);
		if (responsibleFor != null) {
			return I18NConstants.ERROR_AGENT_ACCOUNT_IS_RESPONSIBLE_PERSON__ACCOUNT
				.fill(((Person) responsibleFor).getName());
		}
		return null;
	}

	/**
	 * An account whose responsible person the given account is, or <code>null</code>.
	 *
	 * <p>
	 * A form object has no referers. The check of the commit finds them.
	 * </p>
	 */
	private static TLObject responsibleFor(TLObject account) {
		if (account.tTransient()
			|| !(account.tType().getPart(RESPONSIBLE_PERSON_ATTR) instanceof TLReference responsible)) {
			return null;
		}
		Set<? extends TLObject> referers = account.tReferers(responsible);
		return referers.isEmpty() ? null : referers.iterator().next();
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		TLStructuredTypePart admin = object.tType().getPart(Person.ADMIN_ATTR);
		if (admin != null) {
			trace.add(Pointer.create(object, admin));
		}
	}

}
