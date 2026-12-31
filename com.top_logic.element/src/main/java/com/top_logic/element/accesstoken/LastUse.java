/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.accesstoken;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;

/**
 * Records at a credential, when it was last used.
 */
public final class LastUse {

	private LastUse() {
		// Static utility.
	}

	/**
	 * Stores the time of a use, unless it is already known accurately enough.
	 *
	 * <p>
	 * A credential is often used by several requests at the same moment. If one of them, possibly on
	 * another cluster node, has stored its time first, there is nothing left to do for the others.
	 * </p>
	 *
	 * @param credential
	 *        The object storing the time.
	 * @param getter
	 *        Reads the time of the last use, <code>null</code> if there was none.
	 * @param setter
	 *        Changes the time of the last use.
	 * @param now
	 *        The time of the use.
	 * @param granularity
	 *        How much older than the use the stored time may be.
	 * @param message
	 *        The commit message.
	 * @throws RuntimeException
	 *         If the time cannot be stored, and no other request has done so.
	 */
	public static void record(TLObject credential, Supplier<Date> getter, Consumer<Date> setter, Instant now,
			Duration granularity, ResKey message) {
		if (isRecorded(getter.get(), now, granularity)) {
			return;
		}
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(message)) {
			setter.accept(Date.from(now));
			tx.commit();
		} catch (RuntimeException ex) {
			if (!isRecordedByOther(credential, getter, now, granularity, ex)) {
				throw ex;
			}
		}
	}

	private static boolean isRecordedByOther(TLObject credential, Supplier<Date> getter, Instant now,
			Duration granularity, RuntimeException failure) {
		try {
			HistoryUtils.updateSessionRevision();
			return credential.tValid() && isRecorded(getter.get(), now, granularity);
		} catch (RuntimeException ex) {
			failure.addSuppressed(ex);
			return false;
		}
	}

	private static boolean isRecorded(Date lastUsed, Instant now, Duration granularity) {
		return lastUsed != null && Duration.between(lastUsed.toInstant(), now).compareTo(granularity) < 0;
	}

}
