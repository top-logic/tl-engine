/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.layout.react.control.dnd.DropCell;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMode;

/**
 * What a declared drop is: its {@link DropMode}, and the {@link DropReference objects} its location
 * refers to, in the order of their values after the dragged objects (see {@link DropArguments}).
 *
 * <p>
 * The element declaring a drop assigns its signature: the mode decides where the drop applies, the
 * references are what the drop's scripts are told about the place it applies at. The refusal
 * function and the actions of a drop see each reference as a named argument, and the drop may
 * declare a channel for each of its references.
 * </p>
 *
 * @param mode
 *        The mode the drop applies in.
 * @param references
 *        The objects a location of {@code mode} refers to, in argument order.
 */
public record DropSignature(DropMode mode, List<DropReference> references) {

	/**
	 * A drop on the control as a whole: it refers to the {@link DropReference#TARGET target}, which
	 * is {@code null} there, and to the coordinates {@link DropReference#X} and
	 * {@link DropReference#Y} of the point on the control's surface it is made at, {@code null}
	 * where the control reports none.
	 */
	public static final DropSignature CONTROL = new DropSignature(DropMode.CONTROL,
		List.of(DropReference.TARGET, DropReference.X, DropReference.Y));

	/**
	 * A drop onto a single item: it refers to that item as its {@link DropReference#TARGET target},
	 * and to the coordinates {@link DropReference#X} and {@link DropReference#Y} of the point it is
	 * made at, relative to the upper left corner of the item, {@code null} where the control
	 * reports none.
	 */
	public static final DropSignature ONTO = new DropSignature(DropMode.ONTO,
		List.of(DropReference.TARGET, DropReference.X, DropReference.Y));

	/**
	 * A drop onto a cell of a grid: it refers to the {@link DropReference#COLUMN column value} and
	 * the {@link DropReference#ROW row value} of the cell, the latter {@code null} in a grid without
	 * rows, and to the coordinates {@link DropReference#X} and {@link DropReference#Y} of the point it
	 * is made at, {@code null} where the control reports none. The location of such a drop is an
	 * {@link DropMode#ONTO} location whose target is a {@link DropCell}; it has no
	 * {@link DropReference#TARGET target}.
	 */
	public static final DropSignature CELL = new DropSignature(DropMode.ONTO,
		List.of(DropReference.COLUMN, DropReference.ROW, DropReference.X, DropReference.Y));

	/**
	 * An insertion into a flat list of items: it refers to the item the dropped objects are inserted
	 * {@link DropReference#BEFORE before}, {@code null} for an insertion at the end.
	 */
	public static final DropSignature ORDERED_LIST =
		new DropSignature(DropMode.ORDERED, List.of(DropReference.BEFORE));

	/**
	 * An insertion into a tree: it refers to the object the dropped objects are inserted under as
	 * their {@link DropReference#PARENT parent}, and to the object they are inserted
	 * {@link DropReference#BEFORE before} among its children, {@code null} for an insertion as the
	 * last children.
	 */
	public static final DropSignature ORDERED_TREE =
		new DropSignature(DropMode.ORDERED, List.of(DropReference.PARENT, DropReference.BEFORE));

	/**
	 * The objects the given location refers to, in the order of the {@link #references()}.
	 *
	 * @param location
	 *        A location of this signature's {@link #mode()}.
	 */
	public List<Object> valuesAt(DropLocation location) {
		List<Object> result = new ArrayList<>(references.size());
		for (DropReference reference : references) {
			result.add(reference.value().apply(location));
		}
		return result;
	}

}
