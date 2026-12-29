/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.AccessControlCategory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.SimpleBoundObject;
import com.top_logic.tool.boundsec.wrap.BoundWrapper;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContext;

/**
 * Common, configurable helper functions for the security framework.
 * <p>
 * This class can easily be overridden to modify aspects of the bound security
 * as needed by applications.
 * </p>
 * @author    <a href="mailto:kha@top-logic.com">kha</a>
 */
@Label("Security helper functions")
@ServiceCategory.Of(AccessControlCategory.class)
public class BoundHelper extends ManagedClass {

    /** When asking for groups this will merge in the groups of the super object */
    public static final int INHERIT_ROLES = 0x0001;

    /** Tells {@link BoundChecker}s to ignore the included Object. */
    public static final int IGNORE_OBJECT = 0x0002;

	/**
	 * Configuration of the {@link BoundHelper}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public static interface Config extends ServiceConfiguration<BoundHelper> {
		// No additional properties.
	}

    /** The default {@link com.top_logic.tool.boundsec.BoundObject} */
	private BoundObject defaultObject;

    /**
     * Flag indicating that the delete protection flags in different components
     * can be changed by the user.
     */
    boolean allowChangeDeleteProtection = false;

    /**
     * Flag indicating whether disabled buttons can be pressed anyway.
     */
    boolean allowExecuteDisabledButtons = false;

	/**
	 * Creates a new {@link BoundHelper} from the given configuration.
	 * 
	 * @param context
	 *        {@link InstantiationContext} to instantiate sub configurations.
	 * @param config
	 *        Configuration for this {@link BoundHelper}.
	 */
	public BoundHelper(InstantiationContext context, Config config) {
		super(context, config);
    }

    /**
     * Get the default {@link com.top_logic.tool.boundsec.BoundObject}.
     *
     * @return the default {@link com.top_logic.tool.boundsec.BoundObject}
     */
    public BoundObject getDefaultObject() {
        if (defaultObject == null) {
			defaultObject = newDefaultObject();
        }
        return defaultObject;
    }

	/**
	 * Creates the object that is cached and later returned by {@link #getDefaultObject()}.
	 */
	protected BoundObject newDefaultObject() {
		return new SimpleBoundObject("defaultObject");
	}

    /**
     * Check if the current user is allowed to navigate the
     * given {@link BoundObject}.
     * Defaults to true here and should be overridden in sub classes.
     *
     * @param anObject  the {@link BoundObject}
     * @return if the current user is allowed to navigate the
     * given {@link BoundObject}.
     */
    public boolean allowNavigate(BoundObject anObject) {
        return true;
    }


    /**
     * Return true when the current Person has any role on the given {@link BoundObject}.
     *
     * This will check for superuser modes and care about resolving
     * the current Person.
     *
     * @param anObject the object to check against.
     */
    public boolean hasAnyRole(BoundObject anObject) {
        if (anObject == null) {
            return false;
        }

        TLContext context = TLContext.getContext();
        if (context == null)
            return true;   // no Context, no Security

        if (ThreadContext.isAdmin()) {
            return true;
        }
		{
			Person currPerson = TLContext.currentUser();
            if (currPerson == null)
                return false;   // no Person, no Security

            return hasAnyRole(anObject, currPerson);
        }
    }

    /**
     * Hook for subclasses to modify the {@link #hasAnyRole(BoundObject, Person)} semantics.
     *
     * Per default we just ask the {@link BoundObject}.
     *
     * @param anObject the object to check against.
     * @param aPerson  the Person to check against.
     */
    public boolean hasAnyRole(BoundObject anObject, Person aPerson) {
		return !AccessManager.getInstance().getRoles(aPerson, anObject).isEmpty(); // anObject.hasAnyRole(aPerson);
    }

    /**
     * Make {@code aDest} have all the same Roles as {@code aSource}.
     *
     * For TL this relies on {@link BoundWrapper}.
     */
    public void copyRoles (BoundObject aSource, BoundObject aDest) {

		if ((aSource instanceof BoundWrapper) && (aDest instanceof BoundWrapper)) {
			BoundedRole.removeRoleAssignments(aSource);
			BoundedRole.copyRoleAssignments(aDest, aSource);
		}
    }

	/**
	 * Check if the role is in use in the system, i.e. if a user has the role somewhere (used to
	 * check if it can be safely deleted).
	 * 
	 * @param aRole
	 *        the role. Must not be <code>null</code>.
	 * @return true if the role is in use
	 */
    public boolean isRoleInUse(BoundedRole aRole) {
        try {
            boolean inUse = false;
			try (CloseableIterator<KnowledgeObject> theRoleKAs = BoundedRole.roleAssignmentsForRole(aRole.tHandle())) {
				while (theRoleKAs.hasNext() && !inUse) {
					KnowledgeObject theKA = theRoleKAs.next();
					inUse = theKA.getAttributeValue(BoundedRole.ATTRIBUTE_OWNER) != null;
				}
			}

            return inUse;
        }
        catch (Exception wex) {
            return false;
        }
    }

