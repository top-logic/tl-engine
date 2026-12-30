/*
 * SPDX-FileCopyrightText: 2010 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.AbstractTransaction;
import com.top_logic.knowledge.service.AfterCommitAction;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.error.TopLogicException;

/*package protected*/
/**
 * {@link Transaction} implementation of {@link DBKnowledgeBase}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
class TransactionImpl extends AbstractTransaction {

	/**
	 * The context of this transaction and all {@link #outer} transactions.
	 */
	private final DefaultDBContext context;

	/**
	 * @see #getOuter()
	 */
	private final TransactionImpl outer;

	/**
	 * @see #isAnonymous()
	 */
	private boolean anonymous;
	
	/**
	 * Whether the transaction has started implicitly by the first modification
	 * operation.
	 *
	 * @see KnowledgeBase#begin()
	 */
	private boolean autoBegin;

	/**
	 * The failure of an invalidated transaction.
	 *
	 * <p>
	 * Since nested transactions are not fully supported, the
	 * {@link #getOuter()} transaction is marked invalid upon a rollback of a
	 * nested transaction.
	 * </p>
	 */
	private TopLogicException _failure;

	/** @see #isReasonKnown() */
	private boolean _reasonKnown;

	/**
	 * @see #internalGetCommitRevision()
	 */
	private Revision revision;

	/**
	 * Creates a named top-level {@link TransactionImpl}.
	 *
	 * @param anonymous
	 *        Whether this is an anonymous transaction that is created by a call to the legacy begin
	 *        method.
	 * @param autoBegin
	 *        Whether this is a autobegin transaction (legacy).
	 * @param commitMessage
	 *        The commit message for the corresponding {@link #commit()}.
	 */
	public TransactionImpl(DefaultDBContext context, boolean anonymous, boolean autoBegin, ResKey commitMessage) {
		super(context.kb, commitMessage);
		this.context = context;
		this.anonymous = anonymous;
		this.outer = null;
		this.autoBegin = autoBegin;
	}

	/**
	 * Creates a named nested {@link TransactionImpl}.
	 *
	 * @param outer
	 *        The nesting outer {@link TransactionImpl}.
	 * @param commitMessage
	 *        The commit message for the corresponding {@link #commit()}.
	 */
	public TransactionImpl(DefaultDBContext context, TransactionImpl outer, boolean anonymous, ResKey commitMessage) {
		super(context.kb, commitMessage);
		this.context = context;
		this.outer = outer;
		this.anonymous = anonymous;
		this.autoBegin = false;
	}

	/**
	 * The outer {@link TransactionImpl} of a nested transaction.
	 *
	 * <p>
	 * This field is <code>null</code>, if this represents the outermost
	 * transaction.
	 * </p>
	 */
	public TransactionImpl getOuter() {
		return outer;
	}
	
	/**
	 * Whether this transaction was started by the legacy begin API that
	 * makes nesting checks impossible.
	 *
	 * @see KnowledgeBase#begin()
	 */
	public boolean isAnonymous() {
		return anonymous;
	}

	@Override
	public boolean isNested() {
		return outer != null;
	}
	
	@Override
	public void afterCommit(AfterCommitAction action) {
		context.afterCommit(action);
	}

	@Override
	protected void internalCommit() throws KnowledgeBaseException {
		this.revision = context.commitTransaction(this);
	}

	@Override
	protected void internalRollback(ResKey message, Throwable cause) {
		context.rollbackTransaction(this, message, cause);
	}

	@Override
	protected Revision internalGetCommitRevision() {
		return revision;
	}
	
	public TransactionImpl nest(boolean nestedAnonymous, ResKey nestedCommitMessage) {
    	if (autoBegin) {
    		// Fix auto-begin.
    		
    		// This is a programming error. If a nested transaction would be
			// started, the commit() matching the currently called begin would
			// not commit but only close the pseudo-nested transaction.
			Logger.warn("Attempt to start a pseudo-nested transaction after auto begin.", new Exception("StackTrace"),
				TransactionImpl.class);

    		this.autoBegin = false;
    		this.anonymous = nestedAnonymous;
    		return this;
    	} else {
    		return new TransactionImpl(context, this, nestedAnonymous, nestedCommitMessage);
    	}
	}
	
	/**
	 * Whether this transaction is invalidated.
	 *
	 * <p>
	 * The commit of an invalidated transaction fails with {@link #getFailure()}.
	 * </p>
	 */
	public boolean hasError() {
		return _failure != null;
	}

	/**
	 * Why this transaction cannot be committed, <code>null</code> if it {@link #hasError() is not
	 * invalidated}.
	 *
	 * <p>
	 * Its message is the reason for the user, its stack trace the place that invalidated this
	 * transaction.
	 * </p>
	 */
	public TopLogicException getFailure() {
		return _failure;
	}

	/**
	 * Whether {@link #getFailure()} names the reason the caller of a rollback gave.
	 */
	boolean isReasonKnown() {
		return _reasonKnown;
	}

	/**
	 * Marks this transaction as invalid.
	 *
	 * <p>
	 * The first failure is kept, unless only the given one names a reason.
	 * </p>
	 *
	 * @param failure
	 *        See {@link #getFailure()}.
	 * @param reasonKnown
	 *        See {@link #isReasonKnown()}.
	 */
	void setFailure(TopLogicException failure, boolean reasonKnown) {
		assert failure != null;
		if (_failure == null || (reasonKnown && !_reasonKnown)) {
			_failure = failure;
			_reasonKnown = reasonKnown;
		}
	}

	@Override
	protected void appendProperties(StringBuilder builder) {
		super.appendProperties(builder);
		
		builder.append(", context=");
		builder.append(context);
	}

}
