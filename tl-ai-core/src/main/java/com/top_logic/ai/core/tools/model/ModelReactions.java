/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.util.HashSet;
import java.util.Set;

import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ToolChangeSet;
import com.top_logic.ai.core.tools.I18NConstants;
import com.top_logic.ai.core.tools.refusal.ApplicationRefusals;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.ScriptAbort;

/**
 * The reactions of the model to a change - initializers, handlers of attributes and types, and other
 * listeners - called by a tool that changes data, before it checks and reports the change.
 *
 * <p>
 * A reaction works with values that the user may not see. Of what it does, only this reaches the
 * language model: the changes of objects and attributes that the user may see, and the text of a
 * reaction that refuses the change with the TL-Script function <code>throw()</code>, which the
 * application has written for the user who makes the change. The text of each other failure is
 * written to the log only.
 * </p>
 */
public final class ModelReactions {

	private ModelReactions() {
		// Static utility.
	}

	/**
	 * Calls the reactions to all changes of the open transaction they were not yet called for.
	 *
	 * @throws ChangeRefused
	 *         If a reaction fails. The transaction can no longer be committed.
	 */
	public static void run(KnowledgeBase kb) throws ChangeRefused {
		conceal(kb);
		try {
			kb.runModificationListeners();
		} catch (RuntimeException ex) {
			throw refusal(ex);
		}
	}

	/**
	 * Conceals from the user what the reactions do in the open transaction, until it is committed. Called
	 * before the first change of a tool, since a deletion calls its handlers at once.
	 *
	 * @see KnowledgeBase#concealReactions()
	 */
	public static void conceal(KnowledgeBase kb) {
		kb.concealReactions();
	}

	/**
	 * What may be passed on of a failure in the open transaction: the given one, or a
	 * {@link ChangeRefused} for the failure of a reaction, for example of a handler that a deletion
	 * in a script called.
	 *
	 * @param failure
	 *        The failure, before the transaction is rolled back.
	 */
	public static RuntimeException disclosed(RuntimeException failure, KnowledgeBase kb) {
		return ToolChangeSet.isReactionFailure(kb, failure) ? refusal(failure) : failure;
	}

	private static ChangeRefused refusal(RuntimeException failure) {
		for (Throwable cause : ExceptionUtil.getCauseChain(failure)) {
			if (cause instanceof ScriptAbort abort) {
				return new ChangeRefused(ApplicationRefusals.refusal()
					.addReason(ApplicationRefusals.reason(abort.getErrorKey())));
			}
		}
		Logger.error("A reaction of the model to a change made by a tool failed.", failure, ModelReactions.class);
		return new ChangeRefused(ApplicationRefusals.refusal()
			.addReason(ApplicationRefusals.reason(I18NConstants.ERROR_REACTION_FAILED)));
	}

	/**
	 * The rights an answer about the open transaction is written with: the given ones without the
	 * objects that a {@link com.top_logic.ai.core.security.ToolChangeSet.Creation#byRule() rule of the
	 * application} created.
	 *
	 * <p>
	 * An object that is not yet committed is visible to everybody, because the roles on it are
	 * computed in the commit. This is right for an object the user created. An object that a reaction
	 * created is {@link #conceal(KnowledgeBase) concealed} from the user anyway. For an account that sees
	 * everything, and for the object of a function without security checks, which the calling script
	 * goes on working with, the answer leaves it out: it is named by its type only.
	 * </p>
	 */
	public static ModelSecurity answerRights(ModelSecurity security, KnowledgeBase kb) {
		Set<TLObject> created = new HashSet<>();
		for (ToolChangeSet.Creation creation : ToolChangeSet.pending(kb).created()) {
			if (creation.byRule()) {
				created.add(creation.object());
			}
		}
		return ModelSecurity.withoutObjects(security, created);
	}

}