    /**
	 * Returns the only instance of this class.
	 * 
	 * The instance to be returned can be configured in the typed configuration in the
	 * {@link BoundHelper} section.
	 * 
	 * @return The only instance of this class.
	 */
	public static BoundHelper getInstance() {
		return Module.INSTANCE.getImplementationInstance();
    }


    /** Merge to collections (assuming they are sets).
     *
     * @param c1 may be null
     * @param c2 may be null
     */
	public static final <T> Set<? extends T> merge(Set<? extends T> c1, Set<? extends T> c2) {
        if (c1 == null || c1.isEmpty())
            return c2;
        if (c2 == null || c2.isEmpty())
            return c1;
		HashSet<T> result = new HashSet<>(c1.size() + c2.size());
        result.addAll(c1);
        result.addAll(c2);
        return result;
    }

    /** Remove all Roles from {@code aDest} and Copy the Roles from {@code aSource} */
    public static void inheritSecurity(BoundObject aSource, BoundObject aDest) {
		BoundedRole.removeRoleAssignments(aDest);
		BoundedRole.copyRoleAssignments(aDest, aSource);
    }
    
    /**
     * This method sets the {@link #allowChangeDeleteProtection} flag.
     */
    public void setAllowChangeDeleteProtection(boolean aAllowChangeDeleteProtection) {
        this.allowChangeDeleteProtection = aAllowChangeDeleteProtection;
    }

    /**
     * This method gets the {@link #allowChangeDeleteProtection} flag.
     */
    public boolean isAllowChangeDeleteProtection() {
        return this.allowChangeDeleteProtection;
    }

    /**
     * This method sets the {@link #allowExecuteDisabledButtons} flag.
     */
    public void setAllowExecuteDisabledButtons(boolean aAllowExecuteDisabledButtons) {
        this.allowExecuteDisabledButtons = aAllowExecuteDisabledButtons;
    }

    /**
     * This method gets the {@link #allowExecuteDisabledButtons} flag.
     */
    public boolean isAllowExecuteDisabledButtons() {
        return this.allowExecuteDisabledButtons;
    }

	/**
	 * Visits all all security parents (recursively) of the given object and consumes them. No
	 * parent is visited twice. The parents are visited in breadth first order.
	 * 
	 * @param object
	 *        The object whose security parents must be visited.
	 * @param consumer
	 *        {@link Consumer} to apply to the security parent.
	 * 
	 * @see #visitAllSecurityParents(BoundObject, Function)
	 */
	public static void collectAllSecurityParents(BoundObject object, Consumer<BoundObject> consumer) {
		visitAllSecurityParents(object, secParent -> {
			consumer.accept(secParent);
			return true;
		});
	}

	/**
	 * Visits all all security parents (recursively) of the given object and applies the given
	 * function. No parent is visited twice. The parents are visited in breadth first order.
	 * 
	 * @param object
	 *        The object whose security parents must be visited.
	 * @param fun
	 *        {@link Function} to apply to the security parent. The return value decides whether
	 *        traversing is continued. If <code>true</code> then the function is applied to the next
	 *        parent, <code>false</code> ends the traversing.
	 * 
	 * @see #collectAllSecurityParents(BoundObject, Consumer)
	 */
	public static void visitAllSecurityParents(BoundObject object, Function<BoundObject, Boolean> fun) {
		Collection<? extends BoundObject> securityParents = object.getSecurityParents();
		if (securityParents.isEmpty()) {
			return;
		}
		HashSet<BoundObject> seen = new HashSet<>();
		List<BoundObject> toProcess = new ArrayList<>(securityParents);
		List<BoundObject> parents = new ArrayList<>();
		mainLoop:
		while (!toProcess.isEmpty()) {
			for (BoundObject parent : toProcess) {
				boolean isNew = seen.add(parent);
				if (isNew) {
					if (!fun.apply(parent)) {
						break mainLoop;
					}
					parents.addAll(parent.getSecurityParents());
				}
			}
			List<BoundObject> l = toProcess;
			toProcess = parents;
			parents = l;
			parents.clear();
		}
	}

	/**
	 * Singleton holder for the {@link BoundHelper}.
	 */
	public static final class Module extends TypedRuntimeModule<BoundHelper> {

		/** The singleton instance of this module. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<BoundHelper> getImplementation() {
			return BoundHelper.class;
		}
	}

}
