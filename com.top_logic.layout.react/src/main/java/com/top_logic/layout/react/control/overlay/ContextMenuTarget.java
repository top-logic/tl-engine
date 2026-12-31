/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import java.util.Collection;

import com.top_logic.model.TLObject;

/**
 * What a context menu was opened on, as the element of the display reports it to the
 * {@link ContextMenuTargetSink} of the enclosing menu.
 *
 * @param clicked
 *        The object of the element the menu was opened on, also when that element is one of several
 *        selected ones; {@code null} if the element stands for no object the application knows.
 * @param target
 *        What the commands of the menu act on: the whole selection when the menu was opened on a
 *        selected element, the object of that element alone otherwise. The value has the form of the
 *        selection the display publishes: a single object as itself, several as their
 *        {@link java.util.Set}, {@code null} for none.
 */
public record ContextMenuTarget(Object clicked, Object target) {

	/**
	 * The {@link ContextMenuTarget} of a menu acting on the object of the clicked element alone.
	 */
	public static ContextMenuTarget only(Object object) {
		return new ContextMenuTarget(object, object);
	}

	/**
	 * Whether there is nothing left to act on: the clicked object or everything the commands of the
	 * menu act on is deleted.
	 *
	 * <p>
	 * A selection of which only some objects are deleted is not: the commands act on the others.
	 * </p>
	 */
	public boolean isDeleted() {
		return isDeleted(clicked()) || isDeleted(target())
			|| target() instanceof Collection<?> objects && !objects.isEmpty()
				&& objects.stream().allMatch(ContextMenuTarget::isDeleted);
	}

	private static boolean isDeleted(Object value) {
		return value instanceof TLObject object && !object.tValid();
	}

}
