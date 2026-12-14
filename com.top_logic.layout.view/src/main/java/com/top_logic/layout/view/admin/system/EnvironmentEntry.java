/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.util.Objects;

import com.top_logic.basic.AliasDefinition;

/**
 * One setting the application was started with: a configuration variable, an environment variable,
 * a JNDI value, a system property or a VM argument.
 *
 * <p>
 * An entry of the section {@link EnvironmentSection#CONFIG_VARIABLE} describes its
 * {@link #getVariable() variable}; every other entry carries its {@link #getValue() value}, unless
 * the value is {@link #isHidden() hidden}.
 * </p>
 *
 * @see EnvironmentFunctions#entries()
 */
public final class EnvironmentEntry {

	private final EnvironmentSection _section;

	private final String _name;

	private final AliasDefinition _variable;

	private final String _value;

	private final boolean _hidden;

	private EnvironmentEntry(EnvironmentSection section, String name, AliasDefinition variable, String value,
			boolean hidden) {
		_section = Objects.requireNonNull(section);
		_name = Objects.requireNonNull(name);
		_variable = variable;
		_value = value;
		_hidden = hidden;
	}

	/**
	 * Creates the entry of a configuration variable.
	 *
	 * @param variable
	 *        The description of the variable.
	 */
	public static EnvironmentEntry forVariable(AliasDefinition variable) {
		return new EnvironmentEntry(EnvironmentSection.CONFIG_VARIABLE, variable.getName(), variable, null, false);
	}

	/**
	 * Creates the entry of a setting that is no configuration variable.
	 *
	 * @param section
	 *        See {@link #getSection()}. Not {@link EnvironmentSection#CONFIG_VARIABLE}.
	 * @param name
	 *        See {@link #getName()}.
	 * @param value
	 *        See {@link #getValue()}.
	 * @param hidden
	 *        See {@link #isHidden()}. A hidden value is not kept.
	 */
	public static EnvironmentEntry forSetting(EnvironmentSection section, String name, String value,
			boolean hidden) {
		if (section == EnvironmentSection.CONFIG_VARIABLE) {
			throw new IllegalArgumentException("A configuration variable is created from its description.");
		}
		return new EnvironmentEntry(section, name, null, hidden ? null : value, hidden);
	}

	/**
	 * The section this entry belongs to.
	 */
	public EnvironmentSection getSection() {
		return _section;
	}

	/**
	 * The name of the entry, e.g. the name of the variable or property.
	 */
	public String getName() {
		return _name;
	}

	/**
	 * The description of the configuration variable, <code>null</code> for an entry of another
	 * {@link #getSection() section}.
	 */
	public AliasDefinition getVariable() {
		return _variable;
	}

	/**
	 * The value of an entry that is no {@link #getVariable() configuration variable},
	 * <code>null</code> for a {@link #isHidden() hidden} value, for an entry without value, and for
	 * a configuration variable.
	 */
	public String getValue() {
		return _value;
	}

	/**
	 * Whether the value of the entry must not be displayed.
	 */
	public boolean isHidden() {
		return _hidden;
	}

	@Override
	public String toString() {
		// The value is not printed, since it may be sensitive.
		return getClass().getSimpleName() + "(" + _section + ", " + _name + ")";
	}

}
