/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.model.TLObject;

/**
 * Deletes objects whose retention time is over, each one independently of the others.
 */
public final class ExpiredObjects {

	private ExpiredObjects() {
		// Static helper.
	}

	/**
	 * Searches objects and deletes them one by one.
	 *
	 * <p>
	 * The search and each deletion run in a system context of their own. On a thread without a context,
	 * as that of a periodic task, each deletion therefore sees the current data, and other writes get
	 * between two deletions.
	 * </p>
	 *
	 * <p>
	 * An object that cannot be deleted is logged and does not keep the others from being deleted. One
	 * that was deleted since the search, e.g. by the same cleanup of another node of the cluster, is no
	 * error.
	 * </p>
	 *
	 * @param caller
	 *        The class cleaning up, for the system context and the log.
	 * @param search
	 *        Finds the objects to delete.
	 * @param proceed
	 *        Asked before each object. When it answers <code>false</code>, e.g. because the application
	 *        shuts down, the remaining objects are left for the next cleanup.
	 * @param deletion
	 *        Deletes and commits a single object; returns whether it did.
	 * @return How many objects were deleted.
	 */
	public static <T extends TLObject> int deleteEach(Class<?> caller, Supplier<List<T>> search,
			BooleanSupplier proceed, Predicate<T> deletion) {
		int deleted = 0;
		for (T object : ThreadContext.inSystemContext(caller, () -> search.get())) {
			if (!proceed.getAsBoolean()) {
				break;
			}
			try {
				Boolean done = ThreadContext.inSystemContext(caller,
					() -> unlessDeleted(object, () -> Boolean.valueOf(deletion.test(object))));
				if (Boolean.TRUE.equals(done)) {
					deleted++;
				}
			} catch (RuntimeException ex) {
				Logger.warn("Could not delete the expired object " + object.tId() + ": " + ex.getMessage(), ex, caller);
			}
		}
		return deleted;
	}

	/**
	 * Changes the given object or something that belongs to it, unless the object was deleted.
	 *
	 * <p>
	 * The object can also be deleted by another thread while {@code mutation} runs, which then fails to
	 * commit. That is the same case.
	 * </p>
	 *
	 * @param object
	 *        The object; may be <code>null</code>.
	 * @param mutation
	 *        The change, which commits itself.
	 * @return What {@code mutation} returned; <code>null</code> when there is no {@code object} (any
	 *         more).
	 */
	static <T> T unlessDeleted(TLObject object, Supplier<T> mutation) {
		if (object == null || !object.tValid()) {
			return null;
		}
		try {
			return mutation.get();
		} catch (RuntimeException ex) {
			HistoryUtils.updateSessionRevision();
			if (!object.tValid()) {
				return null;
			}
			throw ex;
		}
	}
}
