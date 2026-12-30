/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.element.model.copy.I18NConstants;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.DeleteRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.CommandApprovalService;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Decides whether the current user may create and delete the objects a save of editing buffers
 * creates and deletes: the rows of a table, and the parts of a composition.
 *
 * <p>
 * The decision is the one a command creating or deleting the object gets from the
 * {@link ModelAccessPolicy}: the {@link ModelAccessRights} must allow the operation, and then the
 * {@link CommandApprovalService} must approve it, asked without a command ID. A creation is approved
 * on the container of the new object, a deletion on the deleted object.
 * </p>
 *
 * <p>
 * The <code>may</code> methods tell what to offer, the <code>check</code> methods refuse the save
 * with the same decision: a refusal of the access rights with the message naming the missing right,
 * a refusal of the {@link CommandApprovalService} with the reason of its rule.
 * </p>
 */
final class StoreRights {

	private StoreRights() {
		// Static utility.
	}

	/**
	 * Whether the current user may create an object of the given type.
	 *
	 * @param type
	 *        The type of the created object.
	 * @param container
	 *        The object the new object is created in, {@code null} for none.
	 * @param reference
	 *        The attribute of the container the new object is added to, {@code null} for none.
	 */
	static boolean mayCreate(TLClass type, TLObject container, TLStructuredTypePart reference) {
		return createRefusal(type, container, reference) == null;
	}

	/**
	 * Why the current user {@link #mayCreate(TLClass, TLObject, TLStructuredTypePart) may not
	 * create} an object of the given type, {@code null} if the user may.
	 */
	static ResKey createRefusal(TLClass type, TLObject container, TLStructuredTypePart reference) {
		if (container == null) {
			return isCreateGranted(type, null, null) ? null : createDenied(type);
		}
		ExecutableState state = ModelAccessPolicy.createIn(container, reference, type, null);
		if (state.isExecutable()) {
			return null;
		}
		return isCreateGranted(type, container, reference) ? reason(state, createDenied(type)) : createDenied(type);
	}

	/**
	 * Whether one of the compositions of the given object can hold an object of the given type.
	 */
	static boolean isHeldBelow(TLClass type, TLObject container) {
		return !compositionsHolding(type, TLFormObjectBase.editedObject(container)).isEmpty();
	}

	/**
	 * Why the current user may create an object of the given type in none of the compositions of the
	 * given object that {@link #isHeldBelow(TLClass, TLObject) can hold} it, {@code null} if the user
	 * may in one of them.
	 *
	 * <p>
	 * This tells what to offer while it is not known yet which composition receives the object. The
	 * save checks the creation in the one that does. In an object that is not stored yet, the user may
	 * create a type whose creation is offered at all.
	 * </p>
	 *
	 * @param container
	 *        The object holding the new object, or the buffer editing it.
	 */
	static ResKey createBelowRefusal(TLClass type, TLObject container) {
		TLObject holder = TLFormObjectBase.editedObject(container);
		if (holder.tTransient()) {
			return ModelAccessPolicy.isOffered(SimpleBoundCommandGroup.CREATE, type) ? null : createDenied(type);
		}
		ResKey result = null;
		for (TLReference composition : compositionsHolding(type, holder)) {
			ResKey refusal = createRefusal(type, holder, composition);
			if (refusal == null) {
				return null;
			}
			if (result == null) {
				result = refusal;
			}
		}
		return result;
	}

	private static List<TLReference> compositionsHolding(TLClass type, TLObject container) {
		List<TLReference> result = new ArrayList<>();
		for (TLStructuredTypePart part : container.tType().getAllParts()) {
			if (part instanceof TLReference reference && reference.isComposite() && !reference.isDerived()
				&& TLModelUtil.isCompatibleType(reference.getType(), type)) {
				result.add(reference);
			}
		}
		return result;
	}

	/**
	 * Checks that the current user {@link #mayCreate(TLClass, TLObject, TLStructuredTypePart) may
	 * create} an object of the given type.
	 *
	 * @throws TopLogicException
	 *         If the user may not create the object.
	 */
	static void checkCreate(TLClass type, TLObject container, TLStructuredTypePart reference) {
		ResKey refusal = createRefusal(type, container, reference);
		if (refusal != null) {
			throw new TopLogicException(refusal);
		}
	}

	/**
	 * Checks that the access rights allow the current user to create an object of the given type,
	 * without asking the {@link CommandApprovalService}.
	 *
	 * <p>
	 * This is the check for a container that is itself created by the running save: the state of an
	 * object that is not stored yet refuses nothing.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If the user has no right to create the object.
	 */
	static void checkCreateGranted(TLClass type, TLObject container, TLStructuredTypePart reference) {
		if (!isCreateGranted(type, container, reference)) {
			throw new TopLogicException(createDenied(type));
		}
	}

