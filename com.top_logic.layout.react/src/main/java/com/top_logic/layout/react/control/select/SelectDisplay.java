/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.select;

import com.top_logic.basic.config.ExternallyNamed;

/**
 * The shape a selection is offered in: how the options of a select field are laid out and picked
 * from.
 *
 * <p>
 * All shapes edit the same value and accept the same number of values; they differ in how much of
 * the option list is visible without acting, and therefore in how many options they suit. A list
 * that opens on demand takes one line whatever the number of options, while a cloud of toggles, a
 * bar of segments and a group of radio buttons show every option at all times and are read without
 * opening anything.
 * </p>
 *
 * @see ReactDropdownSelectControl
 */
public enum SelectDisplay implements ExternallyNamed {

	/**
	 * Offer the options in a list that opens on demand, with a filter to type in.
	 *
	 * <p>
	 * The shape for an option list of any length: it takes the room of one field, and the list is
	 * searched rather than scanned.
	 * </p>
	 */
	DROPDOWN("dropdown"),

	/**
	 * Offer every option as a toggle of its own, laid out as a cloud that wraps onto as many lines
	 * as it needs.
	 *
	 * <p>
	 * The shape for a handful of options that are picked from repeatedly - tags of an article, the
	 * days a course is held on: what is on and what is off is read at a glance, and each is changed
	 * with one click and without opening anything.
	 * </p>
	 */
	CHIPS("chips"),

	/**
	 * Offer the options as the segments of one bar, the selected one marked by a slider that moves
	 * to it.
	 *
	 * <p>
	 * The shape for a few mutually exclusive options that belong together as one setting - a period
	 * of day, week or month, a view shown as a list or a table: the bar reads as one control whose
	 * position is the value.
	 * </p>
	 */
	SEGMENTED("segmented"),

	/**
	 * Offer every option as a radio button, or as a checkbox where several values can be chosen,
	 * the options laid out one below the other or side by side.
	 *
	 * <p>
	 * The shape for a handful of mutually exclusive options in a form - a priority, a salutation,
	 * a delivery method: every option is read at a glance together with its label, and the chosen
	 * one is marked the way a form marks a choice. A field taking several values offers a checkbox
	 * for each option instead.
	 * </p>
	 */
	RADIO("radio"),

	/**
	 * Show the chosen values as the rows of a table, a column for each of their main properties,
	 * and offer further values in a list that opens on demand.
	 *
	 * <p>
	 * The shape for references whose values are not told apart by their labels alone - the
	 * members of a mailing list with name, department and e-mail address, objects sharing a label
	 * that differ in further attributes: each value is a row showing what distinguishes it, and a
	 * long list of values stays one table instead of breaking into many lines of chips.
	 * </p>
	 *
	 * <p>
	 * The table is the field of an attribute of an object in a form, which builds it instead of a
	 * select control. A select control offers the options of this shape in a list that opens on
	 * demand, see {@link #controlShape()}: in the cell of a table, say, where no table fits.
	 * </p>
	 */
	TABLE("table");

	private final String _externalName;

	private SelectDisplay(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

	/**
	 * Whether this shape shows every option at all times, rather than only those the user asks to
	 * see.
	 *
	 * <p>
	 * Such a display has nothing to open and therefore no moment at which it could fetch the
	 * options: it is handed the complete list as soon as it is displayed, and again whenever that
	 * list would otherwise go stale.
	 * </p>
	 */
	public boolean showsAllOptions() {
		return controlShape() != DROPDOWN;
	}

	/**
	 * The shape a select control offers the options of this shape in.
	 *
	 * <p>
	 * A {@link #TABLE} is built by the field of an attribute, not by the select control: a select
	 * control offers its options in a {@link #DROPDOWN}. Every other shape is its own.
	 * </p>
	 */
	public SelectDisplay controlShape() {
		return this == TABLE ? DROPDOWN : this;
	}

}
