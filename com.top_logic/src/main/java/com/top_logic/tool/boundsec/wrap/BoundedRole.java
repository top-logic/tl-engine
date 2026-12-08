/*
 * SPDX-FileCopyrightText: 2003 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec.wrap;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.mutable.MutableBoolean;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Log;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.TLID;
import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.col.SimpleCloseableIteratorAdapter;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.basic.col.NameValueBuffer;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.util.MetaObjectUtils;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.service.db2.SimpleQuery;
import com.top_logic.knowledge.util.ItemByNameCache;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLType;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.util.Resources;

/**
 * Persistent {@link BoundRole}.
 *
 * @author <a href="mailto:dro@top-logic.com">dro</a>
 */
@Label("role")
public class BoundedRole extends AbstractBoundWrapper implements BoundRole {
    
    /**
	 * {@link Function0} delivering all {@link BoundedRole}s.
	 * 
	 * @see BoundedRole#getAll()
	 */
	public static class AllRoles extends Function0<List<BoundedRole>> {
	
		@Override
		public List<BoundedRole> apply() {
			return getAll();
		}
	}

	/** The type of KO wrapped by this class. */
    public static final String OBJECT_NAME      = "BoundedRole";
    
	/** Full qualified name of the {@link TLType} of a {@link BoundedRole}. */
	public static final String ROLE_TYPE = "tl.accounts:Role";

	/**
	 * Resolves {@link #ROLE_TYPE}.
	 * 
	 * @implNote Casts result of {@link TLModelUtil#resolveQualifiedName(String)} to
	 *           {@link TLStructuredType}. Potential {@link ConfigurationException} are wrapped into
	 *           {@link ConfigurationError}.
	 * 
	 * @return The {@link TLStructuredType} representing the {@link BoundedRole}s.
	 * 
	 * @throws ConfigurationError
	 *         iff {@link #ROLE_TYPE} could not be resolved.
	 */
	public static TLStructuredType getRoleType() throws ConfigurationError {
		return (TLStructuredType) TLModelUtil.resolveQualifiedName(ROLE_TYPE);
	}

	/** The KO attribute used to store the system role flag. */
    public static final String ROLE_SYSTEM      = "isSystem";    
    
    /**
     * KO Attr Description
     */
    public static final String ATTRIBUTE_DESCRIPTION      = "description";    
    
	/**
	 * Name of the {@link KnowledgeItem} assigning a {@link BoundedRole} to {@link Group} in a
	 * certain context.
	 * 
	 * <p>
	 * The source is the context object, the destination is the assigned role and the {@link Group}
	 * that gets assigned the role is given in the {@link #ATTRIBUTE_OWNER} attribute.
	 * </p>
	 * 
	 * @see #ATTRIBUTE_OBJECT
	 * @see #ATTRIBUTE_OBJECT
	 * @see #ATTRIBUTE_ROLE
	 */
    public static final String ROLE_ASSIGNMENT_OBJECT_NAME = "hasRole";

	/**
	 * Name of the {@link TLStructuredType} for objects in the table
	 * {@link #ROLE_ASSIGNMENT_OBJECT_NAME}.
	 */
	public static final String ROLE_ASSIGNMENT_TYPE = "tl.accounts:RoleAssignment";

	/**
	 * Attribute of the {@link #ROLE_ASSIGNMENT_OBJECT_NAME} pointing to the {@link Group} that owns
	 * the role on the source object of the link.
	 */
	public static final String ATTRIBUTE_OWNER = "owner";

	/**
	 * Attribute of the {@link #ROLE_ASSIGNMENT_OBJECT_NAME} pointing to the context object of the
	 * link.
	 */
	public static final String ATTRIBUTE_OBJECT = "source";

	/**
	 * Attribute of the {@link #ROLE_ASSIGNMENT_OBJECT_NAME} pointing to the role of the link.
	 */
	public static final String ATTRIBUTE_ROLE = "dest";

	private static volatile ItemByNameCache<String> BY_NAME_CACHE;

	/**
	 * Creates a {@link BoundedRole}.
	 */
	@CalledByReflection
    public BoundedRole(KnowledgeObject ko) {
        super(ko);
    }

	@Override
	public TLID getID() {
		return KBUtils.getWrappedObjectName(this);
	}

