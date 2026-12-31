/*
 * SPDX-FileCopyrightText: 2007 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec.manager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.Reloadable;
import com.top_logic.basic.ReloadableManager;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.ListBinding;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.ServiceExtensionPoint;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.AccessControlCategory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.component.ComponentUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.cs.TLObjectChangeSet;
import com.top_logic.model.security.ReferenceContext;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContext;

/**
 * The access manager is responsible to determine the roles for persons on objects.
 *
 * @author <a href="mailto:tsa@top-logic.com">tsa</a>
 */
@ServiceDependencies({
	ThreadContextManager.Module.class
})
@ServiceExtensionPoint(PersistencyLayer.Module.class)
@Label("Access control")
@ServiceCategory.Of(AccessControlCategory.class)
public class AccessManager extends ConfiguredManagedClass<AccessManager.Config> implements Reloadable {

	/**
	 * {@link TypedConfiguration} interface for the {@link AccessManager}.
	 */
	public interface Config extends ConfiguredManagedClass.Config<AccessManager> {

		/** Property name of {@link #getStructures()}. */
		String STRUCTURES = "structures";

		/**
		 * Names of the model modules whose objects are subject to security.
		 */
		@Name(STRUCTURES)
		@ListBinding(attribute = "name")
		List<String> getStructures();

	}

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link AccessManager}.
	 * <p>
	 * <b>Don't call directly.</b> Use
	 * {@link InstantiationContext#getInstance(PolymorphicConfiguration)} instead.
	 * </p>
	 * 
	 * @param context
	 *        For error reporting and instantiation of dependent configured objects.
	 * @param config
	 *        The configuration for the new instance.
	 */
	@CalledByReflection
	public AccessManager(InstantiationContext context, Config config) {
		super(context, config);
        ReloadableManager.getInstance().addReloadable(this);
    }

    /**
     * The {@link AccessManager} service instance.
     */
    public static AccessManager getInstance() {
        return Module.INSTANCE.getImplementationInstance();
    }

    /**
     * Get all roles the person has on the given object.
     * This implementation is based on the basic {@code hasRoles} association.
     *
     * @param aPerson
     *        the person
     * @param aBO
     *        a bound object
     * @return Set of {@link BoundRole}s, never <code>null</code>; empty in case {@code aPerson} or
     *         {@code aBO} is <code>null</code>
     */
	public Set<? extends BoundRole> getRoles(Person aPerson, BoundObject aBO) {
		if (aBO == null || aPerson == null || !ComponentUtil.isValid(aBO)) {
			return Collections.emptySet();
        }
		return aBO.getLocalAndGlobalAndGroupRoles(aPerson);
    }

    /**
	 * Check if the given person has one of the given roles at the given bound object.
	 *
	 * <p>
	 * The roles on a committed object are decided in its
	 * {@link KBUtils#inCommittedState(KnowledgeBase, ComputationEx2) committed state}: a check in a
	 * transaction with uncommitted changes decides as if the changes were not made yet.
	 * </p>
	 *
	 * @param user
	 *        The user that wants to access an object.
	 * @param aBO
	 *        The object that should be accessed.
	 * @param accessRoles
	 *        Roles that allow access to the given object.
	 * @return Whether the given user has one of the given roles on the given object.
	 */
	public boolean hasRole(Person user, BoundObject aBO, Collection<? extends BoundRole> accessRoles) {
		if (user == null) {
			return false;
		}
		if (user.isAdmin()) {
			return true;
		}
		return inCommittedState(aBO, () -> internalHasRole(user, aBO, accessRoles));
	}

	/**
	 * Runs the given role check for the given object in the committed state of the knowledge base.
	 *
	 * <p>
	 * The roles are computed when a transaction commits, so the role parents of a committed object
	 * are navigated in the committed state as well: a check in a transaction with uncommitted
	 * changes decides as if the changes were not made yet. An object created in the running
	 * transaction does not exist in the committed state; its roles are checked in the state of the
	 * transaction.
	 * </p>
	 *
	 * @see KBUtils#inCommittedState(KnowledgeBase, ComputationEx2)
	 */
	private static boolean inCommittedState(BoundObject object,
			ComputationEx2<Boolean, RuntimeException, RuntimeException> check) {
		KnowledgeItem handle = object == null || object.tTransient() ? null : object.tHandle();
		if (handle == null || handle.getState() != KnowledgeItem.State.PERSISTENT) {
			return check.run().booleanValue();
		}
		return KBUtils.inCommittedState(handle.getKnowledgeBase(), check).booleanValue();
	}

	/**
	 * Whether the given user has one of the given roles on the given object without (again checking
	 * for admin access).
	 */
	protected boolean internalHasRole(Person aPerson, BoundObject aBO, Collection<? extends BoundRole> accessRoles) {
		Set<? extends BoundRole> assignedRoles = this.getRoles(aPerson, aBO);
		return CollectionUtil.containsAny(assignedRoles, accessRoles);
	}

	/**
	 * Check if the given person has one of the given roles at the given bound object, regarding
	 * only the identity of the object.
	 *
	 * <p>
	 * In contrast to {@link #hasRole(Person, BoundObject, Collection)}, a historic version of an
	 * object is not checked with the roles granted on that version, but with the roles of its
	 * current object. This decides an operation that modifies data, when it is checked on a
	 * historic version of an object that has been deleted in the meantime.
	 * </p>
	 *
	 * <p>
	 * The roles on a committed object are decided in its
	 * {@link KBUtils#inCommittedState(KnowledgeBase, ComputationEx2) committed state}: a check in a
	 * transaction with uncommitted changes decides as if the changes were not made yet.
	 * </p>
	 *
	 * @param user
	 *        The user that wants to access an object.
	 * @param object
	 *        The object that should be accessed.
	 * @param accessRoles
	 *        Roles that allow access to the given object.
	 * @return Whether the given user has one of the given roles on the identity of the given object
	 *         or on the identity of one of its role parents.
	 */
	public final boolean hasRoleOfIdentity(Person user, BoundObject object,
			Collection<? extends BoundRole> accessRoles) {
		if (user == null) {
			return false;
		}
		if (user.isAdmin()) {
			return true;
		}
		return inCommittedState(object, () -> internalHasRoleOfIdentity(user, object, accessRoles));
	}

	/**
	 * Implementation of {@link #hasRoleOfIdentity(Person, BoundObject, Collection)} without (again)
	 * checking for admin access.
	 */
	protected boolean internalHasRoleOfIdentity(Person person, BoundObject object,
			Collection<? extends BoundRole> accessRoles) {
		return internalHasRole(person, object, accessRoles);
	}

	/**
	 * Whether the given person may hold one of the given roles on some object.
	 * <p>
	 * The answer is never narrower than {@link #hasRole(Person, BoundObject, Collection)}: whenever
	 * that method answers <code>true</code> for the same person and roles on any object, this
	 * method answers <code>true</code> as well. The reverse does not hold: when it cannot tell
	 * cheaply, this method answers <code>true</code>. A <code>false</code> answer therefore means
	 * that the person holds none of the given roles on any object.
	 * </p>
	 *
	 * @param person
	 *        The person to check, <code>null</code> holds no role.
	 * @param roles
	 *        The roles to look for. Without roles, the answer is <code>false</code>.
	 * @return Whether the given person may hold one of the given roles on some object.
	 */
	public boolean hasRoleOnAnyObject(Person person, Collection<? extends BoundRole> roles) {
		if (person == null) {
			return false;
		}
		if (person.isAdmin()) {
			return true;
		}
		if (CollectionUtil.isEmptyOrNull(roles)) {
			return false;
		}
		return internalHasRoleOnAnyObject(person, roles);
	}

	/**
	 * Implementation of {@link #hasRoleOnAnyObject(Person, Collection)} without (again) checking
	 * for admin access and empty roles.
	 * <p>
	 * This implementation computes the roles of a person per object and has no query for the roles
	 * held on any object, so it answers <code>true</code>.
	 * </p>
	 *
	 * @param person
	 *        The person to check, not <code>null</code>.
	 * @param roles
	 *        The roles to look for, not empty.
	 */
	protected boolean internalHasRoleOnAnyObject(Person person, Collection<? extends BoundRole> roles) {
		return true;
	}

	/**
	 * Whether the given person is known to hold one of the given roles on every object of the given
	 * type, without looking at the single objects.
	 * <p>
	 * The answer <code>true</code> means that {@link #hasRole(Person, BoundObject, Collection)} answers
	 * <code>true</code> for every object the question is about. The reverse does not hold: when it
	 * cannot tell cheaply, this method answers <code>false</code>.
	 * </p>
	 * <p>
	 * The question is about the committed current objects of exactly the given type on which the
	 * references of the given context lead to the given targets.
	 * </p>
	 *
	 * @param person
	 *        The person to check, <code>null</code> holds no role.
	 * @param type
	 *        The concrete type of the objects.
	 * @param roles
	 *        The roles to look for. Without roles, the answer is <code>false</code>.
	 * @param context
	 *        The references leading to a known target on all objects the question is about.
	 */
	public final boolean hasRoleOnAllObjects(Person person, TLClass type, Collection<? extends BoundRole> roles,
			ReferenceContext context) {
		if (person == null) {
			return false;
		}
		if (person.isAdmin()) {
			return true;
		}
		if (CollectionUtil.isEmptyOrNull(roles)) {
			return false;
		}
		return internalHasRoleOnAllObjects(person, type, roles, context);
	}

	/**
	 * Implementation of
	 * {@link #hasRoleOnAllObjects(Person, TLClass, Collection, ReferenceContext)} without (again)
	 * checking for admin access and empty roles.
	 * <p>
	 * This implementation computes the roles of a person per object, so it answers <code>false</code>.
	 * An implementation answering <code>true</code> must agree with
	 * {@link #internalHasRole(Person, BoundObject, Collection)}: whoever overrides one of these methods
	 * must check the other one.
	 * </p>
	 *
	 * @param person
	 *        The person to check, not <code>null</code>.
	 * @param roles
	 *        The roles to look for, not empty.
	 */
	protected boolean internalHasRoleOnAllObjects(Person person, TLClass type,
			Collection<? extends BoundRole> roles, ReferenceContext context) {
		return false;
	}

	/**
	 * Check if the current person has one of the given roles at the given bound object.
	 *
	 * <p>
	 * While the {@link ThreadContext#isSecurityBypassed() security checks are bypassed}, access is
	 * granted regardless of the roles. Without a current person, access is denied.
	 * </p>
	 *
	 * @param aBO
	 *        the bound object to check
	 * @param someRoles
	 *        a collection of {@link BoundRole}s
	 * @return <code>true</code>, if the current person has one of the given roles at the given
	 *         bound object, <code>false</code> otherwise
	 */
	public boolean hasRole(BoundObject aBO, Collection<? extends BoundRole> someRoles) {
		if (ThreadContext.isSecurityBypassed()) {
			return true;
		}
		TLContext context = TLContext.getContext();
		if (context == null) {
			return false;
		}

		return hasRole(context.getPerson(), aBO, someRoles);
    }

    /**
	 * Checks the given collection of {@link BoundObject}s and returns only these objects, on which
	 * the given person has one of the given roles.
	 *
	 * @param user
	 *        the person to check
	 * @param someRoles
	 *        a collection of {@link BoundRole}s
	 * @param objects
	 *        the collection of {@link BoundObject}s to check
	 * @return a collection containing only the allowed {@link BoundObject}s of the given collection
	 *         {@code objects}; may be empty but not <code>null</code>
	 */
	public final <T extends BoundObject> Collection<T> getAllowedBusinessObjects(Person user,
			Collection<? extends BoundRole> someRoles, Collection<T> objects) {
		if (user == null) {
			return Collections.emptyList();
		}
		if (user.isAdmin()) {
			return objects;
		}
		if (CollectionUtil.isEmptyOrNull(someRoles)) {
			return Collections.emptyList();
		}

		return internalAllowedBusinessObjects(user, someRoles, objects);
	}

	/**
	 * Implementation of {@link #getAllowedBusinessObjects(Person, Collection, Collection)}
	 */
	protected <T extends BoundObject> Collection<T> internalAllowedBusinessObjects(Person user,
			Collection<? extends BoundRole> someRoles, Collection<T> objects) {
		List<T> result = new ArrayList<>(objects.size());
		for (T obj : objects) {
			if (internalHasRole(user, obj, someRoles)) {
				result.add(obj);
            }
        }
		return result;
	}

	/**
	 * The names of the model modules whose objects are subject to security.
	 * 
	 * @see Config#getStructures()
	 */
	public final Collection<String> getStructureNames() {
		return getConfig().getStructures();
	}

	/**
	 * Initializes the security after application has been started.
	 */
	public void initSecurityAfterStartup() {
		// nothing to initialize
	}

    @Override
	public String getName() {
        return this.getClass().getSimpleName();
    }

    @Override
	public String getDescription() {
        return "Manages security access in the application";
    }

    @Override
	public boolean usesXMLProperties() {
        return true;
    }

    /**
     * This is for sub classes only.
     *
     * @see com.top_logic.basic.Reloadable#reload()
     */
    @Override
	public boolean reload() {
        return true;
    }

	/**
	 * Determines the security parents for the given {@link BoundObject}.
	 * 
	 * @see BoundObject#getSecurityParents()
	 * 
	 * @param object
	 *        The object to get parents for.
	 */
	public Collection<? extends BoundObject> getSecurityParents(BoundObject object) {
		return Collections.emptyList();
	}


    // Subclass hooks

	/**
	 * Checks whether a user can have the role on an object of the specified type.
	 * 
	 * @param type
	 *        The type to check.
	 * @param role
	 *        The role to check.
	 * 
	 * @return <code>true</code> if it is possible that a user has the given role on an object of
	 *         the given type.
	 */
	public boolean canHaveRole(TLClass type, BoundedRole role) {
		return true;
	}

    /**
	 * Hook for subclasses to update the access manager in case of a security change.
	 * 
	 * @param change
	 *        The changes from the {@link KnowledgeBase}.
	 */
	public void handleSecurityUpdate(TLObjectChangeSet change, CommitHandler aHandler) {
        // Nothing to do here - hook for subclasses only
    }
    
	/**
	 * Singleton holder for the {@link AccessManager}.
	 */
	public static final class Module extends TypedRuntimeModule<AccessManager> {

		/** The singleton instance of this module. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<AccessManager> getImplementation() {
			return AccessManager.class;
		}
	}

}
