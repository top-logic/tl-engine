/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate;

import com.top_logic.basic.config.script.ScriptHidden;
import com.top_logic.knowledge.service.AfterCommitAction;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Reaction to a change of an attribute value of a persistent object, executed within the commit
 * of the change.
 *
 * <p>
 * A handler is annotated to an attribute with {@link TLChangeHandlers}. It is called when a
 * transaction that changes the value of the annotated attribute of an existing object is
 * committed, independent of the source of the change (user interface, service, import, script).
 * The call happens within the commit, before the commit checks (e.g. the model constraints) run.
 * Changes the handler makes become part of the same commit: if the commit fails, they are rolled
 * back together with the change that triggered the handler.
 * </p>
 *
 * <p>
 * A handler is not called for an object that is created or deleted in the committed transaction.
 * Changes made by handlers do not trigger handlers again.
 * </p>
 *
 * <p>
 * The handlers can also be called before the commit, see
 * {@link KnowledgeBase#runModificationListeners()}. A handler is then called again in the same
 * transaction only for a further change of the value: the old value of that call is the value after
 * the preceding call, including the changes the handlers made. An object created in the transaction
 * is treated like an existing one after its creation has been reported in such a call. The
 * transaction may still be rolled back after the handlers were called.
 * </p>
 *
 * <p>
 * A handler that must react after the commit succeeded (e.g. to inform the user) registers an
 * {@link AfterCommitAction} with the given {@link CommitActions}.
 * </p>
 *
 * @see TLChangeHandlers
 */
@FunctionalInterface
public interface TLChangeHandler {

	/**
	 * Informs this handler about a value change of the given attribute in the current transaction.
	 *
	 * @param object
	 *        The changed object. It existed before the transaction, or its creation was reported by
	 *        an earlier call of the handlers in the same transaction. It is not deleted.
	 * @param attribute
	 *        The attribute whose value has changed. This is the attribute of the object's type,
	 *        which may be an override of the annotated attribute.
	 * @param oldValue
	 *        The committed value, i.e. the value before the transaction. If the handlers have
	 *        already been called in the same transaction, the value after that call.
	 * @param newValue
	 *        The current value in the transaction.
	 * @param commitActions
	 *        Registration of actions to execute after the commit.
	 * 
	 * @implNote A TL-Script implementing this method receives the object, the attribute, the old
	 *           value and the new value, but not the commit actions.
	 */
	void changed(TLObject object, TLStructuredTypePart attribute, Object oldValue, Object newValue,
			@ScriptHidden CommitActions commitActions);

}
