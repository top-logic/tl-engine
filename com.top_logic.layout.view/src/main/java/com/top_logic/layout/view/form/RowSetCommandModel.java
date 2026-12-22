/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonAction;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.tool.execution.ExecutableState;

/**
 * A toolbar command changing the rows of a table, whose {@link ExecutableState state} is computed
 * from the edited rows. While the command is disabled, its tooltip gives the reason of the state.
 */
final class RowSetCommandModel implements CommandModel {

	private final String _name;

	private final String _label;

	private final ThemeImage _image;

	private final Supplier<ExecutableState> _state;

	private final ButtonAction _action;

	private final List<Runnable> _stateChangeListeners = new ArrayList<>();

	/**
	 * Creates a {@link RowSetCommandModel}.
	 *
	 * @param name
	 *        The {@link #getName() name}.
	 * @param label
	 *        The {@link #getLabel() label}.
	 * @param image
	 *        The {@link #getImage() image}.
	 * @param state
	 *        Computes the current {@link #getExecutableState() state}.
	 * @param action
	 *        Performs the command.
	 */
	RowSetCommandModel(String name, String label, ThemeImage image, Supplier<ExecutableState> state,
			ButtonAction action) {
		_name = name;
		_label = label;
		_image = image;
		_state = state;
		_action = action;
	}

	/**
	 * Notifies the listeners that the {@link #getExecutableState() state} may have changed.
	 */
	void fireStateChanged() {
		for (Runnable listener : new ArrayList<>(_stateChangeListeners)) {
			listener.run();
		}
	}

	@Override
	public String getName() {
		return _name;
	}

	@Override
	public String getLabel() {
		return _label;
	}

	@Override
	public ThemeImage getImage() {
		return _image;
	}

	@Override
	public String getTooltip() {
		return FormCommandModel.disabledReason(getExecutableState());
	}

	@Override
	public ExecutableState getExecutableState() {
		return _state.get();
	}

	@Override
	public boolean isExecutable() {
		return getExecutableState().isExecutable();
	}

	@Override
	public boolean isVisible() {
		return !getExecutableState().isHidden();
	}

	@Override
	public CommandPlacement getPlacement() {
		return CommandPlacement.TOOLBAR;
	}

	@Override
	public void perform(ReactContext context) {
		_action.execute(context);
	}

	@Override
	public void addStateChangeListener(Runnable listener) {
		_stateChangeListeners.add(listener);
	}

	@Override
	public void removeStateChangeListener(Runnable listener) {
		_stateChangeListeners.remove(listener);
	}

}
