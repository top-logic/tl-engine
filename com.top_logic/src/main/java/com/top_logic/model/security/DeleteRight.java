/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.security;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * The checks of the {@link SimpleBoundCommandGroup#DELETE Delete} right: on a deleted object, and on
 * a part that the view layer deletes because the user removed it from a composition.
 *
 * <p>
 * To take a part out of a composition does not delete the part: it stays without container and can
 * be added to another one. This needs only the right to write the composition. But the view layer
 * deletes the part that the user removes from a composition, and this delete needs the right to
 * delete the part, as each delete does. The view layer uses these checks, so that the delete is
 * refused with the same message as <code>delete()</code>. Whether a single object may be
 * deleted is decided by
 * {@link ModelAccessRights#isAllowed(TLObject, com.top_logic.tool.boundsec.BoundCommandGroup)}.
 * </p>
 *
 * @see DiscoverRight
 */
public final class DeleteRight {

	private DeleteRight() {
		// Static utility.
	}

	/**
	 * Whether the current user may delete the given object.
	 */
	@FrameworkInternal
	public static boolean mayDelete(TLObject object) {
		return ModelAccessRights.getInstance().isAllowed(TLContext.currentUser(), object, SimpleBoundCommandGroup.DELETE);
	}

	/**
	 * Checks that the current user may delete the given object.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#DELETE_PERMISSION_DENIED__OBJECT}, when the user may not
	 *         delete it.
	 */
	public static void checkDeletePermission(TLObject object) {
		if (!mayDelete(object)) {
			throw new TopLogicException(I18NConstants.DELETE_PERMISSION_DENIED__OBJECT.fill(object));
		}
	}

	/**
	 * Checks that the current user may delete each part that the given new value takes out of the
	 * given composition.
	 *
	 * <p>
	 * The view layer calls this before it stores the new value, when the store deletes each part
	 * the new value takes out. A reference that is no composition takes out no part.
	 * </p>
	 *
	 * <p>
	 * The new value may take out a part the user may not discover: a dialog sees only the parts the
	 * user may discover. The refusal for such a part names the container and the attribute only, so
	 * that it does not reveal the part.
	 * </p>
	 *
	 * @param container
	 *        The object whose attribute changes.
	 * @param attribute
	 *        The changed attribute of the container.
	 * @param newValue
	 *        The new value of the attribute, see
	 *        {@link #removedParts(TLObject, TLStructuredTypePart, Object)}.
	 * @throws TopLogicException
	 *         For the first part that the new value takes out and that the user may not delete: with
	 *         {@link I18NConstants#DELETE_PERMISSION_DENIED__OBJECT} naming the part, or with
	 *         {@link I18NConstants#REMOVE_PERMISSION_DENIED__OBJECT_ATTRIBUTE} naming the container
	 *         and the attribute, when the user may not discover the part either.
	 */
	@FrameworkInternal
	public static void checkRemovedParts(TLObject container, TLStructuredTypePart attribute, Object newValue) {
		for (TLObject removed : removedParts(container, attribute, newValue)) {
			checkRemovedPart(container, attribute, removed);
		}
	}

	/**
	 * Checks that the current user may delete the given part of the given composition, see
	 * {@link #checkRemovedParts(TLObject, TLStructuredTypePart, Object)}.
	 */
	@FrameworkInternal
	public static void checkRemovedPart(TLObject container, TLStructuredTypePart attribute, TLObject part) {
		if (!mayDelete(part)) {
			throw new TopLogicException(removeRefusal(container, attribute, part));
		}
	}

	/**
	 * The parts that the given new value takes out of the given composition: each part the
	 * container holds now that the new value does not hold.
	 *
	 * <p>
	 * A store that deletes the parts taken out deletes these parts, and
	 * {@link #checkRemovedParts(TLObject, TLStructuredTypePart, Object)} checks these parts, so
	 * that the check and the delete cannot differ.
	 * </p>
	 *
	 * @param container
	 *        The object whose attribute changes.
	 * @param attribute
	 *        The changed attribute of the container. A reference that is no composition takes out
	 *        no part.
	 * @param newValue
	 *        The new value of the attribute: an object, a collection of objects, or {@code null}.
	 *        An object stands for itself, it is compared by identity with the parts the container
	 *        holds now.
	 */
	@FrameworkInternal
	public static List<TLObject> removedParts(TLObject container, TLStructuredTypePart attribute, Object newValue) {
		if (!(attribute instanceof TLReference reference) || !reference.isComposite()) {
			return List.of();
		}
		Set<Object> kept = Collections.newSetFromMap(new IdentityHashMap<>());
		kept.addAll(DiscoverRight.asCollection(newValue));
		List<TLObject> result = new ArrayList<>();
		for (Object part : DiscoverRight.asCollection(container.tValue(attribute))) {
			if (part instanceof TLObject removed && !kept.contains(removed)) {
				result.add(removed);
			}
		}
		return result;
	}

	/**
	 * The refusal of the delete of the given part, which names the part only when the current user
	 * may discover it.
	 */
	private static ResKey removeRefusal(TLObject container, TLStructuredTypePart attribute, TLObject part) {
		if (DiscoverRight.isDiscoverable(part)) {
			return I18NConstants.DELETE_PERMISSION_DENIED__OBJECT.fill(part);
		}
		return I18NConstants.REMOVE_PERMISSION_DENIED__OBJECT_ATTRIBUTE.fill(container, attribute);
	}

}
