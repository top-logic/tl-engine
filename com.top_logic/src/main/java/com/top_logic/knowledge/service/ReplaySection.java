/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service;

import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.service.event.PendingChanges;

/**
 * Section of a transaction in which recorded changes are applied again.
 *
 * <p>
 * The items created while a section is open are reported as
 * {@link PendingChanges#isReplayed(ObjectKey) replayed} when the transaction is committed.
 * </p>
 *
 * @see KnowledgeBase#beginReplay()
 */
@FunctionalInterface
public interface ReplaySection extends AutoCloseable {

	/**
	 * {@link ReplaySection} of a {@link KnowledgeBase} that does not inform listeners about its
	 * commits.
	 */
	ReplaySection NONE = () -> {
		// No listeners to inform about replayed items.
	};

	/**
	 * Ends this section.
	 *
	 * <p>
	 * Items created afterwards in the same transaction are created as usual. Closing a section
	 * after the commit or rollback of its transaction has no effect.
	 * </p>
	 */
	@Override
	void close();

}
