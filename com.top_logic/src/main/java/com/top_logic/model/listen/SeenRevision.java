/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.listen;

import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.PersistencyLayer;

/**
 * The state of the stored objects a display was computed from.
 *
 * <p>
 * A display follows the objects it shows only while it is attached to a {@link ModelScope}. It may
 * be built long before: content that is exchanged while its container is not displayed - the branch
 * of a switch in a tab left by the user - is attached when somebody opens that container. A change
 * committed in between reaches no listener. What observes the objects of a display therefore notes
 * the {@link HistoryManager#getSessionRevision() session revision} when the display is built, and
 * asks {@link #isOutdated()} when the observation begins.
 * </p>
 *
 * <p>
 * While the revision is the same, no stored object has changed for the current session, so a display
 * that is attached right after it was built has nothing to compute again. A newer revision does not
 * tell which objects changed.
 * </p>
 *
 * <p>
 * Without a running {@link PersistencyLayer}, there are no stored objects and nothing gets outdated.
 * </p>
 */
public final class SeenRevision {

	/** The revision where there are no stored objects. */
	private static final long NONE = -1;

	private long _revision;

	/**
	 * Creates a {@link SeenRevision} for a display computed now.
	 */
	public SeenRevision() {
		update();
	}

	/**
	 * Notes that the display is computed from the objects as they are now.
	 */
	public void update() {
		_revision = current();
	}

	/**
	 * Whether a change of the stored objects became visible to the current session since the last
	 * {@link #update()}.
	 */
	public boolean isOutdated() {
		return _revision != current();
	}

	private static long current() {
		return PersistencyLayer.Module.INSTANCE.isActive()
			? PersistencyLayer.getKnowledgeBase().getHistoryManager().getSessionRevision()
			: NONE;
	}

}
