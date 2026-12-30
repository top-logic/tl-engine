/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.util.List;

import com.top_logic.basic.AliasDefinition;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.util.Resources;

/**
 * The functions of the page <code>admin/system/environment.view.xml</code>, which lists the
 * {@link EnvironmentFunctions#entries() settings} the application was started with, and of its
 * dialog <code>admin/system/set-config-variable.view.xml</code>.
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: every view referencing them demands the
 *           operation <code>Administration</code> itself, by its <code>access-control</code>.
 */
public class EnvironmentPage {

	/** Name of the input holding the edited configuration variable, an {@link AliasDefinition}. */
	public static final String VARIABLE = "variable";

	/**
	 * The key identifying a row: its section and its name.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        The {@link EnvironmentEntry} of the row.
	 * @return The label of the section and the name of the entry.
	 */
	public static List<String> rowKey(InputValues inputs, Object row) {
		return List.of(section(inputs, row), ((EnvironmentEntry) row).getName());
	}

	/**
	 * The label of the section of a row.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        The {@link EnvironmentEntry} of the row.
	 * @return The label of its {@link EnvironmentSection}.
	 *
	 * @see #sectionCompare(InputValues, Object, Object)
	 */
	public static String section(InputValues inputs, Object row) {
		return label(((EnvironmentEntry) row).getSection());
	}

	/**
	 * Compares two section labels by the order of their sections.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param left
	 *        The label of the first section, see {@link #section(InputValues, Object)}.
	 * @param right
	 *        The label of the second section.
	 * @return A negative number, zero, or a positive number, if the first section comes before, at
	 *         the same position as, or after the second. A label that names no section comes after
	 *         all sections.
	 */
	public static int sectionCompare(InputValues inputs, Object left, Object right) {
		return Integer.compare(position(left), position(right));
	}

	private static int position(Object label) {
		for (EnvironmentSection section : EnvironmentSection.values()) {
			if (label(section).equals(label)) {
				return section.ordinal();
			}
		}
		return EnvironmentSection.values().length;
	}

	private static String label(EnvironmentSection section) {
		return Resources.getInstance().getString(ResKey.forEnum(section));
	}

	/**
	 * The value to start editing a configuration variable with: the stored value, otherwise the
	 * value of the running configuration before references to other variables are expanded.
	 *
	 * @param inputs
	 *        The inputs of the dialog, of which {@link #VARIABLE} is read.
	 * @return The value, <code>null</code> for a protected variable and without a variable.
	 */
	public static String editValue(InputValues inputs) {
		AliasDefinition variable = (AliasDefinition) inputs.get(VARIABLE);
		if (variable == null || ConfigVariableFunctions.isProtected(variable)) {
			return null;
		}
		String stored = variable.getStoredValue();
		return stored != null ? stored : variable.getValue();
	}

}
