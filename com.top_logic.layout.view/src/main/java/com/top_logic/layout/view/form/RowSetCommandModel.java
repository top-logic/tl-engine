/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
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

	private String _label;

	private String _tooltip;

	private ThemeImage _image;

	private final Supplier<ExecutableState> _state;

	private final ButtonAction _action;

	/** Whether the setting the command switches is on, {@code null} for a command switching none. */
	private BooleanSupplier _active;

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
	 * Sets how the command is displayed.
	 *
	 * <p>
	 * A button already showing the command takes the new display with the next
	 * {@link #fireStateChanged() state change}.
	 * </p>
	 *
	 * @param label
	 *        The {@link #getLabel() label}.
	 * @param tooltip
	 *        The {@link #getTooltip() tooltip} while the command gives no reason for being disabled,
	 *        {@code null} for none.
	 * @param image
	 *        The {@link #getImage() image}.
	 */
	void setDisplay(String label, String tooltip, ThemeImage image) {
		_label = label;
		_tooltip = tooltip;
		_image = image;
	}

	/**
	 * Makes the command {@link #isToggle() switch a setting} on and off.
	 *
	 * @param active
	 *        Whether the setting is on, see {@link #isActive()}.
	 */
	void setToggle(BooleanSupplier active) {
		_active = active;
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
		String reason = FormCommandModel.disabledReason(getExecutableState());
		return reason != null ? reason : _tooltip;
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
	public boolean isToggle() {
		return _active != null;
	}

	@Override
	public boolean isActive() {
		return _active != null && _active.getAsBoolean();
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
