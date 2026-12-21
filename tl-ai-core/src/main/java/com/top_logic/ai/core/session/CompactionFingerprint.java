/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.session;

import java.util.List;

import com.top_logic.ai.core.message.HistoryDigest;
import com.top_logic.ai.core.message.Message;

/**
 * Fingerprint of a message history, used to decide whether a {@link CompactionSidecar} still
 * describes the history it was written for.
 *
 * <h2>What is hashed, and why exactly that</h2>
 *
 * <p>
 * The fingerprint covers <b>role and content</b> - what the model was shown - and nothing
 * that is regenerated on the way through storage. Specifically it excludes:
 * </p>
 * <ul>
 * <li><b>Message ids and timestamps.</b> {@link ConversationLogReplay} mints a fresh
 * {@link java.util.UUID} and an {@link java.time.Instant#now()} for every message it
 * rebuilds, so hashing either would make the fingerprint differ from itself on the next
 * reload. This is the trap that broke the first version of the same design in cline
 * (issue 12747): every save was rejected as stale, and the session re-compacted on every
 * single turn.</li>
 * <li><b>Token usage and finish reason.</b> Replay attributes a turn's cumulative usage to
 * every assistant message it emits and labels them all {@code "stop"}; neither says
 * anything about the content.</li>
 * <li><b>Thinking continuity tokens.</b> They are opaque provider bookkeeping and say nothing
 * about what the model was shown.</li>
 * </ul>
 *
 * <p>
 * Everything else a replayed message carries <em>is</em> hashed, including tool call ids -
 * those are the part ids from the canonical log, they survive storage unchanged, and
 * call-to-result pairing depends on them.
 * </p>
 *
 * <h2>Versioning</h2>
 *
 * <p>
 * {@link #VERSION} is both stored alongside the fingerprint and mixed into the hash. Change
 * it whenever the projection {@link HistoryDigest#recorded(String)} changes: sidecars written by an
 * older version then fail to match once, are dropped, and are replaced by the next compaction. There is
 * nothing to migrate - a sidecar is a cache over a canonical log that is still complete.
 * </p>
 */
public final class CompactionFingerprint {

	/**
	 * Version of the projection and hash seed.
	 *
	 * @see CompactionSidecar#fingerprintVersion()
	 */
	public static final int VERSION = 1;

	private static final String SEED = "tl-ai/compaction-prefix/v" + VERSION;

	private CompactionFingerprint() {
		// Static utility.
	}

	/**
	 * The fingerprint of the given message history, as a lower-case hex digest.
	 */
	public static String of(List<Message> messages) {
		HistoryDigest digest = HistoryDigest.recorded(SEED);
		for (Message message : messages) {
			digest.message(message);
		}
		return digest.value();
	}
}
