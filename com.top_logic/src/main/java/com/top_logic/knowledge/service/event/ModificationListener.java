/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.event;

import java.util.EventListener;

import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.AfterCommitAction;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.db2.PersistentObject;

/**
 * {@link ModificationListener} reacts on changes within a transaction and creates a
 * {@link Modification} to execute as reaction on the given event.
 * 
 * <p>
 * The listeners are called in the commit of a transaction. In addition, they are called whenever
 * {@link KnowledgeBase#runModificationListeners()} requests their reaction before the commit. A
 * listener can therefore be called several times in one transaction. It must not react again to a
 * change it has already reacted to, see
 * {@link #createModification(KnowledgeBase, CommitActions, PendingChanges)}.
 * </p>
 * 
 * @since 5.8.0
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public interface ModificationListener extends EventListener {

	/**
	 * Reacts on the the given changes within the transaction.
	 * 
	 * <p>
	 * The implementation must not change state of any objects, but collect changes to do (e.g.
	 * select additional objects for deletion) and create a {@link Runnable} which executes the
	 * actual action (e.g. deleting the selected objects).
	 * </p>
	 * 
	 * <p>
	 * The given changes are those since the begin of the transaction, also in a further call within
	 * the same transaction. An item created before the last call is marked as
	 * {@link PendingChanges#isReported(ObjectKey) reported}. A listener that reacts to changed values
	 * records the values it has seen in {@link #recordState(KnowledgeBase, PendingChanges)} and
	 * compares with them. The listeners are not called again, if the transaction was not changed
	 * since their last call.
	 * </p>
	 * 
	 * @param kb
	 *        The {@link KnowledgeBase} sending this event.
	 * @param commitActions
	 *        The current transaction. The created {@link Modification} may register an
	 *        {@link AfterCommitAction} there, e.g. to report its changes to the user only after the
	 *        commit has succeeded. An action registered in a call before the commit is executed once
	 *        after the commit, it must not be registered again.
	 * @param changes
	 *        The created, updated and removed items of the current transaction.
	 * 
	 * @return Not <code>null</code> (see {@link Modification#NONE}).
	 */
	Modification createModification(KnowledgeBase kb, CommitActions commitActions, PendingChanges changes);

	/**
	 * Records what this listener needs to find the further changes in its next call within the same
	 * transaction.
	 * 
	 * <p>
	 * The method is called after the {@link Modification}s of all listeners have been executed on
	 * behalf of {@link KnowledgeBase#runModificationListeners()}. It is not called in the commit,
	 * since no further call follows. The implementation must not change any objects.
	 * </p>
	 * 
	 * @param kb
	 *        The {@link KnowledgeBase} sending this event.
	 * @param changes
	 *        The changes of the current transaction including those made by the
	 *        {@link Modification}s. All its created items are
	 *        {@link PendingChanges#isReported(ObjectKey) reported}.
	 *        {@link PendingChanges#getReportedState(ModificationListener)} is the state recorded
	 *        before.
	 * @return The state to find in {@link PendingChanges#getReportedState(ModificationListener)} in
	 *         the next call. <code>null</code>, if this listener needs none. The state is dropped
	 *         with the transaction.
	 */
	default Object recordState(KnowledgeBase kb, PendingChanges changes) {
		return null;
	}

	/**
	 * Reacts on the upcoming deletion of the given item.
	 * 
	 * <p>
	 * The given item is <b>not</b> deleted yet.
	 * </p>
	 * 
	 * <p>
	 * The implementation must not change state of any objects, but collect changes to do (e.g.
	 * select additional objects for deletion) and create a {@link Runnable} which executes the
	 * actual action (e.g. deleting the selected objects).
	 * </p>
	 * 
	 * @param kb
	 *        The {@link KnowledgeBase} sending this event.
	 * @param commitActions
	 *        The transaction in which the item is deleted. The created {@link Modification} may
	 *        register an {@link AfterCommitAction} there.
	 * @param item
	 *        The item scheduled for deletion.
	 * 
	 * @return Not <code>null</code> (see {@link Modification#NONE}).
	 * 
	 * @see PersistentObject#notifyUpcomingDeletion()
	 */
	Modification notifyUpcomingDeletion(KnowledgeBase kb, CommitActions commitActions, KnowledgeItem item);

}

