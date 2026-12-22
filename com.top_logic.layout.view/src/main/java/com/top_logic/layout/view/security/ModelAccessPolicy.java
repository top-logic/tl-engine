/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.security.AccessParentFunction;
import com.top_logic.model.security.CheckedObjects;
import com.top_logic.model.security.CheckedObjects.Decision;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundChecker;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.CommandApprovalService;
import com.top_logic.util.TLContext;

/**
 * Maps a decision of the {@link ModelAccessRights} for the current user to the
 * {@link ExecutableState} of the command offering the operation.
 *
 * <p>
 * An operation on a concrete object additionally needs the approval of the
 * {@link CommandApprovalService}: the global checks configured for the type of the object (e.g. that
 * the anonymous account is neither edited nor deleted) apply to every view-layer command checking
 * the operation on the object, in the same way they apply to the commands of the classic UI. The
 * service is asked with the operation as command group and with the ID the command declares (see
 * {@link WithCommandId#getCommandId()}): a check excluding this ID does not apply to the command. An
 * operation without an ID (a command declaring none, editing a form, writing an attribute) matches
 * no condition naming a command ID. The view layer knows no component, so a condition naming a
 * component is never matched.
 * </p>
 *
 * <p>
 * The creation of an object in a container needs the approval of the
 * {@link SimpleBoundCommandGroup#CREATE creation} on the container and, when the object is added to a
 * reference of the container, also of {@link SimpleBoundCommandGroup#WRITE writing} the container,
 * the same operations the access rights are checked for. There is no object to ask the service about
 * when the object is created without a container, or in a transient container (a draft not saved
 * yet), and an operation on the security root is decided by the access rights alone.
 * </p>
 *
 * <p>
 * An allowed operation is {@link ExecutableState#EXECUTABLE executable}. A refused operation is
 * displayed as derived from what the refusal depends on:
 * </p>
 * <ul>
 * <li>The command is <em>hidden</em> when the refusal does not depend on a concrete object: the
 * check runs against the security root (a creation without a container, a check on a type), the
 * user holds none of the roles granted the operation on any object, or the user is restricted (see
 * {@link BoundChecker#isAllowedBypass(Person, BoundCommandGroup)}). The operation is then not
 * possible for this user on any object. Whether the user holds a granted role on some object is
 * answered by {@link AccessManager#hasRoleOnAnyObject(Person, Collection)}, which may overestimate
 * the roles of the user but never hides an operation the user may perform on some object. An
 * operation on an attribute with a grant of its own for the operation on objects of the type (see
 * {@link ModelAccessRights#hasGrant(TLClass, TLStructuredTypePart, BoundCommandGroup)}) is decided by
 * the roles that grant lists: it replaces the grant of the type for this attribute. Otherwise, the user
 * holds no granted role when they hold none of the roles the type grants the operation to and the
 * operation is not {@link #isOffered(BoundCommandGroup, TLClass) offered} to them on the type either
 * - not on one of its specializations, and, for a type with an access parent, not on the types the
 * access parent may lead to.</li>
 * <li>The command is <em>disabled</em> when the check on a concrete object (the object operated on,
 * or the container to create in) fails. It gives the refusal as its reason, naming the
 * operation.</li>
 * <li>When the {@link CommandApprovalService} refuses an operation the access rights allow on an
 * object, or a creation they allow in a container, the command is disabled or hidden as the approval
 * check decides. A disabled command gives the reason of the approval check.</li>
 * </ul>
 *
 * @see CommandAccess
 * @see IntrinsicAccessRules
 */
public final class ModelAccessPolicy {

	private ModelAccessPolicy() {
		// Static utility.
	}

