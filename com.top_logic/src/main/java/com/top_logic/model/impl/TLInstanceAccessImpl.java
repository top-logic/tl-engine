/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.impl;

import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.col.EmptyClosableIterator;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLInstanceAccess;
import com.top_logic.model.TLObject;

/**
 * Transient default implementation of {@link TLInstanceAccess}.
 *
 * <p>
 * The types of a transient model, e.g. of a transient module or of a copy of the application
 * model, have no stored instances: a stored object always has a type of the persistent application
 * model. A transient instance of such a type is not registered anywhere and is therefore not found
 * either.
 * </p>
 */
final class TLInstanceAccessImpl implements TLInstanceAccess {

	@Override
	public CloseableIterator<TLObject> getAllDirectInstances(TLClass concreteClass) {
		return EmptyClosableIterator.getInstance();
	}

	@Override
	public CloseableIterator<TLObject> getAllInstances(TLClass classType) {
		return EmptyClosableIterator.getInstance();
	}

}
