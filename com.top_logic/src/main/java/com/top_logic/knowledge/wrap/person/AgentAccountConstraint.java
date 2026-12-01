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
 * administrator} or the responsible person of another account, and an account that is no agent
 * account but has a responsible person.
 *
 * <p>
 * An administrator bypasses every check of the model rights. A run of an agent account acts with
 * the rights of the account, without a person who watches it, so its rights must come from its
 * roles only. A responsible person answers the requests of the runs of an agent account, which an
 * agent account cannot do, since it never logs in. The responsible person reads the chats of the
 * account. Thus the mark of an account that has a responsible person cannot be cleared: an
 * administrator removes the responsible person first. The check does not remove the responsible
 * person silently.
 * </p>
 *
 * <p>
 * Each commit checks all attributes of a changed account, so this check also refuses an agent
 * account that becomes an administrator.
 * </p>
 */
@FrameworkInternal
public class AgentAccountConstraint implements ConstraintCheck {

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		if (!Boolean.TRUE.equals(object.tValue(attribute))) {
			TLStructuredTypePart responsible = object.tType().getPart(Person.RESPONSIBLE_PERSON_ATTR);
			if (responsible != null && object.tValue(responsible) != null) {
				return I18NConstants.ERROR_AGENT_ACCOUNT_HAS_RESPONSIBLE_PERSON;
			}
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
			|| !(account.tType().getPart(Person.RESPONSIBLE_PERSON_ATTR) instanceof TLReference responsible)) {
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
		TLStructuredTypePart responsible = object.tType().getPart(Person.RESPONSIBLE_PERSON_ATTR);
		if (responsible != null) {
			trace.add(Pointer.create(object, responsible));
		}
	}

}