	/**
	 * Determines the {@link #ROLE_ASSIGNMENT_OBJECT_NAME role assignments} for the given context.
	 */
	public static CloseableIterator<KnowledgeObject> roleAssignmentsForContext(KnowledgeItem context) {
		return findRoleAssigmenents(context, ATTRIBUTE_OBJECT);
	}

	/**
	 * Determines the {@link #ROLE_ASSIGNMENT_OBJECT_NAME role assignments} for the given role.
	 */
	public static CloseableIterator<KnowledgeObject> roleAssignmentsForRole(KnowledgeItem role) {
		return findRoleAssigmenents(role, ATTRIBUTE_ROLE);
	}

	/**
	 * Determines the {@link #ROLE_ASSIGNMENT_OBJECT_NAME role assignments} which assign a role to
	 * the given group.
	 */
	public static CloseableIterator<KnowledgeObject> roleAssignmentsForGroup(KnowledgeItem group) {
		return findRoleAssigmenents(group, ATTRIBUTE_OWNER);
	}

	private static CloseableIterator<KnowledgeObject> findRoleAssigmenents(KnowledgeItem item, String refAttrName) {
		KnowledgeBase kb = item.getKnowledgeBase();

		MetaObject roleAssignmentType = kb.getMORepository().getMetaObject(ROLE_ASSIGNMENT_OBJECT_NAME);
		MOReference referenceAttr = MetaObjectUtils.getReference(roleAssignmentType, refAttrName);

		Expression search = eqBinary(reference(referenceAttr), literal(item));
		SimpleQuery<KnowledgeObject> query =
			SimpleQuery.queryUnresolved(KnowledgeObject.class, roleAssignmentType, search);
		return kb.compileSimpleQuery(query).searchStream();
	}

	/**
	 * Determines the {@link #ROLE_ASSIGNMENT_OBJECT_NAME role assignments} which assigns any role
	 * on the given context object to the given group.
	 */
	public static CloseableIterator<KnowledgeObject> roleAssignmentsForContextAndGroup(KnowledgeItem context,
			KnowledgeItem group) {
		KnowledgeBase kb = context.getKnowledgeBase();

		MetaObject roleAssignmentType = kb.getMORepository().getMetaObject(ROLE_ASSIGNMENT_OBJECT_NAME);
		MOReference contextAttr = MetaObjectUtils.getReference(roleAssignmentType, ATTRIBUTE_OBJECT);
		MOReference groupAttr = MetaObjectUtils.getReference(roleAssignmentType, ATTRIBUTE_OWNER);

		Expression search = and(
			eqBinary(reference(contextAttr), literal(context)),
			eqBinary(reference(groupAttr), literal(group)));
		SimpleQuery<KnowledgeObject> query =
			SimpleQuery.queryUnresolved(KnowledgeObject.class, roleAssignmentType, search);
		return kb.compileSimpleQuery(query).searchStream();
	}

	/**
	 * Determines the {@link #ROLE_ASSIGNMENT_OBJECT_NAME role assignments} which assigns the given
	 * role on the given context object to any group.
	 */
	public static CloseableIterator<KnowledgeObject> roleAssignmentsForContextAndRole(KnowledgeItem context,
			KnowledgeItem role) {
		KnowledgeBase kb = context.getKnowledgeBase();

		MetaObject roleAssignmentType = kb.getMORepository().getMetaObject(ROLE_ASSIGNMENT_OBJECT_NAME);
		MOReference contextAttr = MetaObjectUtils.getReference(roleAssignmentType, ATTRIBUTE_OBJECT);
		MOReference roleAttr = MetaObjectUtils.getReference(roleAssignmentType, ATTRIBUTE_ROLE);

		Expression search = and(
			eqBinary(reference(contextAttr), literal(context)),
			eqBinary(reference(roleAttr), literal(role)));
		SimpleQuery<KnowledgeObject> query =
			SimpleQuery.queryUnresolved(KnowledgeObject.class, roleAssignmentType, search);
		return kb.compileSimpleQuery(query).searchStream();
	}

	/**
	 * What the role is for and where it is held, in the language of the current user.
	 *
	 * <p>
	 * A role an application declares is described by the text the application ships under the
	 * resource key {@link #descriptionKey(String) of its name}, in every language of the
	 * application. A text an administrator entered for the role
	 * ({@link #ATTRIBUTE_DESCRIPTION}) takes precedence over it. The stored copy of the shipped
	 * text, which a declared role gets when it is created, is no text of an administrator: it is
	 * recognized by being the shipped text in one of the languages of the application.
	 * </p>
	 *
	 * @return The description, empty for a role without one.
	 */
	public String getDescription() {
		String stored = StringServices.nonNull((String) getValue(ATTRIBUTE_DESCRIPTION));
		ResKey key = descriptionKey(getName());
		String shipped = Resources.getInstance().getString(key, null);
		if (StringServices.isEmpty(shipped)) {
			return stored;
		}
		if (stored.isEmpty() || isShippedDescription(key, stored)) {
			return shipped;
		}
		return stored;
	}

