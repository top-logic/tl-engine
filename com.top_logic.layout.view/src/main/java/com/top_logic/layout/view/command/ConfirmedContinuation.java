/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link Continuation} of an action that asks the user before the chain goes on, checking after the
 * answer whether the command is still possible.
 *
 * <p>
 * While the question is open, others go on working: the object may be deleted, or changed so that a
 * rule of the command forbids it. A chain resumed then would do what is not allowed any more, or
 * nothing at all without a word. The chain is aborted instead, and the user is told the reason.
 * </p>
 *
 * <p>
 * A command that was not {@link ActionArguments#executability() possible} any more when the question
 * was asked is not checked: an earlier action of the chain has changed what its rules decide over.
 * </p>
 */
public final class ConfirmedContinuation implements Continuation {

	private final ActionArguments _arguments;

	private final Continuation _chain;

	private final boolean _possibleWhenAsked;

	/**
	 * Creates a {@link ConfirmedContinuation} when the question is asked.
	 *
	 * @param arguments
	 *        The arguments the asking action runs with.
	 * @param chain
	 *        The continuation of the asking action.
	 */
	public ConfirmedContinuation(ActionArguments arguments, Continuation chain) {
		_arguments = arguments;
		_chain = chain;
		_possibleWhenAsked = arguments.executability().isExecutable();
	}

	/**
	 * {@inheritDoc}
	 *
	 * @throws TopLogicException
	 *         The {@link CommandErrors#notExecutable(ExecutableState) refusal} if the command has
	 *         become impossible since the question was asked; the chain is aborted.
	 */
	@Override
	public void resume(Object value) {
		if (_possibleWhenAsked) {
			ExecutableState state = _arguments.executability();
			if (!state.isExecutable()) {
				_chain.abort();
				throw CommandErrors.notExecutable(state);
			}
		}
		_chain.resume(value);
	}

	@Override
	public void abort() {
		_chain.abort();
	}

	@Override
	public void proceed(Runnable part) {
		_chain.proceed(part);
	}

	@Override
	public void onAbort(Runnable compensation) {
		_chain.onAbort(compensation);
	}

	@Override
	public ButtonTone tone() {
		return _chain.tone();
	}

}
