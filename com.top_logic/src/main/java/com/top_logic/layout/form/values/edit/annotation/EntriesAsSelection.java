/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values.edit.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.TagName;

/**
 * States that the entries of a list property only hold chosen values, so that a form edits the
 * list as a selection instead of as entries.
 *
 * <p>
 * The configuration form of the React UI displays no entries for an annotated list property. It
 * displays one field for each property of the entry type, in which several values are chosen. The
 * options and their labels are those of the entry property ({@link Options}, {@link OptionLabels}).
 * </p>
 *
 * <ul>
 * <li>A field displays the values that all entries of the list hold in its property, in the order
 * of the entries, each value once.</li>
 * <li>A change of a selection replaces the entries of the list. For a property that holds one
 * value, the list gets one entry for each chosen value. For a property that holds several values,
 * the list gets one entry that holds all chosen values. A field without chosen value adds no entry.
 * The entries follow the display order of the properties. Each entry therefore holds a value in
 * exactly one property.</li>
 * <li>If the entry type has one property, its field is displayed with the label and the help text
 * of the list property. If it has several, the fields are displayed in a group under the label of
 * the list property, each field with the label and the help text of its property.</li>
 * </ul>
 *
 * <p>
 * The annotation applies to a list without {@link Key}, whose entries are configurations of exactly
 * the entry type, and in which each displayed property of the entry type is chosen among options
 * that are the stored values. A list that does not fulfil this, or that holds an entry with a value
 * the fields cannot display, is displayed as without the annotation, so that no value is lost.
 * </p>
 *
 * <p>
 * The classic UI displays an annotated property like one without the annotation.
 * </p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@TagName("entries-as-selection")
public @interface EntriesAsSelection {

	// Pure marker.

}
