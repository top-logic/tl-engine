/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.form;

import java.util.function.Function;

import com.top_logic.model.TLObject;
import com.top_logic.model.util.Pointer;

/**
 * Lookup for form overlay objects. Replaces {@code FormContext} in constraint and tracing APIs.
 *
 * <p>
 * Both {@code FormValidationModel} (new system) and {@code AttributeUpdateContainer} (legacy
 * system) implement this interface.
 * </p>
 */
public interface OverlayLookup {

	/**
	 * Finds the overlay for a persistent object.
	 *
	 * <p>
	 * If the given object is itself an overlay {@link TLObject}, it is returned directly. If a
	 * persistent object has an overlay registered in this lookup, the overlay is returned. Otherwise
	 * returns {@code null}, meaning callers should fall back to reading from the persistent object
	 * directly.
	 * </p>
	 *
	 * @param object
	 *        The object to find the overlay for.
	 * @return The overlay, or {@code null} if no overlay exists.
	 */
	TLObject getExistingOverlay(TLObject object);

	/**
	 * All overlays managed by this lookup.
	 *
	 * <p>
	 * Includes overlays for newly created objects (which have no persistent base object). Used by
	 * cross-object constraints that need to discover all objects in the form.
	 * </p>
	 */
	Iterable<? extends TLObject> getOverlays();

	/**
	 * Whether saving the edit deletes the given object: its row was removed, or it is part of a
	 * removed object.
	 *
	 * <p>
	 * A cross-object constraint ignores such an object, although it is still stored.
	 * </p>
	 *
	 * @param object
	 *        A stored object, a new object, or an overlay standing for one of them.
	 */
	default boolean isDeleted(TLObject object) {
		return false;
	}

	/**
	 * The compositions that saving the edit puts objects into.
	 *
	 * <p>
	 * An object moved in the edit still has its former {@link TLObject#tContainer() container} until
	 * the edit is saved, and a new object the one it was created within.
	 * </p>
	 *
	 * @return A function to be used as long as nothing is edited further. It gets a stored object, a
	 *         new object, or an overlay standing for one of them, and returns the composition and the
	 *         object (no overlay) holding it; {@code null} if the edit adds the given object to no
	 *         composition: a stored object stays where it is, unless it is
	 *         {@link #isDeleted(TLObject) deleted}.
	 */
	default Function<TLObject, Pointer> getPlaces() {
		return object -> null;
	}
}