	private static boolean isShippedDescription(ResKey key, String text) {
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			if (text.equals(Resources.getInstance(locale).getString(key, null))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The resource key under which an application ships the {@link #getDescription() description}
	 * of the role with the given name.
	 */
	public static ResKey descriptionKey(String roleName) {
		return com.top_logic.base.services.I18NConstants.ROLE_DESCRIPTION.key(roleName);
	}

    /**
     * Check if this is a system role,
     * i.e. cannot be deleted by users
     * 
     * @return true if this is a system role
     */
    public boolean isSystem() {
		return tGetDataBooleanValue(ROLE_SYSTEM);
    }
    
    /**
     * Set if this is a system role,
     * i.e. cannot be deleted by users
     * 
     * @param isSystem the system flag value
     */
    public void setIsSystem(boolean isSystem) {
		this.tSetData(ROLE_SYSTEM, Boolean.valueOf(isSystem));
    }

    @Override
	public void setName(String aName) {
        this.setValue(NAME_ATTRIBUTE, aName);
    }    

    /**
     * Create a new {@link BoundedRole} with the specified name.
     * 
     * The role will <em>not</em> be commited.
     *
     * @param aName             the name of the {@link BoundedRole}; must not be null
     * @param aKnowledgeBase the {@link KnowledgeBase} in which to create the {@link BoundedRole};
     *                          must not be null
     *
     * @return the new {@link BoundedRole} wrapper; never null
     */
    public static BoundedRole createBoundedRole (String aName,
                                                 KnowledgeBase aKnowledgeBase) {
            
        BoundedRole theRole = null;

		{
			KnowledgeObject theKO = aKnowledgeBase.createKnowledgeObject(OBJECT_NAME);
            theKO.setAttributeValue (NAME_ATTRIBUTE, aName);

            theRole = (BoundedRole) WrapperFactory.getWrapper(theKO);
        }

        return theRole;
    }

    /**
     * Create a new {@link BoundedRole} with the specified name in the default knowledge base.
     *
     * @param aName             the name of the {@link BoundedRole}; must not be null
     *
     * @return the new {@link BoundedRole} wrapper; never null
     */
    public static BoundedRole createBoundedRole (String aName) {
        return createBoundedRole(aName, getDefaultKnowledgeBase());
    }
    
    /**
	 * Get a {@link BoundedRole} by its name.
	 * 
	 * @param kb
	 *        the {@link KnowledgeBase} to fetch the Role from.
	 * @param name
	 *        the name of the role
	 * @return the {@link BoundedRole} or null if it doesn't exist
	 */
	public static BoundedRole getRoleByName(KnowledgeBase kb, String name) {
		if (kb == getDefaultKnowledgeBase()) {
			return fromCache(kb, name);
		}
        
		KnowledgeObject theRoleKO = (KnowledgeObject) kb
			.getObjectByAttribute(OBJECT_NAME, NAME_ATTRIBUTE, name);
            
        if (theRoleKO != null) {
            return (BoundedRole) WrapperFactory.getWrapper(theRoleKO);
        }
        return null;
    }

    /**
     * Get a {@link BoundedRole} by its name in the default KB.
     * 
     * @param   aName           the name of the role
     * @return  the {@link BoundedRole} or null if it doesn't exist
     */
    public static BoundedRole getRoleByName(String aName) {
		return fromCache(getDefaultKnowledgeBase(), aName);
    }

	private static BoundedRole fromCache(KnowledgeBase defaultKB, String name) {
		if (StringServices.isEmpty(name)) {
			return null;
		}

		KnowledgeItem cachedRole = getOrInstallByNameCache(defaultKB).getValue().get(name);
		if (cachedRole == null) {
			return null;
		}
		return cachedRole.getWrapper();

	}

	private static ItemByNameCache<String> getOrInstallByNameCache(KnowledgeBase defaultKB) {
		ItemByNameCache<String> byNameCache = BY_NAME_CACHE;
		if (byNameCache == null || byNameCache.kb() != defaultKB) {
			// First access to cache or default KB has changed (PersistencyLayer may have been
			// restarted).
			byNameCache = new ItemByNameCache<>((DBKnowledgeBase) defaultKB, OBJECT_NAME, NAME_ATTRIBUTE, String.class);
			BY_NAME_CACHE = byNameCache;
		}
		return byNameCache;
	}

    /**
     * Get a {@link BoundedRole} by its identifier
     * 
     * @param   aKB             the {@link KnowledgeBase} to fetch the Role from.
     * @param   anID            the identifier of the role
     * @return  the {@link BoundedRole} or null if it doesn't exist
     */
	public static final BoundedRole getInstance(KnowledgeBase aKB, TLID anID) {
		return (BoundedRole) WrapperFactory.getWrapper(anID, OBJECT_NAME, aKB);
     }

    /**
     * Get a {@link BoundedRole} by its identifier in the default KB.
     * 
     * @param   anID            the identifier of the role
     * @return  the {@link BoundedRole} or null if it doesn't exist
     */
	public static BoundedRole getInstance(TLID anID) {
		return (BoundedRole) WrapperFactory.getWrapper(anID, OBJECT_NAME);
    }

    /**
     * Get all {@link BoundedRole} for the given {@link KnowledgeBase}.
     * 
     * @param   aKB  the {@link KnowledgeBase} to fetch the Role from.
     * @return  A list of {@link BoundedRole}s, never null.
     */
	public static final List<BoundedRole> getAll(KnowledgeBase aKB) {
		Collection<KnowledgeObject> allKOs = aKB.getAllKnowledgeObjects(BoundedRole.OBJECT_NAME);
		List<BoundedRole> result = new ArrayList<>(allKOs.size());
		Iterator<KnowledgeObject> koIter = allKOs.iterator();
        while (koIter.hasNext()) {
			result.add(WrapperFactory.getWrapper(koIter.next()));
        }
        return result;
     }

    /**
     * Get all {@link BoundedRole} for the default {@link KnowledgeBase}.
     * 
     * @return  a list of {@link BoundedRole}s, never null.
     */
	public static final List<BoundedRole> getAll() {
        return getAll(getDefaultKnowledgeBase());
    }
    
	/**
	 * Removes a direct role association for the given person to the given role.
	 *
	 * @param person
	 *        The person to remove the role from.
	 * @param role
	 *        The role to remove from the given person, may be <code>null</code> to indicate all
	 *        roles.
	 *
	 * @return Whether anything was actually removed.
	 */
	public static boolean removeRoleForPerson(TLObject context, Person person, BoundedRole role) {
		Group group = person.getRepresentativeGroup();
		if (group == null) {
			return false;
		}
		return removeRoleAssignments(context, group, role);
	}

	/**
	 * All roles available for the {@link Person} in the given context including roles globally
	 * assigned to the {@link Person}.
	 * 
	 * @param person
	 *        The {@link Person} to get the roles for.
	 * @return All available roles for the given {@link Person}.
	 * 
	 * @see BoundObject#getLocalAndGlobalRoles(Person)
	 */
	public static Set<BoundRole> getLocalAndGlobalRoles(TLObject context, Person person) {
		Set<BoundRole> result = new HashSet<>();

		addRoles(result, context, person.getRepresentativeGroup());
		return result;
	}

	/**
	 * Whether the given {@link Person} has any role in the given context.
	 * 
	 * @see #getLocalAndGlobalRoles(TLObject, Person)
	 */
	public static boolean hasLocalOrGlobalOrGroupRole(TLObject context, Person aPerson) {

		for (Group group : Group.getGroups(aPerson, true, true)) {
			if (hasRole(context, group)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * All roles available in the given context for the given {@link Person} including the global
	 * roles of the {@link Person} and the roles the {@link Person} has according to {@link Group}
	 * memberships.
	 * 
	 * @param person
	 *        The {@link Person} to get the roles for.
	 * @return The roles available for the given person.
	 */
	public static Set<BoundRole> getLocalAndGlobalAndGroupRoles(TLObject context, Person person) {
		Set<BoundRole> result = new HashSet<>();

		Group representativeGroup = person.getRepresentativeGroup();
		if (representativeGroup != null && addRolesFromMemo(result, context, person, representativeGroup)) {
			return result;
		}

		// Note: The Group.getGroups() resolution does not deliver the representative group of a
		// person. It also only resolves group membership of representative groups, not groups in
		// general. Therefore, adding groups to groups will not have the desired effect.
		addRoles(result, context, representativeGroup);

		for (Group group : Group.getGroups(person, true, true)) {
			addRoles(result, context, group);
		}

		return result;
	}

	/**
	 * Adds the roles the groups of the given person hold on the given object and its role parents
	 * from the {@link RoleAssignmentMemo} of the current interaction.
	 * <p>
	 * The result is the same as from {@link #addRoles(Set, TLObject, Group)} for each group, but a
	 * check over many objects does not issue queries per object.
	 * </p>
	 * 
	 * @return Whether the roles could be determined from the memo. If not, nothing has been added.
	 */
	private static boolean addRolesFromMemo(Set<BoundRole> result, TLObject context, Person person,
			Group representativeGroup) {
		RoleAssignmentMemo memo = RoleAssignmentMemo.current(context.tKnowledgeBase());
		if (memo == null) {
			return false;
		}
		List<TLObject> roleHolders = new ArrayList<>();
		roleHolders.add(context);
		if (context instanceof BoundObject) {
			BoundHelper.collectAllSecurityParents((BoundObject) context, roleHolders::add);
		}
		for (TLObject roleHolder : roleHolders) {
			if (!memo.covers(roleHolder)) {
				return false;
			}
		}

		Collection<Group> groups = Group.getGroups(person, true, true);
		for (TLObject roleHolder : roleHolders) {
			memo.addRoles(result, roleHolder, representativeGroup);
			for (Group group : groups) {
				memo.addRoles(result, roleHolder, group);
			}
		}
		return true;
	}

	/**
	 * The roles assigned to members of the given group in the given context.
	 * @param owner
	 *        The group to get the roles for
	 *
	 * @return the roles available for the object and the given person, <code>null</code> if no
	 *         roles are available for that person
	 */
	public static Set<BoundRole> getRoles(TLObject context, Group owner) {
		Set<BoundRole> result = new HashSet<>();
		addRoles(result, context, owner);
		return result;
	}

	private static boolean hasRole(TLObject context, Group owner) {
		if (BoundedRole.hasLocalRole(context, owner)) {
			return true;
		}
		if (context instanceof BoundObject) {
			BoundObject ancestor = (BoundObject) context;
			MutableBoolean result = new MutableBoolean(false);
			BoundHelper.visitAllSecurityParents(ancestor, secParent -> {
				if (BoundedRole.hasLocalRole(secParent, owner)) {
					result.setTrue();
					return false;
				} else {
					return true;
				}
			});
			return result.booleanValue();
		}
		return false;
	}

	private static boolean hasLocalRole(TLObject context, Group owner) {
		try (CloseableIterator<KnowledgeObject> it = queryAssignedRoles(context, owner)) {
			return it.hasNext();
		}
	}

	private static void addRoles(Set<BoundRole> result, TLObject context, Group owner) {
		BoundedRole.addLocalRoles(result, context, owner);
		if (!(context instanceof BoundObject)) {
			return;
		}
		BoundHelper.collectAllSecurityParents((BoundObject) context,
			secParent -> BoundedRole.addLocalRoles(result, secParent, owner));
	}

	/**
	 * Adds the roles the given group holds directly on the given object.
	 * 
	 * @param owner
	 *        The group holding the roles, <code>null</code> for all groups.
	 */
	static void addLocalRoles(Collection<BoundRole> result, TLObject context, Group owner) {
		try (CloseableIterator<KnowledgeObject> it = queryAssignedRoles(context, owner)) {
			while (it.hasNext()) {
				result.add(((KnowledgeItem) it.next().getAttributeValue(ATTRIBUTE_ROLE)).getWrapper());
			}
		}
	}

	/**
	 * Copies all role assignments from the given context to the given context.
	 * 
	 * @param toContext
	 *        The destination context to copy role assignments to.
	 * @param fromContext
	 *        The source context of role assignments to copy from.
	 */
	public static void copyRoleAssignments(TLObject toContext, TLObject fromContext) {
		copyRoleAssignments(toContext, fromContext, null);
	}

	/**
	 * Copies role assignments from the given context to the given context.
	 * 
	 * @param toContext
	 *        The destination context to copy role assignments to.
	 * @param fromContext
	 *        The source context of role assignments to copy from.
	 * @param filter
	 *        Only copy the given roles, <code>null</code> means to copy all roles.
	 */
	public static void copyRoleAssignments(TLObject toContext, TLObject fromContext,
			Collection<? extends BoundedRole> filter) {
		KnowledgeObject fromHandle = (KnowledgeObject) fromContext.tHandle();
		KnowledgeObject toHandle = (KnowledgeObject) toContext.tHandle();
		try (CloseableIterator<KnowledgeObject> it = roleAssignmentsForContext(fromHandle)) {
			while (it.hasNext()) {
				KnowledgeObject fromLink = it.next();
				KnowledgeObject roleHandle = (KnowledgeObject) fromLink.getAttributeValue(ATTRIBUTE_ROLE);
				if (filter == null || filter.contains(roleHandle.getWrapper())) {
					KnowledgeObject groupHandle = (KnowledgeObject) fromLink.getAttributeValue(ATTRIBUTE_OWNER);
					internalAssignRole(toHandle, groupHandle, roleHandle);
				}
			}
		}
	}

	/**
	 * Removes a direct role associations for the given group to the given role in the given
	 * context.
	 * 
	 * @param group
	 *        The Group to remove the role from.
	 * @param role
	 *        The role to remove from the group, may be <code>null</code> to indicate all roles.
	 *
	 * @return Whether when anything was actually removed.
	 */
	public static boolean removeRoleAssignments(TLObject context, Group group, BoundedRole role) {
		checkAssignmentContext(context);
		KnowledgeObject contextHandle = (KnowledgeObject) context.tHandle();
		KnowledgeObject groupHandle = group.tHandle();
		try (CloseableIterator<KnowledgeObject> it = roleAssignmentsForContextAndGroup(contextHandle, groupHandle)) {
			if (role != null) {
				KnowledgeObject theRoleObj = role.tHandle();
				while (it.hasNext()) {
					KnowledgeObject link = it.next();
					if (theRoleObj.equals(link.getAttributeValue(ATTRIBUTE_ROLE))) {
						link.delete();
						return true;
					}
				}
				return false;
			} else {
				boolean anyAssignmnent = it.hasNext();
				KBUtils.deleteAllKI(it);
				return anyAssignmnent;
			}
		}

	}

	/**
	 * Remove all directly assigned roles in the given context.
	 * 
	 * @return Whether something was actually removed.
	 */
	public static boolean removeRoleAssignments(TLObject context, BoundedRole aRole) {
		checkAssignmentContext(context);
		{
			KnowledgeObject contextItem = (KnowledgeObject) context.tHandle();
			KnowledgeObject roleItem = aRole.tHandle();
			try (CloseableIterator<KnowledgeObject> iter = roleAssignmentsForContextAndRole(contextItem, roleItem)) {
				return KBUtils.deleteAllKI(iter);
			}
		}
	}

	/**
	 * Removes all {@link #assignRole(TLObject, Group, BoundedRole) explicit role assignments} from
	 * the given context.
	 * 
	 * @param context
	 *        The context to remove role assignments from.
	 * @return Whether anything has been actually removed.
	 */
	public static boolean removeRoleAssignments(TLObject context) {
		checkAssignmentContext(context);
		{
			KnowledgeObject item = (KnowledgeObject) context.tHandle();
			try (CloseableIterator<KnowledgeObject> iter = roleAssignmentsForContext(item)) {
				return KBUtils.deleteAllKI(iter);
			}
		}
	}

	private static boolean hasRoleAssigned(TLObject context, Group owner, BoundedRole role) {
		KnowledgeObject roleHandle = role.tHandle();

		try (CloseableIterator<KnowledgeObject> it = queryAssignedRoles(context, owner)) {
			while (it.hasNext()) {
				if (it.next().getAttributeValue(ATTRIBUTE_ROLE) == roleHandle) {
					return true;
				}
			}
			return false;
		}
	}

	private static CloseableIterator<KnowledgeObject> queryAssignedRoles(TLObject context, Group group) {
		if (!WrapperHistoryUtils.isCurrent(context)) {
			// A role assignment holds for each version of the object: it is found at the current
			// object.
			context = WrapperHistoryUtils.getCurrent(context);
			if (context == null) {
				return new SimpleCloseableIteratorAdapter<>(Collections.<KnowledgeObject> emptyIterator());
			}
		}
		KnowledgeObject ko = (KnowledgeObject) context.tHandle();
		CloseableIterator<KnowledgeObject> it;
		if (group == null) {
			it = roleAssignmentsForContext(ko);
		} else {
			it = roleAssignmentsForContextAndGroup(ko, group.tHandle());
		}
		return it;
	}

	/**
	 * Assigns the given {@link BoundedRole} to the given {@link Person} in the given context.
	 */
	public static void assignRole(TLObject context, Person person, BoundedRole role) {
		assignRole(context, person.getRepresentativeGroup(), role);
	}

	/**
	 * Assigns the given {@link BoundedRole} to the given {@link Group} in the given context.
	 */
	public static void assignRole(TLObject context, Group group, BoundedRole role) {
		checkAssignmentContext(context);
		if (group == null) {
			return;
		}

		if (!hasRoleAssigned(context, group, role)) {
			internalAssignRole(context.tHandle(), group.tHandle(), role.tHandle());
		}
	}

	/**
	 * Checks that the given object can be the context of a role assignment.
	 *
	 * <p>
	 * A role assignment holds for each version of an object. A historic version is therefore no
	 * context of an assignment.
	 * </p>
	 *
	 * @throws IllegalArgumentException
	 *         If the given object is a historic version.
	 */
	private static void checkAssignmentContext(TLObject context) {
		if (!WrapperHistoryUtils.isCurrent(context)) {
			throw new IllegalArgumentException(
				"A historic version cannot be the context of a role assignment: " + context);
		}
	}

	private static void internalAssignRole(KnowledgeItem contextHandle, KnowledgeObject groupHandle,
			KnowledgeObject roleHandle) {
		KnowledgeBase kb = contextHandle.getKnowledgeBase();
		NameValueBuffer initialValues = new NameValueBuffer(3);
		initialValues.put(ATTRIBUTE_OBJECT, contextHandle);
		initialValues.put(ATTRIBUTE_ROLE, roleHandle);
		initialValues.put(ATTRIBUTE_OWNER, groupHandle);
		kb.createKnowledgeItem(HistoryUtils.getTrunk(), ROLE_ASSIGNMENT_OBJECT_NAME, initialValues);
	}

	/**
	 * Fetches the {@link BoundedRole}s for the given role names.
	 * 
	 * <p>
	 * If a configured role could not be retrieved an error is logged.
	 * </p>
	 * 
	 * @param log
	 *        {@link Protocol} to log errors to.
	 * @param roleNames
	 *        Names of the desired roles.
	 * 
	 * @return Collection containing the roles. May be unmodifiable.
	 */
	public static Collection<BoundedRole> getRolesByName(Log log, Collection<String> roleNames) {
		Map<String, BoundedRole> rolesByName = getRolesByName(roleNames);
		roleNames.stream()
			.filter(requiredRole -> !rolesByName.containsKey(requiredRole))
			.forEach(missingRole -> errorMissingRole(log, missingRole));
		return rolesByName.values();
	}

	private static void errorMissingRole(Log log, String roleName) {
		StringBuilder noRoleFound = new StringBuilder();
		noRoleFound.append("No role with name '");
		noRoleFound.append(roleName);
		noRoleFound.append("' found.");
		log.error(noRoleFound.toString());
	}

	/**
	 * Fetches the required roles from the default {@link KnowledgeBase}.
	 * 
	 * <p>
	 * When a role for a given name could not be found, there is no entry with the key in the
	 * result.
	 * </p>
	 * 
	 * @param roleNames
	 *        The required roles.
	 * 
	 * @return Mapping from the name of the found roles to the role.
	 */
	public static Map<String, BoundedRole> getRolesByName(Collection<String> roleNames) {
		switch (roleNames.size()) {
			case 0: {
				return Collections.emptyMap();
			}
			case 1: {
				String roleName = roleNames.iterator().next();
				BoundedRole role = BoundedRole.getRoleByName(roleName);
				if (role != null) {
					return Collections.singletonMap(roleName, role);
				} else {
					return Collections.emptyMap();
				}
			}
			default: {
				Map<String, KnowledgeItem> allCachedRoles =
					getOrInstallByNameCache(getDefaultKnowledgeBase()).getValue();
				Map<String, BoundedRole> result = new HashMap<>();
				for (String roleName : roleNames) {
					KnowledgeItem roleItem = allCachedRoles.get(roleName);
					if (roleItem == null) {
						// No such item
						continue;
					}
					result.put(roleName, roleItem.getWrapper());
				}
				return result;
			}
		}
	}

}

