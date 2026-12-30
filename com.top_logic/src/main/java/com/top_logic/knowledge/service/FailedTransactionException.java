/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service;

import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.error.TopLogicException;

/**
 * The commit of a {@link Transaction} that has failed before, for example because a transaction
 * nested in it was rolled back.
 *
 * <p>
 * The message for the user is the reason of that failure. The {@link #getCause() cause} has the same
 * message and tells the developer where the transaction failed.
 * </p>
 */
public class FailedTransactionException extends KnowledgeBaseException implements I18NFailure {

	private final ResKey _errorKey;

	/**
	 * Creates a {@link FailedTransactionException}.
	 *
	 * @param failure
	 *        Why the transaction has failed, created at the place where it failed.
	 */
	public FailedTransactionException(TopLogicException failure) {
		super(failure.getMessage(), failure);
		_errorKey = failure.getErrorKey();
	}

	@Override
	public ResKey getErrorKey() {
		return _errorKey;
	}

}