	/**
	 * The state of a command performing the given operation on the given object, or on an attribute
	 * of it.
	 *
	 * <p>
	 * When the access rights allow the operation, the {@link CommandApprovalService} decides about
	 * it on the object, see {@link #approval(BoundCommandGroup, TLObject, String)}. A refusal of the
	 * access rights is hidden when the user is restricted or holds none of the roles granted the operation on the type of the
	 * object on any object (see {@link ModelAccessPolicy}), and disabled otherwise.
	 * </p>
	 *
	 * @param operation
	 *        The operation performed.
	 * @param object
	 *        The object operated on.
	 * @param attribute
	 *        The attribute of the object operated on, {@code null} for an operation on the object
	 *        itself.
	 * @param commandId
	 *        The ID the {@link CommandApprovalService} knows the command by (see
	 *        {@link WithCommandId#getCommandId()}), {@code null} for a command without ID.
	 */
	public static ExecutableState onObject(BoundCommandGroup operation, TLObject object,
			TLStructuredTypePart attribute, String commandId) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		Person user = TLContext.currentUser();
		boolean allowed = attribute == null
			? rights.isAllowed(user, object, operation)
			: rights.isAllowed(user, object, attribute, operation);
		if (!allowed) {
			boolean hide = restricted(user, operation)
				|| heldByNoGrantedRole(rights, user, classOf(object), attribute, operation);
			return refused(hide, () -> objectReason(operation, attribute));
		}
		return approval(operation, object, commandId, () -> objectReason(operation, attribute));
	}

	/**
	 * The decision of the {@link CommandApprovalService} about the given operation on the given
	 * object, asked without a component.
	 *
	 * <p>
	 * A refusal is hidden or disabled as the approval check decides. A disabled state gives the
	 * reason of the approval check, or the generic refusal of the operation when it gives none.
	 * </p>
	 *
	 * @param operation
	 *        The operation the access rights allow on the object.
	 * @param object
	 *        The object operated on.
	 * @param commandId
	 *        The ID the {@link CommandApprovalService} knows the command by (see
	 *        {@link WithCommandId#getCommandId()}), {@code null} for a command without ID.
	 */
	public static ExecutableState approval(BoundCommandGroup operation, TLObject object, String commandId) {
		return approval(operation, object, commandId, () -> deniedReason(operation));
	}

	/**
	 * The {@link #approval(BoundCommandGroup, TLObject, String) approval} with the given reason for a
	 * refusal the approval check gives no reason for.
	 */
	private static ExecutableState approval(BoundCommandGroup operation, TLObject object, String commandId,
			Supplier<ResKey> genericReason) {
		ExecutableState approval = CommandApprovalService.getInstance().isExecutable(null, operation, commandId, object,
			Collections.emptyMap());
		if (approval.isExecutable()) {
			return ExecutableState.EXECUTABLE;
		}
		return refused(approval.isHidden(), () -> approvalReason(approval, genericReason));
	}

	/**
	 * The state of a command performing the given operation on a checked value: a single object,
	 * every element of a collection, or nothing for {@code null} or an empty collection (see
	 * {@link CheckedObjects}).
	 *
	 * <ul>
	 * <li>Hidden, when the user can never hold the operation on objects of the given type, see
	 * {@link #isOffered(BoundCommandGroup, TLClass)}.</li>
	 * <li>{@link ExecutableState#NO_EXEC_NO_MODEL Disabled}, when there is no object.</li>
	 * <li>Disabled with the {@link #deniedReason(BoundCommandGroup) refusal of the operation} as
	 * reason, when the operation is refused on an element.</li>
	 * <li>Otherwise, as the {@link #approval(BoundCommandGroup, TLObject, String) approval} of
	 * every element decides.</li>
	 * </ul>
	 *
	 * @param operation
	 *        The operation performed.
	 * @param type
	 *        The static type of the checked object(s), {@code null} when unknown: then the type is
	 *        not checked for reach.
	 * @param value
	 *        The checked value.
	 * @param elementCheck
	 *        Decides the operation on a single element, see
	 *        {@link CheckedObjects#check(Object, Function)}.
	 * @param commandId
	 *        The ID the {@link CommandApprovalService} knows the command by (see
	 *        {@link WithCommandId#getCommandId()}), {@code null} for a command without ID.
	 */
	public static ExecutableState onChecked(BoundCommandGroup operation, TLClass type, Object value,
			Function<Object, Decision> elementCheck, String commandId) {
		if (type != null && !isOffered(operation, type)) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		Decision decision = CheckedObjects.check(value, elementCheck);
		switch (decision.getOutcome()) {
			case NO_OBJECT:
				return ExecutableState.NO_EXEC_NO_MODEL;
			case DENIED:
			case INVALID:
				return ExecutableState.createDisabledState(deniedReason(operation));
			case ALLOWED:
				return approvalOfAll(operation, value, commandId);
		}
		throw new IllegalArgumentException("No such outcome: " + decision.getOutcome());
	}

	private static ExecutableState approvalOfAll(BoundCommandGroup operation, Object value, String commandId) {
		Collection<?> elements = value instanceof Collection<?> collection ? collection : List.of(value);
		for (Object element : elements) {
			if (element instanceof TLObject object) {
				ExecutableState state = approval(operation, TLFormObjectBase.editedObject(object), commandId);
				if (!state.isExecutable()) {
					return state;
				}
			}
		}
		return ExecutableState.EXECUTABLE;
	}

	/**
	 * The state of the given operation on an attribute of an object displayed in a form or table.
	 *
	 * <p>
	 * The object may be the persistent object itself, a {@link TLFormObjectBase form object}
	 * buffering the edit of an object, or a transient draft of an object to be created:
	 * </p>
	 * <ul>
	 * <li>A form object editing an object is decided by the {@link TLFormObjectBase#getEditedObject()
	 * edited object}: the buffer itself is transient and holds no roles.</li>
	 * <li>A persistent object is decided like {@link #onObject(BoundCommandGroup, TLObject,
	 * TLStructuredTypePart, String)} does without a command ID, with the display derived from the
	 * check. Reading is decided by the access rights alone, the {@link CommandApprovalService} is not asked.</li>
	 * <li>A transient object (a draft created for a create dialog, or a form object creating an
	 * object) holds no roles yet. Its attribute rights are decided through its access parent, see
	 * {@link ModelAccessRights#isAllowedInitial(Person, TLObject, TLStructuredTypePart, BoundCommandGroup)}.
	 * A refusal is hidden when the attribute has a grant of its own for the operation listing no
	 * role the user holds on any object, or the user is restricted, and disabled otherwise: it
	 * depends on the access parent.</li>
	 * </ul>
	 *
	 * <p>
	 * Reading an attribute is checked on the object as well, also for an attribute without a
	 * {@link ModelAccessRights#hasGrant(TLStructuredTypePart, BoundCommandGroup) read grant of its
	 * own}: an object reached in the UI (a table row, a referenced object) is only known to be
	 * discoverable, which releases none of its attributes. Such an attribute is decided by the read
	 * grant of the object's type.
	 * </p>
	 *
	 * <p>
	 * A disabled state gives the refusal naming the operation on the attribute as its reason.
	 * </p>
	 *
	 * @param operation
	 *        The operation on the attribute, e.g. {@link SimpleBoundCommandGroup#READ} for displaying
	 *        its value or {@link SimpleBoundCommandGroup#WRITE} for editing it.
	 * @param object
	 *        The object displayed.
	 * @param attribute
	 *        The attribute of the object accessed.
	 */
	public static ExecutableState onAttribute(BoundCommandGroup operation, TLObject object,
			TLStructuredTypePart attribute) {
		TLObject target = editedObject(object);
		if (target.tTransient()) {
			return onDraftAttribute(operation, target, attribute);
		}
		if (isRead(operation)) {
			return onReadAttribute(operation, target, attribute);
		}
		return onObject(operation, target, attribute, null);
	}

	/**
	 * The state of displaying the given attribute of the given persistent object: decided by the
	 * access rights alone, with the display derived from the check.
	 */
	private static ExecutableState onReadAttribute(BoundCommandGroup operation, TLObject object,
			TLStructuredTypePart attribute) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		Person user = TLContext.currentUser();
		if (rights.isAllowed(user, object, attribute, operation)) {
			return ExecutableState.EXECUTABLE;
		}
		boolean hide = restricted(user, operation)
			|| heldByNoGrantedRole(rights, user, classOf(object), attribute, operation);
		return refused(hide, () -> objectReason(operation, attribute));
	}

	private static boolean isRead(BoundCommandGroup operation) {
		return SimpleBoundCommandGroup.READ.getID().equals(operation.getID());
	}

	/**
	 * Whether a column of the given attribute is offered to the current user in a table of objects
	 * of the given type.
	 *
	 * <p>
	 * Access rights withhold such a column only through security at attribute level: the attribute
	 * has a {@link SimpleBoundCommandGroup#READ read} grant of its own for objects of the type (see
	 * {@link ModelAccessRights#hasGrant(TLClass, TLStructuredTypePart, BoundCommandGroup)}) listing
	 * no role the user holds on any object, so that the column would be empty in every row. The
	 * read right on the type never withholds a column: it decides which rows the table shows, and
	 * the right on the attribute of a row decides whether its cell shows a value, see
	 * {@link #onAttribute(BoundCommandGroup, TLObject, TLStructuredTypePart)}.
	 * </p>
	 *
	 * <p>
	 * A type without security offers every column. A user bypassing the model security (see
	 * {@link BoundChecker#isAllowedBypass(Person, BoundCommandGroup)}) is offered every column,
	 * without a user there is none. A withheld column is {@link ExecutableState#NOT_EXEC_HIDDEN hidden}.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects whose attribute the column shows, {@code null} when unknown:
	 *        then the type defining the attribute stands for it.
	 * @param attribute
	 *        The attribute the column shows.
	 */
	public static ExecutableState onAttributeColumn(TLStructuredType type, TLStructuredTypePart attribute) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		TLClass clazz = type instanceof TLClass typeClass ? typeClass
			: attribute.getOwner() instanceof TLClass owner ? owner : null;
		if (clazz != null && rights.isWithoutSecurity(clazz)) {
			return ExecutableState.EXECUTABLE;
		}
		Person user = TLContext.currentUser();
		Boolean bypass = BoundChecker.isAllowedBypass(user, SimpleBoundCommandGroup.READ);
		if (bypass != null) {
			return bypass.booleanValue() ? ExecutableState.EXECUTABLE : ExecutableState.NOT_EXEC_HIDDEN;
		}
		if (attributeHeldByNoGrantedRole(rights, user, clazz, attribute, SimpleBoundCommandGroup.READ)) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		return ExecutableState.EXECUTABLE;
	}

	/**
	 * The state of editing the given object in a form: the given operation on the object, decided
	 * like a command checking the operation on it (see
	 * {@link #onChecked(BoundCommandGroup, TLClass, Object, Function, String)}) without a command ID,
	 * the type being the type of the object.
	 *
	 * <p>
	 * A {@link TLFormObjectBase form object} editing an object is decided by the
	 * {@link TLFormObjectBase#getEditedObject() edited object}. A transient object (e.g. the draft
	 * of a create dialog) is always editable: creating it was checked where it was created (see
	 * {@link #createIn(TLObject, TLStructuredTypePart, TLClass, String)}), and the right to
	 * set each of its values is decided per attribute, see
	 * {@link #onAttribute(BoundCommandGroup, TLObject, TLStructuredTypePart)}.
	 * </p>
	 *
	 * <p>
	 * An operation not applying to the type of the object (see
	 * {@link ModelAccessRights#getObjectOperations(TLObject)}) is a configuration problem; it is
	 * reported, and editing is hidden.
	 * </p>
	 *
	 * @param operation
	 *        The operation required for editing, {@link SimpleBoundCommandGroup#WRITE} by default.
	 * @param object
	 *        The object displayed in the form.
	 */
	public static ExecutableState onEdit(BoundCommandGroup operation, TLObject object) {
		TLObject target = editedObject(object);
		if (target.tTransient()) {
			return ExecutableState.EXECUTABLE;
		}
		ModelAccessRights rights = ModelAccessRights.getInstance();
		if (!rights.getObjectOperations(target).appliesTo(operation)) {
			Logger.error("The operation '" + operation.getID() + "' required for editing '" + target
				+ "' does not apply to its type; declare it in the <security-config>.", ModelAccessPolicy.class);
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		Person user = TLContext.currentUser();
		return onChecked(operation, classOf(target), target,
			element -> CheckedObjects.checkElement(user, element, operation), null);
	}

	/**
	 * The object whose rights decide about the given object: the edited object of a form object
	 * editing an object, the given object otherwise.
	 */
	private static TLObject editedObject(TLObject object) {
		TLObject result = object;
		while (result instanceof TLFormObjectBase formObject && !formObject.isCreate()) {
			TLObject edited = formObject.getEditedObject();
			if (edited == null) {
				break;
			}
			result = edited;
		}
		return result;
	}

	/**
	 * The state of the given operation on an attribute of the given object to be created.
	 *
	 * @see #onAttribute(BoundCommandGroup, TLObject, TLStructuredTypePart)
	 */
	private static ExecutableState onDraftAttribute(BoundCommandGroup operation, TLObject draft,
			TLStructuredTypePart attribute) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		Person user = TLContext.currentUser();
		if (rights.isAllowedInitial(user, draft, attribute, operation)) {
			return ExecutableState.EXECUTABLE;
		}
		boolean hide = restricted(user, operation)
			|| attributeHeldByNoGrantedRole(rights, user, classOf(draft), attribute, operation);
		return refused(hide, () -> objectReason(operation, attribute));
	}

	/**
	 * The reason the {@link CommandApprovalService} gives for refusing an operation, the given generic
	 * reason when it gives none (a hidden command has no reason to show).
	 */
	private static ResKey approvalReason(ExecutableState approval, Supplier<ResKey> genericReason) {
		ResKey reason = approval.getI18NReasonKey();
		return approval.isDisabled() && reason != null ? reason : genericReason.get();
	}

	/**
	 * The state of a command performing the given operation on objects of the given type, checked
	 * against the security root.
	 *
	 * <p>
	 * For the {@link SimpleBoundCommandGroup#CREATE creation}, this is the check whether the user may
	 * create objects of the type at all ({@link ModelAccessRights#isAllowedCreate(Person, TLClass,
	 * TLObject)} without context).
	 * </p>
	 *
	 * @param operation
	 *        The operation performed.
	 * <p>
	 * A refused command is hidden: the check depends on no concrete object.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects operated on.
	 */
	public static ExecutableState onType(BoundCommandGroup operation, TLClass type) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		Person user = TLContext.currentUser();
		boolean allowed;
		if (isCreate(operation)) {
			allowed = rights.isAllowedCreate(user, type, (TLObject) null);
		} else {
			allowed = rights.isWithoutSecurity(type) || rights.getAccessibleTypes(user, operation).contains(type);
		}
		if (allowed) {
			return ExecutableState.EXECUTABLE;
		}
		return refused(true, () -> typeReason(operation, type));
	}

	/**
	 * Whether the current user may hold the given operation on objects of the given type at all.
	 *
	 * <p>
	 * A user bypassing the model security (see
	 * {@link BoundChecker#isAllowedBypass(Person, BoundCommandGroup)}) holds every operation. The
	 * operation is out of reach, independent of any concrete object, when the user is restricted,
	 * or when the user holds, on any object, none of the roles granted the operation (or an
	 * operation implying it) on the type or on one of its specializations, as
	 * {@link AccessManager#hasRoleOnAnyObject(Person, Collection)} answers it. A type with an access
	 * parent is decided, for each operation it delegates, by the types its access parent may
	 * lead to (for an access parent with several candidates, the types of all of them), and for
	 * each operation it does not delegate by the grants of the type itself, with
	 * {@link SimpleBoundCommandGroup#WRITE} in place of {@link SimpleBoundCommandGroup#CREATE} and {@link SimpleBoundCommandGroup#DELETE} (see
	 * {@link ModelAccessRights#getAccessParentTypes(TLClass)}). A type without security, one whose
	 * singletons have rights of their own, or one whose access parent types are not known statically
	 * is always in reach.
	 * </p>
	 *
	 * <p>
	 * A UI unit or command offering the operation is hidden when it is out of reach: no object
	 * changes that.
	 * </p>
	 *
	 * @param operation
	 *        The operation.
	 * @param type
	 *        The (static) type of the objects the operation is performed on.
	 */
	public static boolean isOffered(BoundCommandGroup operation, TLClass type) {
		Person user = TLContext.currentUser();
		Boolean bypass = BoundChecker.isAllowedBypass(user, operation);
		if (bypass != null) {
			return bypass.booleanValue();
		}
		return isGrantable(ModelAccessRights.getInstance(), user, operation, type, new HashSet<>());
	}

	/**
	 * A type visited for an operation: different operations asked on the same type are independent
	 * questions.
	 */
	private record Visit(TLClass type, BoundCommandGroup operation) {
		// Pure value.
	}

	/**
	 * Whether the given user may hold the given operation on some object of the given type or of
	 * one of its specializations, see {@link #isOffered(BoundCommandGroup, TLClass)}.
	 *
	 * @param seen
	 *        The types already visited, each for the operation asked on it, to stop at cyclic
	 *        access parent relations.
	 */
	private static boolean isGrantable(ModelAccessRights rights, Person user, BoundCommandGroup operation,
			TLClass type, Set<Visit> seen) {
		for (TLClass candidate : TLModelUtil.getReflexiveTransitiveSpecializations(type)) {
			if (!seen.add(new Visit(candidate, operation))) {
				continue;
			}
			if (rights.isWithoutSecurity(candidate) || rights.hasSingletonRights(candidate)) {
				return true;
			}
			AccessParentFunction accessParent = rights.getAccessParent(candidate);
			if (accessParent != null) {
				// The operation itself or one implying it, a delegated one is checked on the parent
				// types.
				Set<BoundCommandGroup> operations =
					new LinkedHashSet<>(rights.getOperations(candidate).getImplying(operation));
				operations.add(operation);
				for (BoundCommandGroup delegated : operations) {
					if (!accessParent.delegates(delegated)) {
						continue;
					}
					Set<TLClass> parentTypes = rights.getAccessParentTypes(candidate);
					if (parentTypes == null) {
						// Not known statically: only the check of a concrete object decides.
						return true;
					}
					BoundCommandGroup parentOperation = isCreate(delegated) || isDelete(delegated)
						? SimpleBoundCommandGroup.WRITE
						: delegated;
					for (TLClass parentType : parentTypes) {
						if (isGrantable(rights, user, parentOperation, parentType, seen)) {
							return true;
						}
					}
				}
				if (!accessParent.delegatesAll()
					&& holdsAnyOf(user, rights.getAllowedRoles(candidate, operation))) {
					// An access parent not deciding every operation: the grants of the type itself
					// decide the operations not delegated.
					return true;
				}
				continue;
			}
			if (holdsAnyOf(user, rights.getAllowedRoles(candidate, operation))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The reason given for refusing the given operation on a concrete object.
	 *
	 * @param operation
	 *        The refused operation.
	 */
	public static ResKey deniedReason(BoundCommandGroup operation) {
		return objectReason(operation, null);
	}

	/**
	 * The state of a command creating an object in the given container.
	 *
	 * <p>
	 * The user needs the {@link SimpleBoundCommandGroup#CREATE creation} right on the created type in
	 * the context of the container and, when the object is added to a reference of the container,
	 * the {@link SimpleBoundCommandGroup#WRITE write} right on that reference.
	 * </p>
	 *
	 * <p>
	 * A refusal is hidden when the user is restricted, or when the user holds, on any object, none of
	 * the roles granted the creation on the created type or, for a creation into a reference, writing
	 * on the type of the container (see {@link ModelAccessPolicy}): a type with an access parent is
	 * decided by the types its access parent may lead to. Otherwise, the refusal depends on the container
	 * and is disabled.
	 * </p>
	 *
	 * <p>
	 * When the access rights allow the creation, the {@link CommandApprovalService} decides about it
	 * on a persistent container: about the {@link SimpleBoundCommandGroup#CREATE creation}, and with a
	 * reference also about {@link SimpleBoundCommandGroup#WRITE writing} the container. The stronger
	 * refusal of both decides, see {@link #approval(BoundCommandGroup, TLObject, String)}.
	 * </p>
	 *
	 * @param container
	 *        The object the created object belongs to. The {@link TLFormObjectBase#getEditedObject()
	 *        edited object} stands for a {@link TLFormObjectBase form object} editing it.
	 * @param reference
	 *        The (composition) reference of the container the created object is added to,
	 *        {@code null} when the object is created in the context of the container only. Then, the
	 *        type must be given.
	 * @param type
	 *        The type of the created object, {@code null} for the type of the given reference.
	 * @param commandId
	 *        The ID the {@link CommandApprovalService} knows the command by (see
	 *        {@link WithCommandId#getCommandId()}), {@code null} for a command without ID.
	 */
	public static ExecutableState createIn(TLObject container, TLStructuredTypePart reference, TLClass type,
			String commandId) {
		TLObject context = TLFormObjectBase.editedObject(container);
		TLClass createdType = type != null ? type : targetClass(reference);
		ExecutableState right = createRight(context, reference, createdType);
		return right.isExecutable() ? createApproval(context, reference, createdType, commandId) : right;
	}

	/**
	 * The ones of the given types the current user may create in the given container.
	 *
	 * <p>
	 * A type is decided like {@link #createIn(TLObject, TLStructuredTypePart, TLClass, String)} does.
	 * As the approval depends on the container only, the {@link CommandApprovalService} is asked once
	 * for all types.
	 * </p>
	 *
	 * @param container
	 *        The object the created object belongs to.
	 * @param reference
	 *        The reference of the container the created object is added to, {@code null} for a
	 *        creation in the context of the container only.
	 * @param candidates
	 *        The concrete types to choose from.
	 * @param commandId
	 *        The ID the {@link CommandApprovalService} knows the command by (see
	 *        {@link WithCommandId#getCommandId()}), {@code null} for a command without ID.
	 * @return The types that may be created, in the order of the candidates.
	 */
	public static List<TLClass> creatableTypes(TLObject container, TLStructuredTypePart reference,
			Collection<TLClass> candidates, String commandId) {
		TLObject context = TLFormObjectBase.editedObject(container);
		List<TLClass> result = new ArrayList<>();
		for (TLClass candidate : candidates) {
			if (createRight(context, reference, candidate).isExecutable()) {
				result.add(candidate);
			}
		}
		if (result.isEmpty() || !createApproval(context, reference, result.get(0), commandId).isExecutable()) {
			return List.of();
		}
		return result;
	}

	/**
	 * The decision of the access rights about
	 * {@link #createIn(TLObject, TLStructuredTypePart, TLClass, String) creating} an object in the
	 * given container.
	 */
	private static ExecutableState createRight(TLObject container, TLStructuredTypePart reference,
			TLClass createdType) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		Person user = TLContext.currentUser();

		boolean allowed;
		if (reference == null) {
			allowed = rights.isAllowedCreate(user, createdType, container);
		} else {
			allowed = rights.isAllowedCreate(user, container, reference, createdType);
		}
		if (allowed) {
			return ExecutableState.EXECUTABLE;
		}
		boolean hide = restricted(user, SimpleBoundCommandGroup.CREATE)
			|| heldByNoGrantedRole(rights, user, createdType, SimpleBoundCommandGroup.CREATE)
			|| (reference != null && (restricted(user, SimpleBoundCommandGroup.WRITE)
				|| heldByNoGrantedRole(rights, user, classOf(container), SimpleBoundCommandGroup.WRITE)));
		return refused(hide, () -> createReason(createdType));
	}

	/**
	 * The decision of the {@link CommandApprovalService} about
	 * {@link #createIn(TLObject, TLStructuredTypePart, TLClass, String) creating} an object in the
	 * given container.
	 *
	 * <p>
	 * The decision depends on the container only, not on the type of the created object.
	 * </p>
	 *
	 * @param type
	 *        The type of the created object, naming it in the reason of a refusal the approval check
	 *        gives no reason for.
	 */
	private static ExecutableState createApproval(TLObject container, TLStructuredTypePart reference, TLClass type,
			String commandId) {
		if (container.tTransient()) {
			// A draft not saved yet, there is no stored object to protect.
			return ExecutableState.EXECUTABLE;
		}
		Supplier<ResKey> genericReason = () -> createReason(type);
		ExecutableState create = approval(SimpleBoundCommandGroup.CREATE, container, commandId, genericReason);
		if (reference == null || create.isHidden()) {
			return create;
		}
		return create.combine(approval(SimpleBoundCommandGroup.WRITE, container, commandId, genericReason));
	}

	/**
	 * The concrete types an object of the given type is created as: the type itself when it is
	 * concrete, its concrete specializations when it is abstract.
	 *
	 * <p>
	 * A creation of an abstract type stands for the choice among its concrete specializations: it
	 * is allowed where at least one of them may be created. The result is meant to be computed
	 * once, when the check is set up.
	 * </p>
	 *
	 * @return The concrete types, empty for an abstract type without concrete specialization.
	 */
	public static Set<TLClass> concreteTypes(TLClass type) {
		if (!type.isAbstract()) {
			return Collections.singleton(type);
		}
		return Collections.unmodifiableSet(TLModelUtil.getConcreteSpecializations(type));
	}

	/**
	 * The concrete types offered for choosing the type of an object to create: the concrete ones
	 * among the given type and its specializations.
	 *
	 * <p>
	 * A type local to an object is offered only for a creation in that object.
	 * </p>
	 *
	 * @param type
	 *        The common type of the created objects.
	 * @param container
	 *        The object created in, {@code null} for none.
	 */
	public static Set<TLClass> concreteSpecializations(TLClass type, TLObject container) {
		Set<TLClass> result = new LinkedHashSet<>();
		for (TLClass candidate : TLModelUtil.getConcreteSpecializations(type)) {
			if (TLModelUtil.isGlobal(candidate) || candidate.getScope() == container) {
				result.add(candidate);
			}
		}
		return result;
	}

	/**
	 * Whether the current user can create objects of the given type at all, independent of the
	 * context they are created in.
	 *
	 * <p>
	 * The creation is out of reach when the {@link SimpleBoundCommandGroup#CREATE creation} is not
	 * {@link #isOffered(BoundCommandGroup, TLClass) offered} on any of the concrete types, or, for a
	 * creation into a reference, when writing the reference is out of reach on every type having
	 * the reference (the type defining it and its specializations): the write grant of the
	 * reference for that type lists no role the user holds on any object, or, without one, writing
	 * is not offered on that type.
	 * </p>
	 *
	 * @param concreteTypes
	 *        The concrete types the object may be created as, see {@link #concreteTypes(TLClass)}.
	 * @param reference
	 *        The composition reference the object is added to, {@code null} for none.
	 */
	public static boolean isCreateOffered(Set<TLClass> concreteTypes, TLStructuredTypePart reference) {
		boolean offered = false;
		for (TLClass type : concreteTypes) {
			if (isOffered(SimpleBoundCommandGroup.CREATE, type)) {
				offered = true;
				break;
			}
		}
		if (!offered) {
			return false;
		}
		if (reference == null) {
			return true;
		}
		Person user = TLContext.currentUser();
		Boolean bypass = BoundChecker.isAllowedBypass(user, SimpleBoundCommandGroup.WRITE);
		if (bypass != null) {
			return bypass.booleanValue();
		}
		ModelAccessRights rights = ModelAccessRights.getInstance();
		if (!(reference.getOwner() instanceof TLClass owner)) {
			Set<BoundedRole> granted = attributeGrant(rights, null, reference, SimpleBoundCommandGroup.WRITE);
			return granted == null || holdsAnyOf(user, granted);
		}
		// The container may be of any type having the reference, each deciding by its own grants.
		for (TLClass container : TLModelUtil.getReflexiveTransitiveSpecializations(owner)) {
			Set<BoundedRole> granted = attributeGrant(rights, container, reference, SimpleBoundCommandGroup.WRITE);
			if (granted != null ? holdsAnyOf(user, granted) : isOffered(SimpleBoundCommandGroup.WRITE, container)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The state of a command creating an object of the given type without a context, checked
	 * against the security root: executable when at least one of the concrete types may be
	 * created there, hidden otherwise. There is no object the {@link CommandApprovalService} could be
	 * asked about.
	 *
	 * @param type
	 *        The declared type of the created object, naming it in the reason.
	 * @param concreteTypes
	 *        The concrete types the object may be created as, see {@link #concreteTypes(TLClass)}.
	 */
	public static ExecutableState onCreateWithoutContext(TLClass type, Set<TLClass> concreteTypes) {
		ExecutableState result = ExecutableState.NOT_EXEC_HIDDEN;
		for (TLClass concreteType : concreteTypes) {
			result = onType(SimpleBoundCommandGroup.CREATE, concreteType);
			if (result.isExecutable()) {
				return result;
			}
		}
		return result;
	}

	/**
	 * The state of a command creating an object of the given type in the given context(s).
	 *
	 * <ul>
	 * <li>Hidden, when the user can never create any of the concrete types, see
	 * {@link #isCreateOffered(Set, TLStructuredTypePart)}.</li>
	 * <li>{@link ExecutableState#NO_EXEC_NO_MODEL Disabled}, when there is no context
	 * ({@code null} or an empty collection).</li>
	 * <li>Otherwise, in every context at least one of the concrete types must be allowed, see
	 * {@link #createIn(TLObject, TLStructuredTypePart, TLClass, String)}. A context where the access
	 * rights refuse all of them hides the command when every refusal hides it, else disables it with
	 * the refusal of the declared type as reason. A context that is no object, or no instance of the
	 * type defining the reference, is refused.</li>
	 * <li>A context where the access rights allow the creation is refused when the
	 * {@link CommandApprovalService} refuses it there: hidden or disabled as the approval check
	 * decides, giving its reason.</li>
	 * </ul>
	 *
	 * <p>
	 * With several contexts, a refusal hiding the command in one of them hides it, otherwise the
	 * first refusal disables it.
	 * </p>
	 *
	 * @param type
	 *        The declared type of the created object, naming it in the reason.
	 * @param concreteTypes
	 *        The concrete types the object may be created as, see {@link #concreteTypes(TLClass)}.
	 * @param reference
	 *        The composition reference of the context the object is added to, {@code null} for a
	 *        creation in the context only.
	 * @param contexts
	 *        A single context object, a collection of context objects (the creation must be allowed
	 *        in every one), or {@code null}.
	 * @param commandId
	 *        The ID the {@link CommandApprovalService} knows the command by (see
	 *        {@link WithCommandId#getCommandId()}), {@code null} for a command without ID.
	 */
	public static ExecutableState onCreate(TLClass type, Set<TLClass> concreteTypes, TLStructuredTypePart reference,
			Object contexts, String commandId) {
		if (!isCreateOffered(concreteTypes, reference)) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		Collection<?> elements;
		if (contexts == null) {
			elements = List.of();
		} else if (contexts instanceof Collection<?> collection) {
			elements = collection;
		} else {
			elements = List.of(contexts);
		}
		if (elements.isEmpty()) {
			return ExecutableState.NO_EXEC_NO_MODEL;
		}
		ExecutableState firstRefusal = null;
		for (Object element : elements) {
			ExecutableState state = createInElement(type, concreteTypes, reference, element, commandId);
			if (state.isHidden()) {
				return state;
			}
			if (!state.isExecutable() && firstRefusal == null) {
				firstRefusal = state;
			}
		}
		return firstRefusal != null ? firstRefusal : ExecutableState.EXECUTABLE;
	}

	private static ExecutableState createInElement(TLClass type, Set<TLClass> concreteTypes,
			TLStructuredTypePart reference, Object element, String commandId) {
		if (!(element instanceof TLObject candidate)) {
			return ExecutableState.createDisabledState(createReason(type));
		}
		TLObject context = TLFormObjectBase.editedObject(candidate);
		if (reference != null && !TLModelUtil.isCompatibleInstance(reference.getOwner(), context)) {
			Logger.warn("Creation in '" + context + "' refused: it has no reference '"
				+ TLModelUtil.qualifiedName(reference) + "'.", ModelAccessPolicy.class);
			return ExecutableState.createDisabledState(createReason(type));
		}
		boolean allHidden = true;
		for (TLClass concreteType : concreteTypes) {
			ExecutableState state = createRight(context, reference, concreteType);
			if (state.isExecutable()) {
				return createApproval(context, reference, type, commandId);
			}
			allHidden &= state.isHidden();
		}
		return allHidden ? ExecutableState.NOT_EXEC_HIDDEN : ExecutableState.createDisabledState(createReason(type));
	}


	/**
	 * Whether the given operation is the creation of objects.
	 */
	public static boolean isCreate(BoundCommandGroup operation) {
		return SimpleBoundCommandGroup.CREATE.getID().equals(operation.getID());
	}

	private static boolean isDelete(BoundCommandGroup operation) {
		return SimpleBoundCommandGroup.DELETE.getID().equals(operation.getID());
	}

	private static ExecutableState refused(boolean hide, Supplier<ResKey> reason) {
		if (hide) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		return ExecutableState.createDisabledState(reason.get());
	}

	/**
	 * Whether the user may never perform the operation, independent of any role: a restricted user
	 * asking for a modification, or no user at all.
	 */
	private static boolean restricted(Person user, BoundCommandGroup operation) {
		return Boolean.FALSE.equals(BoundChecker.isAllowedBypass(user, operation));
	}

	/**
	 * Whether the given user holds one of the given granted roles on some object.
	 *
	 * <p>
	 * The answer of {@link AccessManager#hasRoleOnAnyObject(Person, Collection)}: it may
	 * overestimate the roles of the user, but is never <code>false</code> when the user holds one
	 * of the roles on an object. Without roles, it is <code>false</code>.
	 * </p>
	 */
	private static boolean holdsAnyOf(Person user, Set<BoundedRole> grantedRoles) {
		return AccessManager.getInstance().hasRoleOnAnyObject(user, grantedRoles);
	}

	/**
	 * Whether the given user holds no role granted the operation on objects of the given type, on
	 * any object.
	 *
	 * <p>
	 * The user holds none of the roles the type grants the operation to, and the operation is not
	 * {@link #isGrantable(ModelAccessRights, Person, BoundCommandGroup, TLClass, Set) grantable} to
	 * the user on it either: not on one of its specializations, and, for a type with an access
	 * parent, not on the types its access parent may lead to.
	 * </p>
	 */
	private static boolean heldByNoGrantedRole(ModelAccessRights rights, Person user, TLClass type,
			BoundCommandGroup operation) {
		return type != null && !holdsAnyOf(user, rights.getAllowedRoles(type, operation))
			&& !isGrantable(rights, user, operation, type, new HashSet<>());
	}

	/**
	 * Whether the given user holds no role, on any object, that the grant deciding the operation on
	 * the given attribute of objects of the given type lists.
	 *
	 * <p>
	 * An attribute with a grant of its own for the operation is decided by that grant, which
	 * replaces the grant of the type for the attribute. Otherwise the type decides: reading a
	 * {@link ModelAccessRights#getDiscoverAttributes(TLClass) discover attribute} by its grant of
	 * {@link SimpleBoundCommandGroup#DISCOVER}, any other operation by its grant of the operation.
	 * </p>
	 *
	 * @param attribute
	 *        The attribute operated on, {@code null} for an operation on the object itself.
	 */
	private static boolean heldByNoGrantedRole(ModelAccessRights rights, Person user, TLClass type,
			TLStructuredTypePart attribute, BoundCommandGroup operation) {
		if (attribute != null) {
			Set<BoundedRole> granted = attributeGrant(rights, type, attribute, operation);
			if (granted != null) {
				return !holdsAnyOf(user, granted);
			}
			if (readableByDiscover(rights, user, type, attribute, operation)) {
				return false;
			}
		}
		return heldByNoGrantedRole(rights, user, type, operation);
	}

	/**
	 * Whether the given operation reads a discover attribute that the given user may read on some
	 * objects of the given type, since it may discover them.
	 *
	 * <p>
	 * The objects of the type include those of its specializations, so the attribute counts when it
	 * is a discover attribute of the type or of one of its specializations, without a read grant
	 * of its own there.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects, {@code null} when unknown: then the
	 *        {@link TLStructuredTypePart#getOwner() owner} of the attribute stands for it.
	 */
	private static boolean readableByDiscover(ModelAccessRights rights, Person user, TLClass type,
			TLStructuredTypePart attribute, BoundCommandGroup operation) {
		if (!SimpleBoundCommandGroup.READ.equals(operation)) {
			return false;
		}
		TLClass clazz = type != null ? type : attribute.getOwner() instanceof TLClass owner ? owner : null;
		if (clazz == null) {
			return false;
		}
		for (TLClass specialization : TLModelUtil.getReflexiveTransitiveSpecializations(clazz)) {
			if (rights.getDiscoverAttributes(specialization).contains(attribute.getName())
				&& !rights.hasGrant(specialization, attribute, operation)
				&& !heldByNoGrantedRole(rights, user, specialization, SimpleBoundCommandGroup.DISCOVER)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the given attribute of objects of the given type has a grant of its own for the
	 * operation listing no role the given user holds on any object.
	 *
	 * @param type
	 *        The type of the objects, {@code null} when unknown.
	 */
	private static boolean attributeHeldByNoGrantedRole(ModelAccessRights rights, Person user, TLClass type,
			TLStructuredTypePart attribute, BoundCommandGroup operation) {
		Set<BoundedRole> granted = attributeGrant(rights, type, attribute, operation);
		return granted != null && !holdsAnyOf(user, granted);
	}

	/**
	 * The roles the grant of the given attribute itself lists for the operation, for objects of the
	 * given type.
	 *
	 * @param type
	 *        The type of the objects, {@code null} when unknown: then the attribute rights of the
	 *        {@link TLStructuredTypePart#getOwner() owner} of the attribute apply.
	 * @return {@code null}, when the attribute has no grant of its own for the operation.
	 */
	private static Set<BoundedRole> attributeGrant(ModelAccessRights rights, TLClass type,
			TLStructuredTypePart attribute, BoundCommandGroup operation) {
		if (type != null) {
			return rights.hasGrant(type, attribute, operation) ? rights.getAllowedRoles(type, attribute, operation) : null;
		}
		if (attribute.getOwner() instanceof TLClass owner) {
			return attributeGrant(rights, owner, attribute, operation);
		}
		return rights.hasGrant(attribute, operation) ? rights.getAllowedRoles(attribute, operation) : null;
	}

	private static TLClass classOf(TLObject object) {
		TLStructuredType type = object.tType();
		return type instanceof TLClass clazz ? clazz : null;
	}

	private static TLClass targetClass(TLStructuredTypePart reference) {
		TLType target = reference.getType();
		return target instanceof TLClass clazz ? clazz : null;
	}

	private static ResKey objectReason(BoundCommandGroup operation, TLStructuredTypePart attribute) {
		String id = operation.getID();
		if (attribute == null) {
			if (SimpleBoundCommandGroup.READ.getID().equals(id)) {
				return I18NConstants.ERROR_READ_DENIED;
			}
			if (SimpleBoundCommandGroup.WRITE.getID().equals(id)) {
				return I18NConstants.ERROR_WRITE_DENIED;
			}
			if (SimpleBoundCommandGroup.DELETE.getID().equals(id)) {
				return I18NConstants.ERROR_DELETE_DENIED;
			}
			return I18NConstants.ERROR_OPERATION_DENIED__OPERATION.fill(operationLabel(operation));
		}
		ResKey attributeLabel = TLModelI18N.getI18NKey(attribute);
		if (SimpleBoundCommandGroup.READ.getID().equals(id)) {
			return I18NConstants.ERROR_ATTRIBUTE_READ_DENIED__ATTRIBUTE.fill(attributeLabel);
		}
		if (SimpleBoundCommandGroup.WRITE.getID().equals(id)) {
			return I18NConstants.ERROR_ATTRIBUTE_WRITE_DENIED__ATTRIBUTE.fill(attributeLabel);
		}
		return I18NConstants.ERROR_ATTRIBUTE_OPERATION_DENIED__OPERATION_ATTRIBUTE.fill(operationLabel(operation),
			attributeLabel);
	}

	private static ResKey typeReason(BoundCommandGroup operation, TLClass type) {
		if (isCreate(operation)) {
			return createReason(type);
		}
		return I18NConstants.ERROR_TYPE_OPERATION_DENIED__OPERATION_TYPE.fill(operationLabel(operation),
			TLModelNamingConvention.getTypeLabelKey(type));
	}

	private static ResKey createReason(TLClass type) {
		if (type == null) {
			return I18NConstants.ERROR_CREATE_DENIED;
		}
		return I18NConstants.ERROR_CREATE_TYPE_DENIED__TYPE.fill(TLModelNamingConvention.getTypeLabelKey(type));
	}

	private static ResKey operationLabel(BoundCommandGroup operation) {
		return com.top_logic.tool.boundsec.simple.I18NConstants.COMMAND_GROUP_NAMES.key(operation.getID());
	}
}
