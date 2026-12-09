/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.initializer;

import com.top_logic.knowledge.service.event.PendingChanges;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.TLObjectInitializers;

/**
 * Initializer to run when a new {@link TLObject} is created.
 * 
 * @see TLObjectInitializers
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public interface TLObjectInitializer {

	/**
	 * Initializes the newly created object.
	 *
	 * <p>
	 * The initializer is called within the commit of the transaction that created the object,
	 * before the lifecycle and change handlers and the commit checks. It runs without security
	 * checks: it may read and modify any object, independent of the rights of the user committing
	 * the transaction.
	 * </p>
	 *
	 * <p>
	 * The initializer is not called for an object that is re-created by a commit replaying recorded
	 * changes (e.g. when reverting its deletion, see {@link PendingChanges#isReplay()}): its state,
	 * including the objects created and the values set when it was created originally, is restored
	 * from the recorded changes.
	 * </p>
	 *
	 * @param object
	 *        The newly created element to initialize.
	 */
	void initializeObject(TLObject object);
}
