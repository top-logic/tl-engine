/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.model.listen.ModelScope;

/**
 * Runs a callback after each change of any object in a {@link ModelScope}, while attached.
 *
 * <p>
 * For a display that depends on state no single object or type stands for - the roles of the
 * current user, for instance, which a change of any object may give or take away - and that
 * therefore re-reads that state after every commit.
 * </p>
 *
 * <p>
 * A change that happens while detached reaches no callback; it is caught up where the observation
 * begins: {@link #attach(ModelScope)} runs the callback once, since the observer cannot tell what
 * happened since the display was decided - before its first attach as well as after a
 * {@link #detach()}.
 * </p>
 *
 * @see ChannelObjectObserver
 */
public final class AnyChangeObserver {

	private final Runnable _onChange;

	private Registration _registration;

	/**
	 * Creates an {@link AnyChangeObserver}.
	 *
	 * @param onChange
	 *        Run after every change in the observed scope, and once when the observation begins.
	 */
	public AnyChangeObserver(Runnable onChange) {
		_onChange = onChange;
	}

	/**
	 * Observes the {@link ViewContext#getModelScope() model scope} of the given context for exactly
	 * as long as the given control is attached.
	 *
	 * @param control
	 *        The control whose display depends on the observed state. The observation ends when it is
	 *        cleaned up.
	 * @param context
	 *        The context providing the model scope.
	 * @param onChange
	 *        See {@link #AnyChangeObserver(Runnable)}.
	 */
	public static void bind(ReactControl control, ViewContext context, Runnable onChange) {
		AnyChangeObserver observer = new AnyChangeObserver(onChange);
		control.addAttachListener(() -> observer.attach(context.getModelScope()));
		control.addDetachListener(observer::detach);
		control.addCleanupAction(observer::detach);
	}

	/**
	 * Begins observing the given scope, and runs the callback once.
	 *
	 * <p>
	 * Idempotent: observing again while observing changes nothing.
	 * </p>
	 *
	 * @param scope
	 *        The scope to observe; {@code null} for a display built outside a browser window, which
	 *        observes nothing but stays consistent - it can be detached and attached like any other.
	 */
	public void attach(ModelScope scope) {
		if (_registration != null) {
			return;
		}
		_registration = scope == null ? Registration.NONE : scope.addModelListener(change -> _onChange.run());
		_onChange.run();
	}

	/**
	 * Stops observing.
	 *
	 * <p>
	 * Idempotent: stopping again while not observing changes nothing.
	 * </p>
	 */
	public void detach() {
		if (_registration == null) {
			return;
		}
		_registration.dispose();
		_registration = null;
	}

}
