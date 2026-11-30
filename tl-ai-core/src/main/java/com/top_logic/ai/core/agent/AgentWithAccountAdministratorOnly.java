/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.ai.core.model.impl.AgentBase;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.util.Pointer;
import com.top_logic.util.TLContext;

/**
 * {@link ConstraintCheck} of the agent account of a stored agent, which refuses every change of an
 * agent with an agent account by a person who is no administrator.
 *
 * <p>
 * The runs of the agent that no person starts act with the rights of its agent account. Whoever
 * changes the instructions, the tools, the skills or the delegations of such an agent decides what
 * these runs do with these rights. A grant of the model rights gives an operation to a role, and
 * cannot depend on a value of the object. This check therefore refuses the commit.
 * </p>
 *
 * <p>
 * Each commit checks all attributes of a changed agent, so this check on the agent account refuses
 * the change of any attribute. The agent has an agent account if the new value or the value of the
 * last committed version names one: otherwise a commit that removes the account could change the
 * agent in the same step. Only an administrator and a system context change such an agent. The
 * commit runs its checks with the security checks switched off, so the check asks for the person of
 * the context, not for {@link ThreadContext#isAdmin()}.
 * </p>
 */
@FrameworkInternal
public class AgentWithAccountAdministratorOnly implements ConstraintCheck {

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		if (ThreadContext.isSystemContext()) {
			return null;
		}
		Person person = TLContext.currentUser();
		if (person != null && person.isAdmin()) {
			return null;
		}
		if (object.tValue(attribute) == null && committedValue(object, attribute) == null) {
			return null;
		}
		return I18NConstants.ERROR_AGENT_WITH_ACCOUNT_ADMINISTRATOR_ONLY__AGENT
			.fill(object.tValueByName(AgentBase.NAME_ATTR));
	}

	/**
	 * The value of the given attribute in the last committed version of the agent, or
	 * <code>null</code> for an agent that is not committed yet.
	 */
	private static Object committedValue(TLObject object, TLStructuredTypePart attribute) {
		TLObject agent = editedObject(object);
		if (agent.tTransient() || agent.tHandle().getState() != KnowledgeItem.State.PERSISTENT) {
			return null;
		}
		TLObject committed = WrapperHistoryUtils.getWrapper(
			HistoryUtils.getLastRevision(agent.tHandle().getKnowledgeBase().getHistoryManager()), agent);
		return committed == null ? null : committed.tValue(attribute);
	}

	/** The persistent agent that the given object is, or that a form edits. */
	private static TLObject editedObject(TLObject object) {
		TLObject result = object;
		while (result instanceof TLFormObjectBase form && form.getEditedObject() != null) {
			result = form.getEditedObject();
		}
		return result;
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		// Depends on the person who changes the agent, which is no value of the checked object.
	}

}
