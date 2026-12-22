/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.scripting;

import com.top_logic.layout.scripting.action.AwaitAction;
import com.top_logic.search.SearchIndexService;

/**
 * {@link AwaitAction} waiting until the index of the {@link SearchIndexService} holds every change
 * committed so far.
 *
 * <p>
 * A scripted test runs it after creating or changing objects and before searching for them.
 * </p>
 */
public interface WaitForSearchIndexAction extends AwaitAction {

	@Override
	Class<? extends WaitForSearchIndexActionOp> getImplementationClass();

}
