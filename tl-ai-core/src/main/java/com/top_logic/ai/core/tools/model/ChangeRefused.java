/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import com.top_logic.ai.core.tools.refusal.ApplicationRefusals;
import com.top_logic.ai.core.tools.refusal.messages.ApplicationRefusal;

/**
 * A change that the rules of the application refuse: a violated constraint of the model, or a failed
 * handler of the model.
 *
 * <p>
 * Escapes from the tool, so that the caller rolls back the whole step: What was written cannot be
 * taken back on its own, since the handlers of the model have reacted to it.
 * </p>
 *
 * <p>
 * The message is passed on to the language model, together with the messages of the causes. The
 * exception therefore has no cause: that of a failed handler may contain values that the user must
 * not see.
 * </p>
 */
public final class ChangeRefused extends IllegalStateException {

	private final String _refusal;

	/**
	 * Creates a {@link ChangeRefused}.
	 *
	 * @param refusal
	 *        Why the application refuses the change, with nothing in it that the user must not see.
	 */
	public ChangeRefused(ApplicationRefusal refusal) {
		this(ApplicationRefusals.toJson(refusal));
	}

	private ChangeRefused(String refusal) {
		super("The application's rules refuse the change, so it was not made.\n" + refusal + "\n"
			+ ChangeAnswers.ROLLED_BACK);
		_refusal = refusal;
	}

	/**
	 * The {@link ApplicationRefusal} as JSON text.
	 */
	public String getRefusal() {
		return _refusal;
	}

}
