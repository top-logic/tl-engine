/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.button;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.ReactContext;

/**
 * {@link CommandModel} assembled from a label, an action, and optional state predicates.
 *
 * <p>
 * For commands created programmatically, where the label and executability are known to the creating
 * code and no dedicated model class is warranted. Executability, visibility, and the
 * {@link #isActive() active} state are evaluated on every read through the configured
 * {@link BooleanSupplier}s, so a model may be built once and reused while the state it depends on
 * changes.
 * </p>
 */
public final class SimpleCommandModel implements CommandModel {

	private final String _name;

	private String _label;

	private final ButtonAction _action;

	private ThemeImage _image;

	private String _tooltip;

	private String _description;

	private String _descriptionDark;

	private String _clique;

	private String _cssClasses;

	private CommandPlacement _placement = CommandPlacement.NONE;

	private BooleanSupplier _executable = () -> true;

	private BooleanSupplier _visible = () -> true;

	private BooleanSupplier _active = () -> false;

	private boolean _toggle;

	private final List<Runnable> _stateChangeListeners = new ArrayList<>();

	private SimpleCommandModel(String name, String label, ButtonAction action) {
		_name = name;
		_label = label;
		_action = action;
	}

	/**
	 * Creates a {@link SimpleCommandModel}.
	 *
	 * @param name
	 *        The command name, used for scope lookup. May be {@code null}.
	 * @param label
	 *        The resolved label to display.
	 * @param action
	 *        The action to run on execution.
	 * @return The new model, to be further configured through its setters.
	 */
	public static SimpleCommandModel create(String name, String label, ButtonAction action) {
		return new SimpleCommandModel(name, label, action);
	}

	/**
	 * Sets the {@link #getLabel() label}.
	 *
	 * <p>
	 * A button already showing the command takes the new label with the next
	 * {@link #fireStateChanged() state change}.
	 * </p>
	 *
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setLabel(String label) {
		_label = label;
		return this;
	}

	/**
	 * Sets the {@link #getImage() image}.
	 *
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setImage(ThemeImage image) {
		_image = image;
		return this;
	}

	/**
	 * Sets the {@link #getTooltip() tooltip}.
	 *
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setTooltip(String tooltip) {
		_tooltip = tooltip;
		return this;
	}

	/**
	 * Sets the {@link #getDescription() description} for both appearances.
	 *
	 * @param light
	 *        The description.
	 * @param dark
	 *        The {@link #getDescriptionDark() description} while the operating system prefers a dark
	 *        appearance.
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setDescription(String light, String dark) {
		_description = light;
		_descriptionDark = dark;
		return this;
	}

	/**
	 * Sets the {@link #getClique() clique}.
	 *
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setClique(String clique) {
		_clique = clique;
		return this;
	}

	/**
	 * Sets the {@link #getCssClasses() CSS classes}.
	 *
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setCssClasses(String cssClasses) {
		_cssClasses = cssClasses;
		return this;
	}

	/**
	 * Sets the {@link #getPlacement() placement}.
	 *
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setPlacement(CommandPlacement placement) {
		_placement = placement;
		return this;
	}

	/**
	 * Sets the predicate deciding {@link #isExecutable() executability}.
	 *
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setExecutable(BooleanSupplier executable) {
		_executable = executable;
		return this;
	}

	/**
	 * Sets the predicate deciding {@link #isVisible() visibility}.
	 *
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setVisible(BooleanSupplier visible) {
		_visible = visible;
		return this;
	}

	/**
	 * Sets the predicate deciding whether the command is {@link #isActive() active}.
	 *
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setActive(BooleanSupplier active) {
		_active = active;
		return this;
	}

	/**
	 * Sets whether the command {@link #isToggle() switches a setting} on and off.
	 *
	 * @return This model for call chaining.
	 */
	public SimpleCommandModel setToggle(boolean toggle) {
		_toggle = toggle;
		return this;
	}

	/**
	 * Notifies the registered state change listeners that label, executability, visibility, or the
	 * {@link #isActive() active} state may have changed.
	 */
	public void fireStateChanged() {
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
		return _tooltip;
	}

	@Override
	public String getDescription() {
		return _description;
	}

	@Override
	public String getDescriptionDark() {
		return _descriptionDark;
	}

	@Override
	public String getClique() {
		return _clique;
	}

	@Override
	public String getCssClasses() {
		return _cssClasses;
	}

	@Override
	public boolean isExecutable() {
		return _executable.getAsBoolean();
	}

	@Override
	public boolean isVisible() {
		return _visible.getAsBoolean();
	}

	@Override
	public boolean isActive() {
		return _active.getAsBoolean();
	}

	@Override
	public boolean isToggle() {
		return _toggle;
	}

	@Override
	public CommandPlacement getPlacement() {
		return _placement;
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
