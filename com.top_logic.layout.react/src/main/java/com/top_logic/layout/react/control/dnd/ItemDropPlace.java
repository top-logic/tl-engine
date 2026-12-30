/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

/**
 * The {@link DropPlace} within a control that takes drops as a whole and onto its items, but not at a
 * place in their order.
 *
 * @param key
 *        The client-side key of the item the drop is made on, {@code null} beside the items.
 * @param item
 *        The business object of that item, {@code null} beside the items.
 */
public record ItemDropPlace(String key, Object item) implements DropPlace {

	/**
	 * The place beside the items, the only one of a control that takes drops as a whole only.
	 */
	public static final ItemDropPlace CONTROL = new ItemDropPlace(null, null);

	@Override
	public DropLocation location(DropMode mode) {
		switch (mode) {
			case CONTROL:
				return new DropLocation.Control();
			case ONTO:
				return key == null ? null : new DropLocation.Onto(item);
			case ORDERED:
				return null;
		}
		throw new IllegalArgumentException("Unknown drop mode: " + mode);
	}

	@Override
	public DropMarker marker(DropLocation location) {
		return location instanceof DropLocation.Onto ? DropMarker.INTO : DropMarker.CONTROL;
	}

	@Override
	public String markerKey(DropMarker marker) {
		return marker == DropMarker.CONTROL ? null : key;
	}

}
