/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.util.Date;

import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.compact.HistoryCompactionOperation;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * The functions of the dialog <code>admin/system/compact-history.view.xml</code>: the bound the
 * dialog starts with and the description of what a compaction discards.
 *
 * <p>
 * The compaction itself is run by {@link DatabaseFunctions#compactHistory(Object)}.
 * </p>
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: every view referencing them demands the
 *           operation <code>Administration</code> itself, by its <code>access-control</code>.
 */
public class CompactHistoryPage {

	/**
	 * Name of the input holding the bound before which the history is discarded: a point in time,
	 * or the commit number of a revision.
	 */
	public static final String BOUND = "bound";

	/**
	 * The point in time a compaction of the history is offered for.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @return The point in time one year ago.
	 *
	 * @see HistoryCompactionOperation#defaultBeforeDate()
	 */
	public static Date defaultDate(InputValues inputs) {
		return HistoryCompactionOperation.defaultBeforeDate();
	}

	/**
	 * The revision a compaction of the history is offered for: the one the
	 * {@link #defaultDate(InputValues) offered point in time} is resolved to.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @return The commit number, <code>null</code> if no revision was committed until then.
	 *
	 * @see DatabaseFunctions#compactionRevision(Object)
	 */
	public static Double defaultRevision(InputValues inputs) {
		return DatabaseFunctions.compactionRevision(defaultDate(inputs));
	}

	/**
	 * Describes what a compaction of the history before the entered bound discards: the revision
	 * the history is collapsed into, the time it was committed at and the number of revisions
	 * before it.
	 *
	 * @param inputs
	 *        The inputs of the dialog, of which {@link #BOUND} is read.
	 * @return The description, <code>null</code> without a bound.
	 *
	 * @throws TopLogicException
	 *         If the bound is neither a point in time nor a number.
	 */
	public static String info(InputValues inputs) {
		Object before = inputs.get(BOUND);
		if (before == null) {
			return null;
		}
		long upper = DatabaseFunctions.resolveCompactionRevision(before);
		int discarded = HistoryCompactionOperation.discardedRevisions(upper);
		ResKey info;
		if (discarded == 0) {
			info = I18NConstants.DATABASE_COMPACTION_NOTHING;
		} else {
			Date date = new Date(PersistencyLayer.getKnowledgeBase().getHistoryManager().getRevision(upper).getDate());
			info = I18NConstants.DATABASE_COMPACTION_TARGET__REVISION_DATE_DISCARDED.fill(Long.valueOf(upper), date,
				Integer.valueOf(discarded));
		}
		return Resources.getInstance().getString(info);
	}

}