	private static boolean isCreateGranted(TLClass type, TLObject container, TLStructuredTypePart reference) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		return reference == null
			? rights.isAllowedCreate(TLContext.currentUser(), type, container)
			: rights.isAllowedCreate(TLContext.currentUser(), container, reference, type);
	}

	private static ResKey createDenied(TLClass type) {
		return I18NConstants.ERROR_PERSIST_PERMISSION_DENIED__TYPE.fill(type);
	}

	/**
	 * Whether the current user may write one of the attributes of the given stored object.
	 */
	static boolean mayWriteAny(TLObject object) {
		return object.tType().getAllParts().stream().anyMatch(part -> AttributeModeTracker.isWritable(object, part));
	}

	/**
	 * Whether the given stored object is held in a composition of the given container, directly or
	 * within another part of it.
	 */
	static boolean isPartOf(TLObject object, TLObject container) {
		for (TLObject holder = object.tContainer(); holder != null; holder = holder.tContainer()) {
			if (holder == container) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Why the current user may not write the given attribute of the given stored object,
	 * {@code null} if the user may.
	 */
	static ResKey writeRefusal(TLObject object, TLStructuredTypePart attribute) {
		return refusal(ModelAccessPolicy.onAttribute(SimpleBoundCommandGroup.WRITE, object, attribute),
			ModelAccessPolicy.deniedReason(SimpleBoundCommandGroup.WRITE));
	}

	/**
	 * Checks that the {@link CommandApprovalService} does not refuse to modify the given object in
	 * the state it has now.
	 *
	 * <p>
	 * To be asked once for an object a save changes, before the save writes anything: what the save
	 * itself writes must not decide. The right to write each changed attribute is checked
	 * separately. An object that is not stored yet refuses nothing.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If a rule refuses the modification.
	 */
	static void checkModification(TLObject object) {
		TLObject stored = TLFormObjectBase.editedObject(object);
		if (stored.tTransient()) {
			return;
		}
		ResKey refusal = refusal(ModelAccessPolicy.approval(SimpleBoundCommandGroup.WRITE, stored, null),
			ModelAccessPolicy.deniedReason(SimpleBoundCommandGroup.WRITE));
		if (refusal != null) {
			throw new TopLogicException(refusal);
		}
	}

	/**
	 * Whether the current user may delete the given stored object.
	 */
	static boolean mayDelete(TLObject object) {
		return deletion(object).isExecutable();
	}

	/**
	 * Why the current user {@link #mayDelete(TLObject) may not delete} the given stored object,
	 * {@code null} if the user may.
	 */
	static ResKey deleteRefusal(TLObject object) {
		return refusal(deletion(object), deleteDenied(object));
	}

	/**
	 * Checks that the current user {@link #mayDelete(TLObject) may delete} the given stored object.
	 *
	 * @throws TopLogicException
	 *         If the user may not delete the object, without the right to delete it the refusal of
	 *         {@link DeleteRight#checkDeletePermission(TLObject)}.
	 */
	static void checkDelete(TLObject object) {
		DeleteRight.checkDeletePermission(object);
		ResKey refusal = deleteRefusal(object);
		if (refusal != null) {
			throw new TopLogicException(refusal);
		}
	}

	/**
	 * Checks that the current user {@link #mayDelete(TLObject) may delete} each part that the given
	 * new value takes out of the given composition.
	 *
	 * @param container
	 *        The stored object whose attribute changes.
	 * @param attribute
	 *        The changed attribute. One that is no composition takes out no part.
	 * @param newValue
	 *        The new value, see
	 *        {@link DeleteRight#removedParts(TLObject, TLStructuredTypePart, Object)}.
	 * @throws TopLogicException
	 *         If the user may not delete one of the parts, without the right to delete it the refusal
	 *         of {@link DeleteRight#checkRemovedParts(TLObject, TLStructuredTypePart, Object)}.
	 */
	static void checkRemovedParts(TLObject container, TLStructuredTypePart attribute, Object newValue) {
		if (!(attribute instanceof TLReference)) {
			return;
		}
		DeleteRight.checkRemovedParts(container, attribute, newValue);
		for (TLObject removed : DeleteRight.removedParts(container, attribute, newValue)) {
			checkDelete(removed);
		}
	}

	private static ExecutableState deletion(TLObject object) {
		return ModelAccessPolicy.onObject(SimpleBoundCommandGroup.DELETE, object, null, null);
	}

	/**
	 * Whether the given {@link #deleteRefusal(TLObject) refusal} is the missing right, whose message
	 * names the object already.
	 */
	static boolean isDeleteDenied(ResKey refusal) {
		return com.top_logic.model.security.I18NConstants.DELETE_PERMISSION_DENIED__OBJECT
			.equals(refusal.plain());
	}

	private static ResKey deleteDenied(TLObject object) {
		return com.top_logic.model.security.I18NConstants.DELETE_PERMISSION_DENIED__OBJECT.fill(object);
	}

	/**
	 * The {@link #reason(ExecutableState, ResKey) reason} of a refusal, {@code null} for an
	 * executable state.
	 */
	private static ResKey refusal(ExecutableState state, ResKey genericReason) {
		return state.isExecutable() ? null : reason(state, genericReason);
	}

	/**
	 * The reason of the given refusal, the given generic one for a refusal that gives none because it
	 * hides the command.
	 */
	private static ResKey reason(ExecutableState refusal, ResKey genericReason) {
		return refusal.isHidden() ? genericReason : refusal.getI18NReasonKey();
	}

}
