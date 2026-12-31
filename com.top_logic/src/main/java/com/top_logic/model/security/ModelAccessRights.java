/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.security;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContext;

/**
 * Central service for checking access rights based on the model's type configuration.
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public interface ModelAccessRights {

	/**
	 * Returns the roles that are permitted to perform the given command group on instances of the
	 * given type. Applies to both built-in command groups (Read, Write, Delete) and custom business
	 * operations (Approve, Cancel, etc.).
	 *
	 * <p>
	 * An empty set means that no role may perform the command group. For a type
	 * {@link #isWithoutSecurity(TLClass) without security} however, the result is meaningless, since
	 * access to such a type is granted independent of roles.
	 * </p>
	 */
	Set<BoundedRole> getAllowedRoles(TLClass type, BoundCommandGroup commandGroup);

	/**
	 * The roles granted the given command group on the given type before the rules of the access
	 * rights entry of the type itself are applied: those the generalizations of the type pass on,
	 * and those the entry of its module grants.
	 *
	 * <p>
	 * Applying the rules of the type's own entry to this set in order yields the roles granted the
	 * command group on the type, without the roles holding it through an implying operation. An
	 * editor of that entry computes from it what a changed rule sequence grants.
	 * </p>
	 *
	 * @return An empty set for an implementation without rule sequences.
	 */
	default Set<BoundedRole> getInheritedRoles(TLClass type, BoundCommandGroup commandGroup) {
		return Collections.emptySet();
	}

	/**
	 * The roles granted the given command group on the given type that take no effect, since the
	 * access parent of the type decides the command group alone.
	 *
	 * <p>
	 * An access parent {@link AccessParentFunction#includesSelf() including} the object itself lets
	 * the grants of the type decide beside it, so none of them is ignored. A grant the type has
	 * from the entry of a module only is not reported: a module grants to all of its types, whether
	 * they delegate the command group or not.
	 * </p>
	 *
	 * @return An empty set when no grant of the command group is ignored, and for an implementation
	 *         without access parents.
	 */
	default Set<BoundedRole> getIgnoredRoles(TLClass type, BoundCommandGroup commandGroup) {
		return Set.of();
	}

	/**
	 * Whether objects of the given type are not access controlled at all.
	 *
	 * <p>
	 * Every user may access the objects of a type without security, no matter which roles the user
	 * has on them. That cannot be expressed as a set of roles, therefore
	 * {@link #getAllowedRoles(TLClass, BoundCommandGroup)} must not be used to decide access for
	 * such a type. The access checks ({@link #isAllowed(Person, TLObject, BoundCommandGroup)} and
	 * its variants) already take the types without security into account.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects to access, typically {@link TLObject#tType()} of the object in
	 *        question.
	 *
	 * @implSpec An implementation without a notion of types excluded from access control answers
	 *           <code>false</code> for every type.
	 */
	default boolean isWithoutSecurity(TLClass type) {
		return false;
	}

	/**
	 * Whether objects of the given type are used by the application's own code only, so that no
	 * user is expected to hold a role on them and their access definition is deliberately empty.
	 *
	 * @param type
	 *        The type to check.
	 * @return Whether the type is declared internal, see the configuration of the access rights.
	 */
	default boolean isInternal(TLClass type) {
		return false;
	}

	/**
	 * The part of the model whose access definition excludes the given type from access control.
	 *
	 * <p>
	 * A type is {@link #isWithoutSecurity(TLClass) without security} if its own definition says so,
	 * or the definition of one of its generalizations, or of the module of one of them. Only a mark
	 * of the type's own can be dropped for this type alone.
	 * </p>
	 *
	 * @param type
	 *        The type to check.
	 * @return The type itself, a generalization of it or a module declaring the mark, the type
	 *         itself when it declares the mark of its own; <code>null</code> when the type is not
	 *         without security.
	 * @implSpec The default answers the type itself for every type without security.
	 */
	default TLModelPart getWithoutSecurityOrigin(TLClass type) {
		return isWithoutSecurity(type) ? type : null;
	}

	/**
	 * The part of the model whose access definition declares the given type internal.
	 *
	 * <p>
	 * A type is {@link #isInternal(TLClass) internal} if its own definition says so, or the
	 * definition of one of its generalizations, or of the module of one of them. Only a mark of the
	 * type's own can be dropped for this type alone.
	 * </p>
	 *
	 * @param type
	 *        The type to check.
	 * @return The type itself, a generalization of it or a module declaring the mark, the type
	 *         itself when it declares the mark of its own; <code>null</code> when the type is not
	 *         internal.
	 * @implSpec The default answers the type itself for every internal type.
	 */
	default TLModelPart getInternalOrigin(TLClass type) {
		return isInternal(type) ? type : null;
	}

	/**
	 * The relation leading from an object of the given type to the object whose access definition
	 * decides access to it.
	 * <p>
	 * For an operation the access parent {@link AccessParentFunction#delegates(BoundCommandGroup)
	 * delegates}, the access checks ({@link #isAllowed(Person, TLObject, BoundCommandGroup)} and
	 * its variants) ask the access parent instead of the object, which may delegate further. An
	 * access parent delegating every operation leaves the type no grants and no roles of its own.
	 * An access parent {@link AccessParentFunction#getOperations() restricted} to some operations
	 * leaves the other operations to the grants of the type and the roles held on the object
	 * itself. A type has an access parent only by configuration, a composition part as well.
	 * </p>
	 * 
	 * @param type
	 *        The type of the objects to access.
	 * @return The relation to the access parent, <code>null</code> for a type deciding for itself.
	 * @implSpec An implementation without a notion of access parents answers <code>null</code> for
	 *           every type.
	 */
	default AccessParentFunction getAccessParent(TLClass type) {
		return null;
	}

	/**
	 * The types the access parent of an object of the given type may have.
	 *
	 * <p>
	 * A check that depends on no concrete object follows the {@link #getAccessParent(TLClass)
	 * access parent} of a type to these types. A type whose access parent types are not known
	 * statically counts as accessible in such a check: only the check of a concrete object, which
	 * resolves its access parent, decides.
	 * </p>
	 *
	 * @param type
	 *        The delegating type.
	 * @return The possible types of the access parent, empty for a type without access parent,
	 *         <code>null</code> when they are not known statically.
	 * @implSpec The default asks the {@link AccessParentFunction#getParentTypes(TLClass) relation}
	 *           to the access parent.
	 */
	default Set<TLClass> getAccessParentTypes(TLClass type) {
		AccessParentFunction parent = getAccessParent(type);
		if (parent == null) {
			return Collections.emptySet();
		}
		return parent.getParentTypes(type);
	}

	/**
	 * Whether a singleton of the given type or of one of its specializations has rights of its own.
	 *
	 * <p>
	 * The rights of such a singleton replace the rights of its type for the operations they name,
	 * therefore {@link #getAllowedRoles(TLClass, BoundCommandGroup)} does not describe the access to
	 * all instances of the type.
	 * </p>
	 *
	 * @param type
	 *        The type to check.
	 * @implSpec An implementation without a notion of singleton rights answers <code>false</code>
	 *           for every type.
	 */
	default boolean hasSingletonRights(TLClass type) {
		return false;
	}

	/**
	 * The roles holding the given operation on a singleton of the given type that has rights of its
	 * own.
	 *
	 * <p>
	 * Such a singleton decides the operations its rights name by these rights, every other one by
	 * the rights of its type, see {@link #hasSingletonRights(TLClass)}. The result contains the
	 * roles granted an operation implying the given one.
	 * </p>
	 *
	 * @param type
	 *        The type of the singletons, not of a specialization.
	 * @param commandGroup
	 *        The operation to check.
	 * @return The roles holding the operation on one of these singletons; empty when the type has
	 *         no singleton with rights of its own.
	 * @implSpec An implementation without a notion of singleton rights answers an empty set for
	 *           every type.
	 */
	default Set<BoundedRole> getSingletonRoles(TLClass type, BoundCommandGroup commandGroup) {
		return Collections.emptySet();
	}

	/**
	 * The operations that apply to the objects of the given type.
	 *
	 * <p>
	 * Only an operation applying to a type can be granted on it. The
	 * {@link ApplicableOperations#BUILT_IN built-in operations} apply to every type; any other
	 * operation applies to a type when the type, one of its generalizations or its module declares
	 * it. The result also tells which operations imply which others.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects.
	 *
	 * @implSpec An implementation without operation declarations answers
	 *           {@link ApplicableOperations#BUILT_IN_ONLY} for every type.
	 *
	 * @see #getObjectOperations(TLObject)
	 */
	default ApplicableOperations getOperations(TLClass type) {
		return ApplicableOperations.BUILT_IN_ONLY;
	}

	/**
	 * Whether the given operation applies to the objects of the given type.
	 *
	 * @see #getOperations(TLClass)
	 */
	default boolean appliesTo(TLClass type, BoundCommandGroup operation) {
		return getOperations(type).appliesTo(operation);
	}

	/**
	 * The operations that apply to the given object.
	 *
	 * <p>
	 * For a module singleton, these are the {@link #getOperations(TLClass) operations of its type}
	 * plus those declared for the singleton itself. For any other object, these are the operations
	 * of its type.
	 * </p>
	 *
	 * @param object
	 *        The object. An object whose type is no {@link TLClass} has the
	 *        {@link ApplicableOperations#BUILT_IN built-in operations} only.
	 */
	default ApplicableOperations getObjectOperations(TLObject object) {
		return object.tType() instanceof TLClass type ? getOperations(type) : ApplicableOperations.BUILT_IN_ONLY;
	}

	/**
	 * The objects whose roles decide whether the given operation may be performed on the given
	 * object.
	 *
	 * <p>
	 * The chains of {@link #getAccessParent(TLClass) access parents} of the object are followed as
	 * long as the access parent delegates the operation, which is mapped to the
	 * {@link #getOperationOnRoleHolder(TLObject, BoundCommandGroup) operation checked on the
	 * parent} at every step. An access parent may lead to several objects, see
	 * {@link AccessParentFunction#resolveAll(TLObject, BoundCommandGroup)}; each of them starts a
	 * chain of its own. The role holders are the ends of these chains, the objects deciding the
	 * operation for themselves: the object itself when its type has no access parent, or when its
	 * access parent does not delegate the given operation.
	 * </p>
	 *
	 * <p>
	 * For an access parent {@link AccessParentFunction#isDisjunctive() combining its parents by
	 * OR}, a role held on one of the role holders may admit the operation. Otherwise, the role
	 * holders are a superset of the objects whose roles admit it.
	 * </p>
	 *
	 * @param object
	 *        The object to access.
	 * @param operation
	 *        The operation to perform on the object.
	 * @return The objects the roles of a user are looked up on, in a stable order. Empty when every
	 *         chain of access parents leads nowhere or runs in a cycle, so that nobody decides for
	 *         the object.
	 * @implSpec An implementation without a notion of access parents answers the object itself.
	 */
	default Set<TLObject> getRoleHolders(TLObject object, BoundCommandGroup operation) {
		return Collections.singleton(object);
	}

	/**
	 * The object whose roles decide whether the given object may be read.
	 *
	 * @param object
	 *        The object to access.
	 * @return The first of the {@link #getRoleHolders(TLObject, BoundCommandGroup) role holders} of
	 *         {@link SimpleBoundCommandGroup#READ}, <code>null</code> when there is none.
	 * @deprecated The role holders depend on the operation, since an access parent may be
	 *             restricted to some operations, and an access parent may lead to several
	 *             objects: use {@link #getRoleHolders(TLObject, BoundCommandGroup)}.
	 */
	@Deprecated
	default TLObject getRoleHolder(TLObject object) {
		Set<TLObject> holders = getRoleHolders(object, SimpleBoundCommandGroup.READ);
		return holders.isEmpty() ? null : holders.iterator().next();
	}

	/**
	 * The operation checked on the {@link #getRoleHolders(TLObject, BoundCommandGroup) role
	 * holders} of the given object in place of the given operation on the object.
	 *
	 * <p>
	 * An object delegating to an access parent is not checked for the operation itself: the
	 * operation is checked on the parent, possibly as another operation (creating or deleting a
	 * part, for instance, is a modification of the whole). Along a chain of access parents, this
	 * mapping applies at every step, up to the first object deciding the operation for itself.
	 * Operations implying the given one on the object are checked on the parent as well, as far as
	 * the access parent delegates them; they contribute to the
	 * {@link #getAdmittingRoles(TLObject, BoundCommandGroup) admitting roles}.
	 * </p>
	 *
	 * @param object
	 *        The object to access.
	 * @param operation
	 *        The operation to perform on the object.
	 * @return The operation checked on the role holder, the given operation for an object deciding
	 *         for itself.
	 * @implSpec An implementation without a notion of access parents answers the given operation.
	 */
	default BoundCommandGroup getOperationOnRoleHolder(TLObject object, BoundCommandGroup operation) {
		return operation;
	}

	/**
	 * The roles admitting the given operation on the given object, when held on one of the
	 * {@link #getRoleHolders(TLObject, BoundCommandGroup) role holders} of the operation.
	 *
	 * <p>
	 * For an object deciding for itself, these are the roles granted the operation, or an operation
	 * implying it, on the object (on its type, or on the object itself for a module singleton with
	 * rights of its own). For an object with an access parent, these are the roles admitting the
	 * operation checked on the parent instead (see {@link #isAllowed(Person, TLObject, BoundCommandGroup)}),
	 * collected along the chain of access parents, as far as the access parent delegates the
	 * operation, or an operation implying it. An object whose access parent is restricted to some
	 * operations adds the roles granted the operation on the object itself.
	 * </p>
	 *
	 * <p>
	 * The bypasses of the access check (administrator, bypassed security checks, a type without
	 * security) are not part of the answer.
	 * </p>
	 *
	 * @param object
	 *        The object to access.
	 * @param operation
	 *        The operation to perform on the object.
	 * @return The admitting roles, empty when no role admits the operation or nobody decides for
	 *         the object.
	 * @implSpec The default answers the roles {@link #getAllowedRoles(TLClass, BoundCommandGroup)
	 *           granted} the operation on the type of the object.
	 */
	default Set<BoundedRole> getAdmittingRoles(TLObject object, BoundCommandGroup operation) {
		return object.tType() instanceof TLClass type ? getAllowedRoles(type, operation) : Collections.emptySet();
	}

	/**
	 * The {@link #getAdmittingRoles(TLObject, BoundCommandGroup) admitting roles} of the given
	 * operation on the given object, grouped by the object they must be held on.
	 *
	 * <p>
	 * Usually, the admitting roles must be held on one of the
	 * {@link #getRoleHolders(TLObject, BoundCommandGroup) role holders} of the operation. An object
	 * whose access parent is restricted to some operations decides a delegated operation by the
	 * roles held on its access parent and by the roles granted the operation (or an operation
	 * implying it) on the object itself, which must be held on the object.
	 * </p>
	 *
	 * @param object
	 *        The object to access.
	 * @param operation
	 *        The operation to perform on the object.
	 * @return The admitting roles by the object they must be held on. Objects without admitting
	 *         roles are left out.
	 * @implSpec The default answers the {@link #getAdmittingRoles(TLObject, BoundCommandGroup)
	 *           admitting roles}, to be held on each of the
	 *           {@link #getRoleHolders(TLObject, BoundCommandGroup) role holders}.
	 */
	default Map<TLObject, Set<BoundedRole>> getAdmittingRolesByHolder(TLObject object, BoundCommandGroup operation) {
		Set<BoundedRole> roles = getAdmittingRoles(object, operation);
		if (roles.isEmpty()) {
			return Collections.emptyMap();
		}
		Map<TLObject, Set<BoundedRole>> result = new LinkedHashMap<>();
		for (TLObject roleHolder : getRoleHolders(object, operation)) {
			result.put(roleHolder, roles);
		}
		return result;
	}

	/**
	 * Returns the roles granted the given command group on the given attribute. Relevant for READ
	 * and WRITE command groups to implement attribute-level access rights.
	 *
	 * <p>
	 * If the attribute has a grant for the command group (see
	 * {@link #hasGrant(TLStructuredTypePart, BoundCommandGroup)}), the returned roles
	 * <b>replace</b> the {@link #getAllowedRoles(TLClass, BoundCommandGroup) object-level grant}
	 * for this attribute: the user may perform the command group on the attribute if he holds one
	 * of the returned roles, no matter whether the class grants him the command group on the object
	 * as a whole. A grant listing no role at all denies the command group to everyone.
	 * </p>
	 *
	 * <p>
	 * Without a grant for the command group, the result is empty and the decision on the object
	 * applies to the attribute.
	 * </p>
	 *
	 * <p>
	 * Attribute rights are configured for a type and an attribute name and apply to that type and
	 * its specializations. The result is the one for objects of the
	 * {@link TLStructuredTypePart#getOwner() owner} of the given attribute.
	 * </p>
	 */
	Set<BoundedRole> getAllowedRoles(TLStructuredTypePart attribute, BoundCommandGroup commandGroup);

	/**
	 * Returns the roles granted the given command group on the given attribute of objects of the
	 * given type.
	 *
	 * <p>
	 * Like {@link #getAllowedRoles(TLStructuredTypePart, BoundCommandGroup)}, but for the
	 * attribute rights in effect for the given type: the most specific attribute rights configured
	 * on the way from the given type to its generalizations for the name of the given attribute.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects whose attribute is accessed.
	 * @param attribute
	 *        The attribute of the given type.
	 * @param commandGroup
	 *        The operation on the attribute.
	 */
	Set<BoundedRole> getAllowedRoles(TLClass type, TLStructuredTypePart attribute, BoundCommandGroup commandGroup);

	/**
	 * Whether the given attribute has an attribute-level grant for the given command group.
	 *
	 * <p>
	 * An attribute with such a grant decides the command group by its own roles instead of the
	 * rights on the object: the user needs one of the roles
	 * {@link #getAllowedRoles(TLStructuredTypePart, BoundCommandGroup)} lists, no matter whether the
	 * class grants him the command group on the object as a whole.
	 * A grant listing no role at all denies the command group on the attribute to every user except
	 * one bypassing the model security, independent of the object the attribute is accessed on.
	 * </p>
	 *
	 * <p>
	 * Attribute rights are configured for a type and an attribute name and apply to that type and
	 * its specializations. The answer is conservative: it is <code>true</code> as soon as the
	 * {@link TLStructuredTypePart#getOwner() owner} of the given attribute or any of its
	 * specializations has an attribute-level grant for the attribute's name.
	 * </p>
	 *
	 * @param attribute
	 *        The attribute to check.
	 * @param commandGroup
	 *        The operation on the attribute.
	 */
	boolean hasGrant(TLStructuredTypePart attribute, BoundCommandGroup commandGroup);

	/**
	 * Whether the given attribute has an attribute-level grant for the given command group on
	 * objects of the given type.
	 *
	 * <p>
	 * Like {@link #hasGrant(TLStructuredTypePart, BoundCommandGroup)}, but exactly for the
	 * attribute rights in effect for the given type, see
	 * {@link #getAllowedRoles(TLClass, TLStructuredTypePart, BoundCommandGroup)}.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects whose attribute is accessed.
	 * @param attribute
	 *        The attribute of the given type.
	 * @param commandGroup
	 *        The operation on the attribute.
	 */
	boolean hasGrant(TLClass type, TLStructuredTypePart attribute, BoundCommandGroup commandGroup);

	/**
	 * The names of the attributes of objects of the given type that a person may read who holds
	 * {@link SimpleBoundCommandGroup#DISCOVER} on the object.
	 *
	 * <p>
	 * A discover attribute with a read grant of its own (see
	 * {@link #hasGrant(TLClass, TLStructuredTypePart, BoundCommandGroup)}) is decided by that grant
	 * instead.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects.
	 * @return The names of the discover attributes in effect for the given type, never
	 *         <code>null</code>.
	 *
	 * @implSpec Without access control configuration, no type has discover attributes.
	 */
	default Set<String> getDiscoverAttributes(TLClass type) {
		return Collections.emptySet();
	}

	/**
	 * Checks whether the given person can perform the given command group on the given attribute
	 * of the given object to be created.
	 *
	 * <p>
	 * The object to be created (e.g. a transient draft that is persisted later on) holds no roles
	 * yet. Its attribute rights are decided as follows:
	 * </p>
	 * <ul>
	 * <li>The attributes of a type {@link #isWithoutSecurity(TLClass) without security} are not
	 * restricted.</li>
	 * <li>Without an attribute-level grant for the command group (see
	 * {@link #hasGrant(TLStructuredTypePart, BoundCommandGroup)}), the attribute is not restricted
	 * beyond the object: the command group is allowed for every person, also for a restricted one or
	 * without a person at all. The right to create the object, checked where it is created, covers
	 * filling in its initial values, and a transient object that is never persisted (e.g. the input
	 * of a dialog) is accessible to whoever holds it.</li>
	 * <li>For an attribute with such a grant, a person bypassing the model security decides by the
	 * bypass.</li>
	 * <li>An attribute-level grant listing no role denies the command group.</li>
	 * <li>For a type whose {@link #getAccessParent(TLClass) access parent} delegates the command
	 * group, the person must hold one of the granted roles on the object deciding the command group
	 * for the access parent, as for an attribute of a persistent object. The access parent of the
	 * object to be created is resolved on the object: its {@link TLObject#tContainer() container},
	 * also for a relation navigating a composition the object is not yet held by, or the value of
	 * its reference. An access parent that is itself to be created continues the chain through its
	 * own access parent, up to the first committed object. The edited object stands for a
	 * {@link TLFormObjectBase form object} editing it. An object to be created without access
	 * parent (in no container, or with an empty reference) is not restricted, it is not accessible
	 * until it is put into a container, which is a write of the container checked in its own
	 * right.</li>
	 * <li>Attribute grants of a command group decided by the roles of the object itself (without
	 * access parent, or with one restricted to other operations) do not restrict an object to be
	 * created, since the roles it will hold are computed only once it exists. This also holds for
	 * an object reaching such an object to be created on its chain of access parents.</li>
	 * </ul>
	 *
	 * <p>
	 * The right to create the object itself is not part of this check, see
	 * {@link #isAllowedCreate(Person, TLClass, TLObject)}.
	 * </p>
	 *
	 * @param person
	 *        The person to check.
	 * @param draft
	 *        The object to be created, e.g. a transient object or an object created in the current
	 *        transaction.
	 * @param attribute
	 *        The attribute of the given object to access.
	 * @param commandGroup
	 *        The operation on the attribute, e.g. {@link SimpleBoundCommandGroup#WRITE} for setting
	 *        its initial value.
	 */
	boolean isAllowedInitial(Person person, TLObject draft, TLStructuredTypePart attribute,
			BoundCommandGroup commandGroup);

	/**
	 * Checks whether the current person can perform the given command group on the given instance.
	 * Works for both built-in and custom operations.
	 * 
	 * @see #isAllowed(Person, TLObject, BoundCommandGroup)
	 */
	default boolean isAllowed(TLObject instance, BoundCommandGroup commandGroup) {
		return isAllowed(TLContext.currentUser(), instance, commandGroup);
	}

	/**
	 * Checks whether the current person can read the given instance.
	 * 
	 * @implSpec Just calls {@link #isAllowed(TLObject, BoundCommandGroup)} with
	 *           {@link SimpleBoundCommandGroup#READ}.
	 */
	default boolean isReadAllowed(TLObject instance) {
		return isAllowed(instance, SimpleBoundCommandGroup.READ);
	}

	/**
	 * Checks whether the given person can perform the given command group on the given instance.
	 * Works for both built-in and custom operations.
	 *
	 * <p>
	 * A deleted object is accessible for nobody, not even for a person bypassing the model
	 * security.
	 * </p>
	 *
	 * <p>
	 * Every person may perform {@link SimpleBoundCommandGroup#DISCOVER} and
	 * {@link SimpleBoundCommandGroup#READ} on a {@link TLModelPart model element} that is not
	 * deleted: it is meta-data, not a business object, see
	 * {@link #isDiscoverAllowed(Person, TLObject)}. The value of an enumeration attribute of a
	 * readable object is therefore readable for every person who may read the attribute. Modifying,
	 * creating and deleting a model element is checked like for any other object.
	 * </p>
	 *
	 * <p>
	 * Every persistent object is checked, whatever its implementation class. A transient object
	 * (including a form object editing a persistent object) is not checked, every operation on it
	 * is allowed. A persistent object that cannot hold roles (it is no
	 * {@link com.top_logic.tool.boundsec.BoundObject}) grants no role: an operation on it is allowed
	 * only for a person bypassing the model security, for a type without security, or through an
	 * access parent of its type.
	 * </p>
	 */
	boolean isAllowed(Person person, TLObject instance, BoundCommandGroup commandGroup);

	/**
	 * Checks whether the given person can read the given instance.
	 * 
	 * @implSpec Just calls {@link #isAllowed(Person, TLObject, BoundCommandGroup)} with
	 *           {@link SimpleBoundCommandGroup#READ}.
	 */
	default boolean isReadAllowed(Person person, TLObject instance) {
		return isAllowed(person, instance, SimpleBoundCommandGroup.READ);
	}

	/**
	 * Checks whether the current person may discover the given instance.
	 *
	 * @implSpec Just calls {@link #isDiscoverAllowed(Person, TLObject)} with the current user.
	 */
	default boolean isDiscoverAllowed(TLObject instance) {
		return isDiscoverAllowed(TLContext.currentUser(), instance);
	}

	/**
	 * Checks whether the given person may discover the given instance.
	 *
	 * <p>
	 * A discoverable object appears in references, enumerations and option lists and shows its
	 * label; its attributes are readable only by their own read right, except the
	 * {@link #getDiscoverAttributes(TLClass) discover attributes} of its type. A person holds
	 * {@link SimpleBoundCommandGroup#DISCOVER} on an object if they hold a role on it that is granted
	 * {@link SimpleBoundCommandGroup#DISCOVER}, any other operation on the object's type, any right on
	 * one of its attributes, or the right to create objects in one of its compositions.
	 * </p>
	 *
	 * <p>
	 * Every person may discover and read a {@link TLModelPart model element} (a type, an attribute,
	 * a module, a classifier of an enumeration) that is not deleted, see
	 * {@link #isAllowed(Person, TLObject, BoundCommandGroup)}. A model element is meta-data that a
	 * computation works with, not a business object - a script may e.g. deliver the type of an
	 * object, a table column may be described by its attribute, and the value of an enumeration
	 * attribute is chosen from the classifiers of its enumeration. Hiding such an element would break
	 * the computation instead of protecting data. Reading the <em>attribute values</em> of a model
	 * element is a separate question that is decided by the access check of the attribute itself.
	 * </p>
	 *
	 * @implSpec Just calls {@link #isAllowed(Person, TLObject, BoundCommandGroup)} with
	 *           {@link SimpleBoundCommandGroup#DISCOVER}.
	 */
	default boolean isDiscoverAllowed(Person person, TLObject instance) {
		return isAllowed(person, instance, SimpleBoundCommandGroup.DISCOVER);
	}

	/**
	 * Checks whether the given person can perform the given command group on the given attribute of
	 * the given instance.
	 *
	 * <p>
	 * No attribute of a deleted object is accessible to anybody.
	 * </p>
	 *
	 * <p>
	 * Every person may perform {@link SimpleBoundCommandGroup#DISCOVER} and
	 * {@link SimpleBoundCommandGroup#READ} on every attribute of a {@link TLModelPart model element}
	 * that is not deleted, like on the element itself (see
	 * {@link #isAllowed(Person, TLObject, BoundCommandGroup)}): a script may e.g. read the target
	 * type of a reference or whether an attribute is multiple. Modifying an attribute of a model
	 * element is checked like for any other object.
	 * </p>
	 *
	 * <p>
	 * The attribute rights applying are those of the type of the given instance for the name of
	 * the given attribute: the most specific attribute rights configured on the way from that type
	 * to its generalizations.
	 * </p>
	 *
	 * <p>
	 * An attribute with attribute rights for the given command group is decided by them. Otherwise,
	 * reading one of the {@link #getDiscoverAttributes(TLClass) discover attributes} of the type
	 * requires {@link SimpleBoundCommandGroup#DISCOVER} on the instance, and any other access the
	 * command group on the instance.
	 * </p>
	 *
	 * <p>
	 * Like {@link #isAllowed(Person, TLObject, BoundCommandGroup)}, every attribute of a transient
	 * object is accessible, and a persistent object that cannot hold roles grants no role on its
	 * attributes.
	 * </p>
	 */
	boolean isAllowed(Person person, TLObject instance, TLStructuredTypePart attribute, BoundCommandGroup commandGroup);

	/**
	 * Checks whether the given person can read the given attribute of the given instance.
	 * 
	 * @implSpec Just calls
	 *           {@link #isAllowed(Person, TLObject, TLStructuredTypePart, BoundCommandGroup)} with
	 *           {@link SimpleBoundCommandGroup#READ}.
	 */
	default boolean isReadAllowed(Person person, TLObject instance, TLStructuredTypePart attribute) {
		return isAllowed(person, instance, attribute, SimpleBoundCommandGroup.READ);
	}

	/**
	 * Checks whether the current person can read the given attribute of the given instance.
	 * 
	 * @implSpec Just calls {@link #isReadAllowed(TLObject, TLStructuredTypePart)} with
	 *           {@link TLContext#currentUser()}.
	 */
	default boolean isReadAllowed(TLObject instance, TLStructuredTypePart attribute) {
		return isReadAllowed(TLContext.currentUser(), instance, attribute);
	}

	/**
	 * Checks whether the given person can create a new child object in the given composition
	 * attribute of the given parent instance.
	 *
	 * <p>
	 * Both conditions of object creation must hold: the person needs the
	 * {@link SimpleBoundCommandGroup#CREATE CREATE} right on the created type (the composition
	 * attribute's target type) in the parent context, <em>and</em> the
	 * {@link SimpleBoundCommandGroup#WRITE WRITE} right on the composition attribute of the parent.
	 * </p>
	 *
	 * @implSpec Just calls {@link #isAllowedCreate(Person, TLObject, TLStructuredTypePart, TLClass)}
	 *           without an explicit type, i.e. with the composition attribute's target type.
	 */
	default boolean isAllowedCreate(Person person, TLObject parent, TLStructuredTypePart compositionAttribute) {
		return isAllowedCreate(person, parent, compositionAttribute, null);
	}

	/**
	 * Checks whether the given person can create a new child object of the given type in the given
	 * composition attribute of the given parent instance.
	 *
	 * <p>
	 * In contrast to {@link #isAllowedCreate(Person, TLObject, TLStructuredTypePart)}, the created
	 * type may be a specialization of the composition attribute's target type: the person needs the
	 * {@link SimpleBoundCommandGroup#CREATE CREATE} right on the given type (not on the target type
	 * of the attribute) in the parent context, <em>and</em> the {@link SimpleBoundCommandGroup#WRITE
	 * WRITE} right on the composition attribute of the parent.
	 * </p>
	 *
	 * @param person
	 *        The person to check.
	 * @param parent
	 *        The object that will hold the created object.
	 * @param compositionAttribute
	 *        The composition attribute of the parent the created object is added to.
	 * @param type
	 *        The type of the object to create. Must be compatible with the target type of the given
	 *        composition attribute. <code>null</code> means the target type of the composition
	 *        attribute.
	 * @throws IllegalArgumentException
	 *         If the given type is not compatible with the target type of the composition attribute.
	 */
	boolean isAllowedCreate(Person person, TLObject parent, TLStructuredTypePart compositionAttribute, TLClass type);

	/**
	 * Checks whether the given person can create an instance of the given type in the given context.
	 *
	 * <p>
	 * This is the first of the two conditions of object creation (see
	 * {@link #isAllowedCreate(Person, TLObject, TLStructuredTypePart, TLClass)}): the person must
	 * hold one of the roles granted the {@link SimpleBoundCommandGroup#CREATE CREATE} command group
	 * on the type, checked on the given context object. When no context is given
	 * (<code>null</code>), the check uses the global security root.
	 * </p>
	 * <p>
	 * A type whose {@link #getAccessParent(TLClass) access parent} delegates
	 * {@link SimpleBoundCommandGroup#CREATE CREATE} has no create grants of its own: creating one of
	 * its objects in a context is writing that context, and creating one without a context is not
	 * restricted, since the object is inaccessible until it is put into a container, which is a
	 * write of the container. A type whose access parent is restricted to operations not including
	 * {@link SimpleBoundCommandGroup#CREATE CREATE} grants it by its own grants, as a type deciding
	 * for itself.
	 * </p>
	 * <p>
	 * Nobody may create an object in a deleted context.
	 * </p>
	 */
	boolean isAllowedCreate(Person person, TLClass type, TLObject context);

	/**
	 * Returns all types that the given person can perform the given command group on (based on
	 * type-level rules; instance-level checks still required for specific objects).
	 *
	 * <p>
	 * A user that bypasses the model security (e.g. an administrator, who may act on every object)
	 * gets <em>all</em> types of the system, including types without any configured rights. A
	 * restricted user without access gets no types at all.
	 * </p>
	 */
	Set<TLClass> getAccessibleTypes(Person person, BoundCommandGroup commandGroup);

	/**
	 * On which stored objects of the given type the given person may perform the given operation,
	 * without looking at the single objects.
	 *
	 * <p>
	 * The answer {@link AccessScope#ALL} means that {@link #isAllowed(Person, TLObject, BoundCommandGroup)}
	 * allows the operation on every object the question is about, {@link AccessScope#NONE} that it denies
	 * the operation on each of them. In doubt, the answer is {@link AccessScope#DIFFERS}.
	 * </p>
	 *
	 * <p>
	 * The question is about the committed current objects of exactly the given type on which the
	 * references of the given context lead to the given targets. A specialization of the type is asked
	 * for separately, since its rights may be different. The answer is given for the committed state, it
	 * does not hold for a transaction with uncommitted changes.
	 * </p>
	 *
	 * <p>
	 * The answer may change with every commit and with the configuration of the roles. It must not be
	 * kept longer than for the evaluation it was requested for.
	 * </p>
	 *
	 * @param person
	 *        The person to check.
	 * @param type
	 *        The concrete type of the objects.
	 * @param commandGroup
	 *        The operation to check.
	 * @param context
	 *        The references leading to a known target on all objects the question is about.
	 */
	default AccessScope getAccessScope(Person person, TLClass type, BoundCommandGroup commandGroup,
			ReferenceContext context) {
		return AccessScope.DIFFERS;
	}

	/**
	 * On which stored objects of the given type the given person may perform the given operation on the
	 * given attribute, without looking at the single objects.
	 *
	 * <p>
	 * The answer corresponds to
	 * {@link #isAllowed(Person, TLObject, TLStructuredTypePart, BoundCommandGroup)} in the same way as
	 * {@link #getAccessScope(Person, TLClass, BoundCommandGroup, ReferenceContext)} corresponds to
	 * {@link #isAllowed(Person, TLObject, BoundCommandGroup)}.
	 * </p>
	 *
	 * @param attribute
	 *        The attribute, as defined or overridden in the type or one of its generalizations.
	 */
	default AccessScope getAccessScope(Person person, TLClass type, TLStructuredTypePart attribute,
			BoundCommandGroup commandGroup, ReferenceContext context) {
		return AccessScope.DIFFERS;
	}

	/**
	 * Determines the single {@link ModelAccessRights} instance.
	 *
	 * <p>
	 * The {@link SecurityConfigurationService} decides the access rights; while the
	 * {@link ThreadContext#isSecurityBypassed() security checks are bypassed}, it grants every access.
	 * </p>
	 *
	 * <p>
	 * Code with bypassed security checks may run before the {@link SecurityConfigurationService} has been
	 * started: the service resolves the configured type and attribute names against the application
	 * model and therefore depends on the {@link com.top_logic.util.model.ModelService}. Setting up the
	 * model in turn touches the model itself - allocating the module singletons applies the default
	 * values of their attributes, and a {@code default-by-expression} default that allocates objects
	 * executes <i>TL-Script</i>. In this case, an implementation granting every access is delivered.
	 * Without bypassed security checks, the {@link SecurityConfigurationService} must be started; asking
	 * for access rights without a security configuration is an error and is reported as one.
	 * </p>
	 */
	static ModelAccessRights getInstance() {
		if (ThreadContext.isSecurityBypassed() && !SecurityConfigurationService.Module.INSTANCE.isActive()) {
			return UncheckedAccessRights.INSTANCE;
		}
		return SecurityConfigurationService.Module.INSTANCE.getImplementationInstance();
	}

}
