/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.CorrectableInput;
import com.top_logic.layout.view.ViewContext;

/**
 * The displayed failures of the commands of a panel or dialog that a later command of the same
 * panel makes obsolete.
 *
 * <p>
 * A command that replaces the outcome of an earlier one - another evaluation of an entered script,
 * say - {@link #retract() takes back} the message about the earlier failure, which would otherwise
 * be read as one about the current outcome. Its own failure is
 * {@link CommandErrors#correctable(RuntimeException, CorrectableInput) reported} for this input.
 * </p>
 *
 * @see ViewContext#getScope(Class)
 */
public class RetractableFailures implements CorrectableInput {

	private final List<Runnable> _retractions = new ArrayList<>();

	/**
	 * The failures of the panel a command runs in, {@code null} for a command outside of any.
	 */
	public static RetractableFailures of(ReactContext context) {
		return context instanceof ViewContext viewContext ? viewContext.getScope(RetractableFailures.class) : null;
	}

	@Override
	public void whenCorrected(Runnable action) {
		_retractions.add(action);
	}

	/**
	 * Takes back the messages about the failures.
	 */
	public void retract() {
		List<Runnable> retractions = List.copyOf(_retractions);
		_retractions.clear();
		retractions.forEach(Runnable::run);
	}

}
