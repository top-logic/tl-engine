/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager;

import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.base.cluster.ClusterManager;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.boundsec.ElementSecurityStorage;
import com.top_logic.element.boundsec.manager.rule.RoleProvider.Type;
import com.top_logic.element.boundsec.manager.rule.RoleProvider;
import com.top_logic.element.boundsec.manager.rule.RoleRule;
import com.top_logic.element.boundsec.manager.rule.RuleHistory;
import com.top_logic.element.boundsec.manager.rule.config.HistoryMode;
import com.top_logic.knowledge.security.SecurityStorage.StorageEntry;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.Committable;
import com.top_logic.knowledge.service.InteractionRevisionMemo;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.StorageException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.export.PreloadContext;
import com.top_logic.model.cs.TLObjectChangeSet;
import com.top_logic.model.security.ReferenceContext;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.TLContext;
import com.top_logic.util.Utils;

/**
 * The {@link StorageAccessManager} stores roles in the security storage for fast access.
 *
 * @author <a href="mailto:CBR@top-logic.com">CBR</a>
 */
@ServiceDependencies({
		ConnectionPoolRegistry.Module.class, // needed by SecurityStorage
		ClusterManager.Module.class// needed by SecurityStorage
})
public class StorageAccessManager extends ElementAccessManager {

	/**
	 * {@link TypedConfiguration} interface for the {@link StorageAccessManager}.
	 */
	public interface Config extends ElementAccessManager.Config {

		/** Property name of {@link #getRebuildStrategy()}. */
		String REBUILD_STRATEGY = "rebuild-strategy";

		/** Property name of {@link #getResetOnInit()}. */
		String RESET_ON_INIT = "reset-on-init";

		/** Property name of {@link #getRebuildAfterStartup()}. */
		String REBUILD_AFTER_STARTUP = "rebuild-after-startup";

		/** Property name of {@link #getSkipRebuildOnStartup()}. */
		String SKIP_REBUILD_ON_STARTUP = "skip-rebuild-on-startup";

		/** Property name of {@link #getUsePersonRoleCache()}. */
		String USE_PERSON_ROLE_CACHE = "use-person-role-cache";

		/** Property name of {@link #getStorage()}. */
		String STORAGE = "storage";

		/** Property name of {@link #getUpdateManager()}. */
		String UPDATE_MANAGER = "update-manager";

		/** The rebuild strategy to use. */
		@Name(REBUILD_STRATEGY)
		RebuildStrategy getRebuildStrategy();

		/**
		 * @see StorageAccessManager#resetOnInit
		 */
		@Name(RESET_ON_INIT)
		boolean getResetOnInit();

		/**
		 * @see StorageAccessManager#rebuildAfterStartup
		 */
		@Name(REBUILD_AFTER_STARTUP)
		boolean getRebuildAfterStartup();

		/**
		 * @see StorageAccessManager#skipRebuildOnStartup
		 */
		@Name(SKIP_REBUILD_ON_STARTUP)
		boolean getSkipRebuildOnStartup();

		/**
		 * Whether the roles of a person are computed once for all objects and cached for the
		 * person.
		 * 
		 * <p>
		 * If not set, the roles of a person are looked up in the security storage for each access
		 * check.
		 * </p>
		 */
		@Name(USE_PERSON_ROLE_CACHE)
		boolean getUsePersonRoleCache();

		/**
		 * The storage holding the precomputed roles of all users on all objects.
		 */
		@Name(STORAGE)
		@ImplementationClassDefault(SecurityStorage.class)
		@ItemDefault
		PolymorphicConfiguration<? extends SecurityStorage> getStorage();

		/**
		 * The component updating the security storage, when objects or role assignments change.
		 */
		@Name(UPDATE_MANAGER)
		@ImplementationClassDefault(ElementSecurityUpdateManager.class)
		@ItemDefault
		PolymorphicConfiguration<? extends ElementSecurityUpdateManager> getUpdateManager();

	}

	/**
	 * The {@link RoleComputation} of the current person in the current interaction.
	 *
	 * <p>
	 * A computation may keep roles, see {@link PersonRoleCache}. It is therefore only valid for the
	 * committed state it was created for. It is kept by person, since the current person of an
	 * interaction may change.
	 * </p>
	 * 
	 * @see #getRoleComputation(Person)
	 */
	private static final InteractionRevisionMemo<Map<Person, RoleComputation>> PERSON_ROLE_MEMO =
		new InteractionRevisionMemo<>("personRoleComputation", kb -> new HashMap<>());

	/**
	 * Answers of {@link #internalHasRoleOnAnyObject(Person, Collection)} in the current
	 * interaction.
	 * <p>
	 * The groups of a person are part of the committed state the memo is valid for, so the answers
	 * are kept by person.
	 * </p>
	 */
	private static final InteractionRevisionMemo<Map<RolesOfPerson, Boolean>> ROLE_ON_ANY_OBJECT_MEMO =
		new InteractionRevisionMemo<>("roleOnAnyObject", kb -> new HashMap<>());

	/**
	 * For the identifier of an object, the groups by the identifier of the role they hold on each
	 * version of the object according to the storage.
	 *
	 * @see #storedRolesOfIdentity(TLID)
	 */
	private static final InteractionRevisionMemo<Map<TLID, Map<TLID, Set<Group>>>> VERSION_ROLES_MEMO =
		new InteractionRevisionMemo<>("storedRolesOfVersions", kb -> new HashMap<>());

	/**
	 * Number of attempts to update the entries of changed role rules, when other cluster nodes
	 * change the numbers of the rules concurrently.
	 */
	private static final int MAX_SYNCHRONIZE_ATTEMPTS = 10;

	/**
	 * Suffix of the definition hash of a rule whose results are not kept in the storage.
	 *
	 * @see RuleAnalysis#isStored(RoleProvider)
	 */
	private static final String NOT_STORED_SUFFIX = ":not-stored";

    /** Saves the security storage instance. */
    private final SecurityStorage securityStorage;

	/**
	 * Whether the security storage must be rebuilt completely at the end of the startup.
	 *
	 * <p>
	 * This is the case, if the stored numbers of the role rules are not consistent with the content
	 * of the storage, e.g. when the storage was never rebuilt with the stored numbers.
	 * </p>
	 */
	protected boolean dirty = false;

	/**
	 * Whether {@link #initRulesAfterStartup()} has run, i.e. a {@link #dirty} storage is rebuilt
	 * at the next startup and no longer at the end of the running one.
	 */
	private volatile boolean _initialized;

    private final ElementSecurityUpdateManager securityUpdateManager;

    /**
     * Flag indicating that the {@link StorageAccessManager} has already been started (the
     * {@link #reload()} method has been called).
     */
    protected boolean started = false;

	/**
	 * The roles whose stored entries are not up to date during an update process, <code>null</code>
	 * while no update is running.
	 */
	private volatile InvalidRoles _invalidRoles;

	/** @see Config#getRebuildStrategy() */
	private final RebuildStrategy _rebuildStrategy;

    /** Flag whether a potential security rebuilding will be done not until completed application startup. */
    protected final boolean rebuildAfterStartup;

    /** Flag indicating whether the storage should be rebuild on each application startup. */
    protected boolean resetOnInit;
    
    /**
     * Flag indicating whether to skip storage rebuild on application startup. This will
     * override the {@link #rebuildAfterStartup} and {@link #resetOnInit} flags.
     */
    protected boolean skipRebuildOnStartup;

	private final boolean usePersonRoleCache;

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link StorageAccessManager}.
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
	public StorageAccessManager(InstantiationContext context, Config config) {
		super(context, config);
		_rebuildStrategy = config.getRebuildStrategy();
		resetOnInit = config.getResetOnInit();
		rebuildAfterStartup = config.getRebuildAfterStartup();
		skipRebuildOnStartup = config.getSkipRebuildOnStartup();
		usePersonRoleCache = config.getUsePersonRoleCache();
		securityStorage = createSecurityStorage(context, config);
		securityUpdateManager = createUpdateManager(context, config);
    }

	private SecurityStorage createSecurityStorage(InstantiationContext context, Config config) {
		SecurityStorage result = context.getInstance(config.getStorage());
		if (result == null) {
			context.error("SecurityStorage is not allowed to be null.");
		}
		return result;
	}

	private ElementSecurityUpdateManager createUpdateManager(InstantiationContext context, Config config) {
		ElementSecurityUpdateManager result = context.getInstance(config.getUpdateManager());
		if (result == null) {
			context.error("SecurityUpdateManager is not allowed to be null.");
		}
		return result;
	}

	@Override
	public Config getConfig() {
		return (Config) super.getConfig();
	}

    /**
	 * Returns the internal object which is used to update security.
	 */
    public final SecurityStorage getSecurityStorage() {
    	return securityStorage;
    }

	/**
	 * Marks roles whose stored entries are not up to date. Such a role is computed, instead of taking
	 * it from the storage, until {@link #removeInvalidObjects()} is called.
	 *
	 * <p>
	 * Must be called before entries are computed in an update process, followed by
	 * {@link #removeInvalidObjects()} when the entries are written. An update process consisting of
	 * several steps does this for each step. The given collections must not be changed in between.
	 * </p>
	 *
	 * @param anInvalidObjectsList
	 *        The stored value for all roles for objects in the collection is invalid.
	 * @param someInvalidObjectsByRole
	 *        For each role the stored value for each object have become invalid.
	 * @param invalidRules
	 *        The stored value for the role of such a rule is invalid for all objects that match the
	 *        rule.
	 * 
	 * @see #removeInvalidObjects()
	 */
	public void setInvalidObjects(Collection<BoundObject> anInvalidObjectsList,
			Map<BoundRole, Set<BoundObject>> someInvalidObjectsByRole, Set<RoleProvider> invalidRules) {
		InvalidRoles invalidRoles = new InvalidRoles(Objects.requireNonNull(anInvalidObjectsList),
			Objects.requireNonNull(someInvalidObjectsByRole), Objects.requireNonNull(invalidRules));
		InvalidRoles current = _invalidRoles;
		if (current != null) {
			throw new IllegalStateException("Concurrent update in StorageAccessManager " + this
				+ ". Current values: " + current + ". New values: " + invalidRoles);
		}
		_invalidRoles = invalidRoles;
	}

	/**
	 * Removes the marks set by {@link #setInvalidObjects(Collection, Map, Set)}. Call this method when
	 * the entries of the marked roles are written.
	 */
	public void removeInvalidObjects() {
		_invalidRoles = null;
	}

	/**
	 * The roles whose stored entries are not up to date during an update process.
	 *
	 * @param objects
	 *        The objects on which all roles are invalid.
	 * @param objectsByRole
	 *        The objects on which a single role is invalid.
	 * @param rules
	 *        The rules whose role is invalid on all objects they match.
	 */
	private record InvalidRoles(Collection<BoundObject> objects, Map<BoundRole, Set<BoundObject>> objectsByRole,
			Set<RoleProvider> rules) {

		boolean contains(BoundObject object, BoundRole role) {
			if (objects.contains(object)) {
				return true;
			}
			if (objectsByRole.getOrDefault(role, Collections.emptySet()).contains(object)) {
				return true;
			}
			for (RoleProvider rule : rules) {
				if (rule.getRole().equals(role) && rule.matches(object)) {
					return true;
				}
			}
			return false;
		}

	}

	/**
	 * The algorithm updating the storage when objects change.
	 */
	public final ElementSecurityUpdateManager getSecurityUpdateManager() {
		return securityUpdateManager;
	}

    /**
	 * Gets the security parents of an object.
	 *
	 * @param bo
	 *        The object to get the security parents from.
	 * @return List with the IDs of the security parents of the given object
	 */
	protected final List<TLID> getSecurityParentIDs(BoundObject bo) {
		return getSecurityParentIDs(Collections.singletonList(bo));
    }

    /**
	 * Gets the security parents of the given objects object.
	 *
	 * @param businessObjects
	 *        The objects to get the security parents from.
	 * 
	 * @return List with the IDs of the security parents of the given objects.
	 */
	protected List<TLID> getSecurityParentIDs(Collection<? extends BoundObject> businessObjects) {
		List<TLID> resultIdList = new ArrayList<>();
		for (BoundObject bo : businessObjects) {
			resultIdList.add(bo.getID());
			BoundHelper.collectAllSecurityParents(bo, parent -> resultIdList.add(parent.getID()));
    	}
		return resultIdList;
    }

    /**
	 * Gets the groups the given person is member of.
	 *
	 * @param aPerson
	 *        the person to get the groups from
	 * @return {@link List} with the {@link TLID}s of the groups the given person is member of.
	 */
    @SuppressWarnings("unchecked")
	protected List<TLID> getGroupIDs(Person aPerson) {
		@SuppressWarnings("rawtypes")
		List groupIds = getGroups(aPerson);
		WrapperFactory.toObjectNamesInline(groupIds);
		return groupIds;
    }



    @Override
	public Set<? extends BoundRole> getRoles(Person aPerson, BoundObject aBO) {
        if (securityStorage.isRebuilding()) {
			switch (rebuildStrategy()) {
				case BLOCK:
					waitForRebuilding();
					break;
				case COMPUTE:
					return super.getRoles(aPerson, aBO);
				case DENY:
					return new HashSet<>();
				default:
					break;
			}
        }
		if (aBO != null && aPerson != null && needsEvaluation(aBO, null)) {
			return evaluateRoles(aPerson, aBO);
		}
		return getRoleComputation(aPerson).getRoles(aBO);
    }

    @Override
	protected boolean internalHasRole(Person aPerson, BoundObject aBO, Collection<? extends BoundRole> accessRoles) {
        if (securityStorage.isRebuilding()) {
			switch (rebuildStrategy()) {
				case BLOCK:
					waitForRebuilding();
					break;
				case COMPUTE:
					return super.hasRole(aPerson, aBO, accessRoles);
				case DENY:
					return false;
				default:
					break;
			}
        }
		if (aBO != null && needsEvaluation(aBO, accessRoles)) {
			return evaluateHasRole(aPerson, aBO, accessRoles);
		}
		return getRoleComputation(aPerson).hasRole(aBO, accessRoles);
    }

	/**
	 * Whether the roles on the given object cannot be answered by a lookup of the identities of the
	 * object and its role parents in the storage.
	 *
	 * <p>
	 * This is the case, if the object or one of its role parents is a historic version, or if a rule
	 * that is not stored may grant a role there.
	 * </p>
	 *
	 * @param roles
	 *        The roles asked for, <code>null</code> for all roles.
	 */
	final boolean needsEvaluation(BoundObject object, Collection<? extends BoundRole> roles) {
		RuleAnalysis analysis = getRuleAnalysis();
		if (needsEvaluation(analysis, object, roles)) {
			return true;
		}
		if (analysis.isStorageSufficientForCurrentObjects()) {
			return false;
		}
		boolean[] result = { false };
		BoundHelper.visitAllSecurityParents(object, parent -> {
			if (needsEvaluation(analysis, parent, roles)) {
				result[0] = true;
				return Boolean.FALSE;
			}
			return Boolean.TRUE;
		});
		return result[0];
	}

	private static boolean needsEvaluation(RuleAnalysis analysis, BoundObject object,
			Collection<? extends BoundRole> roles) {
		if (!(object instanceof TLObject item) || !item.tValid()) {
			// Nothing can be evaluated on a deleted object.
			return false;
		}
		if (RuleHistory.isHistoric(item)) {
			return true;
		}
		if (item.tType() instanceof TLClass type) {
			return roles == null ? analysis.hasNotStoredRule(type) : analysis.hasNotStoredRule(type, roles);
		}
		return false;
	}

	private boolean evaluateHasRole(Person person, BoundObject object, Collection<? extends BoundRole> roles) {
		Collection<Group> groups = getGroups(person);
		for (BoundRole role : roles) {
			if (CollectionUtil.containsAny(groups, getEffectiveGroups(object, role))) {
				return true;
			}
		}
		return false;
	}

	private Set<BoundRole> evaluateRoles(Person person, BoundObject object) {
		Collection<Group> groups = getGroups(person);
		Set<BoundRole> result = new HashSet<>();
		for (BoundedRole role : BoundedRole.getAll()) {
			if (CollectionUtil.containsAny(groups, getEffectiveGroups(object, role))) {
				result.add(role);
			}
		}
		return result;
	}

	/**
	 * Answers from the {@link SecurityStorage}, which holds an entry for each object a group has a
	 * role on, inherited roles included through the entry on the role parent.
	 * <p>
	 * The answer is <code>true</code> while the storage is rebuilding or cannot be read. Answers are
	 * kept in an {@link InteractionRevisionMemo}.
	 * </p>
	 */
	@Override
	protected boolean internalHasRoleOnAnyObject(Person person, Collection<? extends BoundRole> roles) {
		if (securityStorage.isRebuilding()) {
			return true;
		}
		RuleAnalysis analysis = getRuleAnalysis();
		for (BoundRole role : roles) {
			if (analysis.isBeyondStorage(role)) {
				// The role may be held on a historic version of an object or through a rule that is
				// not stored, which the storage does not know.
				return true;
			}
		}
		Set<TLID> roleIDs = roleIDs(roles);
		if (roleIDs.isEmpty()) {
			return false;
		}
		Map<RolesOfPerson, Boolean> memo = ROLE_ON_ANY_OBJECT_MEMO.current(PersistencyLayer.getKnowledgeBase());
		if (memo == null) {
			return lookupRoleOnAnyObject(person, roleIDs);
		}
		RolesOfPerson key = new RolesOfPerson(person.tId(), roleIDs);
		Boolean result = memo.get(key);
		if (result == null) {
			result = Boolean.valueOf(lookupRoleOnAnyObject(person, roleIDs));
			if (!securityStorage.isRebuilding()) {
				memo.put(key, result);
			}
		}
		return result.booleanValue();
	}

	/**
	 * Decides from the rules, if the {@link SecurityStorage} holds the entries of these rules.
	 *
	 * <p>
	 * The roles on a single object are answered from the storage. It is only known to agree with the
	 * rules while it is updated with each commit and its generation is that of the loaded rules.
	 * </p>
	 */
	@Override
	protected boolean internalHasRoleOnAllObjects(Person person, TLClass type, Collection<? extends BoundRole> roles,
			ReferenceContext context) {
		return super.internalHasRoleOnAllObjects(person, type, roles, context) && isStorageUpToDate(context);
	}

	/**
	 * Whether the {@link SecurityStorage} holds the entries of the loaded rules for all committed
	 * objects.
	 *
	 * <p>
	 * The state stored in the database is read once for each evaluation, see
	 * {@link ReferenceContext#answerOnce(Object, java.util.function.BooleanSupplier)}: another cluster
	 * node may rebuild the storage or change its generation without a commit of the
	 * {@link KnowledgeBase}.
	 * </p>
	 */
	private boolean isStorageUpToDate(ReferenceContext context) {
		if (securityStorage.isRebuilding() || !securityStorage.isAutoUpdate() || dirty) {
			return false;
		}
		long generation = getLoadedRules().getGeneration();
		return generation != LoadedRules.NO_GENERATION
			&& context.answerOnce(new StoredState(generation),
				() -> readGeneration() == generation && !securityStorage.isDirty());
	}

	/**
	 * The question, whether the storage in the database is up to date for the given
	 * {@link LoadedRules#getGeneration() generation} of the rules.
	 */
	private record StoredState(long generation) {
		// Pure data.
	}

	private boolean lookupRoleOnAnyObject(Person person, Collection<TLID> roleIDs) {
		try {
			return securityStorage.hasRoleOnAnyObject(getGroupIDs(person), roleIDs);
		} catch (StorageException ex) {
			Logger.error("Unable to determine whether person '" + person.getName()
				+ "' has a role on any object, assuming it has.", ex, StorageAccessManager.class);
			return true;
		}
	}

	private static Set<TLID> roleIDs(Collection<? extends BoundRole> roles) {
		Set<TLID> result = new HashSet<>();
		for (BoundRole role : roles) {
			if (role instanceof BoundedRole withId) {
				result.add(withId.tIdLocal());
			}
		}
		return result;
	}

    @Override
	protected <T extends BoundObject> Collection<T> internalAllowedBusinessObjects(Person user,
			Collection<? extends BoundRole> someRoles, Collection<T> objects) {
        if (securityStorage.isRebuilding()) {
			switch (rebuildStrategy()) {
				case BLOCK:
					waitForRebuilding();
					break;
				case COMPUTE:
					return super.getAllowedBusinessObjects(user, someRoles, objects);
				case DENY:
					return new ArrayList<>(0);
				default:
					break;
			}
        }
		PreloadContext preload = new PreloadContext();
		try {
			return filterAllowed(preload, user, someRoles, objects);
		} finally {
			preload.close();
		}
	}

	private <T extends BoundObject> Collection<T> filterAllowed(PreloadContext preload, Person user,
			Collection<? extends BoundRole> someRoles, Collection<T> objects) {
		if (objects.size() > 1 && !getRuleAnalysis().isStorageSufficientForCurrentObjects()) {
			// The role parents of each object are visited to find out, whether the storage answers.
			preloadRuleNavigation(preload, objects, true);
		}
		List<T> simple = new ArrayList<>(objects.size());
		List<T> toEvaluate = new ArrayList<>();
		for (T object : objects) {
			if (needsEvaluation(object, someRoles)) {
				toEvaluate.add(object);
			} else {
				simple.add(object);
			}
		}
		prefetchVersions(preload, toEvaluate);
		List<T> evaluated = new ArrayList<>();
		for (T object : toEvaluate) {
			if (evaluateHasRole(user, object, someRoles)) {
				evaluated.add(object);
			}
		}
		if (evaluated.isEmpty() && simple.size() == objects.size()) {
			return getRoleComputation(user).getAllowedBusinessObjects(someRoles, objects);
		}
		if (simple.isEmpty()) {
			return evaluated;
		}
		Set<T> allowed = new HashSet<>(getRoleComputation(user).getAllowedBusinessObjects(someRoles, simple));
		allowed.addAll(evaluated);
		List<T> result = new ArrayList<>(allowed.size());
		for (T object : objects) {
			if (allowed.contains(object)) {
				result.add(object);
			}
		}
		return result;
    }

	/**
	 * The rebuild strategy which must be used, when the {@link #securityStorage} is currently
	 * rebuilding.
	 *
	 * @see SecurityStorage#isRebuilding()
	 */
	protected RebuildStrategy rebuildStrategy() {
		switch (_rebuildStrategy) {
			case BLOCK:
				if (SecurityStorage.isCurrentReloadingThread()) {
					/* Do not block when the current thread is the rebuilding thread to avoid
					 * dead-lock. */
					Logger.warn(
						"Can not block, because caller is the rebuilding thread. Blocking would cause dead-lock.",
						StorageAccessManager.class);
					return RebuildStrategy.COMPUTE;
				} else {
					return RebuildStrategy.BLOCK;
				}
			default:
				return _rebuildStrategy;
		}
	}

	@Override
	void startStorage() {
		super.startStorage();
		securityStorage.startUp(this);
		securityUpdateManager.startUp(this, securityStorage);
	}

	@Override
	protected void shutDown() {
		// A running load updates the storage.
		stopRefresh();
		securityUpdateManager.shutDown();
		securityStorage.shutDown();
		super.shutDown();
	}

	/**
	 * Replaces the loaded rules and brings the security storage in line with them.
	 *
	 * <p>
	 * With an incremental update, the entries of a rule that is new or whose definition changed are
	 * computed, the entries of a rule that no longer exists are deleted, and the entries of all
	 * other rules are not touched. Inheritance rules that derive their role from the role of such a
	 * rule are computed again, too.
	 * </p>
	 *
	 * <p>
	 * The incremental update runs within a commit of the {@link KnowledgeBase}, see
	 * {@link #synchronizeInCommit(ElementSecurityStorage, CommitHandler, LoadedRules, boolean)}.
	 * </p>
	 */
	@Override
	boolean installRules(LoadedRules rules, boolean rebuild) {
		if (rebuild) {
			return rebuildStorage(rules);
		}
		return synchronizeStorage(rules);
	}

	/**
	 * Brings the security storage in line with the rules at the end of the startup.
	 *
	 * <p>
	 * The rules are loaded again, so that the storage is built with the rules of all data committed
	 * during the startup, e.g. by startup hooks changing the data a {@link RoleRuleContributor}
	 * derives its rules from. A load requested concurrently (by {@link #refreshRoleRules()}) runs
	 * either before, then its result is loaded again here, or after, then it brings the storage
	 * built here in line with the rules it loads.
	 * </p>
	 */
	@Override
	void initRulesAfterStartup() {
		synchronized (_loadLock) {
			LoadedRules current = collectRoleRules(getLoadedRules().getSecurityParents());
			if (current == null) {
				current = getLoadedRules();
			}
			try {
				if (resetOnInit || dirty || securityStorage.isDirty()) {
					if (skipRebuildOnStartup) {
						Logger.warn(
							"Skipping rebuilding of SecurityStorage as configured. Security could be inconsistent.",
							StorageAccessManager.class);
						setLoadedRules(current);
					} else if (rebuildAfterStartup) {
						setLoadedRules(current);
						RebuildStorageAfterStartupThread.rebuildAfterStartup();
					} else {
						rebuildStorage(current);
					}
				} else if (!skipRebuildOnStartup) {
					synchronizeStorage(current);
				} else {
					setLoadedRules(current);
				}
			} finally {
				_initialized = true;
			}
		}
	}

	/**
	 * Marks the security storage for a complete rebuild.
	 *
	 * <p>
	 * Before the end of the startup, the rebuild follows in the running startup, see
	 * {@link #initRulesAfterStartup()}: nothing is reported then. Afterwards, the storage is rebuilt
	 * at the next startup, which is reported once.
	 * </p>
	 */
	private void requireRebuild(RoleRuleNumbers stored) {
		if (dirty) {
			return;
		}
		dirty = true;
		if (_initialized) {
			Logger.info("The security storage is not consistent with the numbers of the role rules"
				+ (stored.hasState() ? "" : ", which are not stored yet")
				+ ", it is rebuilt completely at the next startup.", StorageAccessManager.class);
		}
	}

	/**
	 * Takes the numbers from the stored state of the security storage.
	 *
	 * <p>
	 * A rule without stored number receives the number it would get when the state is stored next.
	 * The rules belong to no {@link LoadedRules#getGeneration() generation} until they are brought
	 * in line with the storage.
	 * </p>
	 */
	@Override
	Map<String, Integer> assignRuleNumbers(Set<String> ruleIds) {
		RoleRuleNumbers stored = RoleRuleNumbers.read(ConnectionPoolRegistry.getDefaultConnectionPool());
		if (!stored.isStorageConsistent()) {
			requireRebuild(stored);
		}
		return numbersOf(stored.withNumbers(ruleIds), ruleIds);
	}

	private static Map<String, Integer> numbersOf(RoleRuleNumbers numbers, Set<String> ruleIds) {
		Map<String, Integer> result = new HashMap<>();
		for (String ruleId : ruleIds) {
			result.put(ruleId, Integer.valueOf(numbers.getEntry(ruleId).number()));
		}
		return result;
	}

	@Override
	boolean hasCurrentRules() {
		return getLoadedRules().getGeneration() == readGeneration();
	}

	private static long readGeneration() {
		ConnectionPool pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		PooledConnection connection = pool.borrowReadConnection();
		try {
			return RoleRuleNumbers.readGeneration(connection);
		} catch (SQLException ex) {
			throw new IllegalStateException("Unable to read the generation of the role rules.", ex);
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

	/**
	 * Rebuilds the security storage completely with the given rules and records the rules it was
	 * rebuilt with.
	 *
	 * <p>
	 * Must be called while synchronized on {@link #_loadLock}.
	 * </p>
	 */
	private boolean rebuildStorage(LoadedRules rules) {
		ConnectionPool pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		Set<String> ids = rules.getRulesById().keySet();
		RoleRuleNumbers allocated = RoleRuleNumbers.update(pool, stored -> stored.withNumbers(ids));
		Map<String, Integer> numbers = numbersOf(allocated, ids);
		LoadedRules numbered = rules.withNumbers(numbers, LoadedRules.NO_GENERATION);
		setLoadedRules(numbered);
		if (!securityStorage.reload()) {
			return false;
		}
		Map<String, String> hashes = new HashMap<>();
		for (RoleProvider rule : numbered.getRulesById().values()) {
			hashes.put(rule.getId(), definitionHash(numbered, rule));
		}
		RoleRuleNumbers rebuilt = RoleRuleNumbers.update(pool,
			stored -> stored.withNumbers(ids).afterRebuild(hashes).nextGeneration());
		if (!numbersOf(rebuilt, ids).equals(numbers)) {
			Logger.error("Numbers of role rules were changed by another cluster node during the rebuild of the"
				+ " security storage, it is rebuilt at the next startup.", StorageAccessManager.class);
			RoleRuleNumbers inconsistent = RoleRuleNumbers.update(pool, stored -> stored.inconsistent().nextGeneration());
			requireRebuild(inconsistent);
			return false;
		}
		setLoadedRules(numbered.withGeneration(rebuilt.getGeneration()));
		dirty = false;
		return true;
	}

	/**
	 * Replaces the loaded rules with the given ones and updates the entries of the security
	 * storage for the role rules whose definition differs from the one the entries were computed
	 * with.
	 *
	 * <p>
	 * Must be called while synchronized on {@link #_loadLock}.
	 * </p>
	 *
	 * @return Whether the storage is consistent with the given rules or is rebuilt completely.
	 */
	private boolean synchronizeStorage(LoadedRules rules) {
		if (!(securityStorage instanceof ElementSecurityStorage storage) || !securityStorage.isAutoUpdate()
			|| securityStorage.isRebuilding()) {
			// Entries of rules are not stored, or the storage is rebuilt completely.
			setLoadedRules(rules);
			return true;
		}
		try {
			RoleRuleNumbers stored = RoleRuleNumbers.read(ConnectionPoolRegistry.getDefaultConnectionPool());
			LoadedRules numbered = numbered(rules, stored);
			if (!stored.isStorageConsistent()) {
				requireRebuild(stored);
				setLoadedRules(numbered.withGeneration(stored.getGeneration()));
				return false;
			}
			if (createSyncPlan(storage, numbered, stored.withNumbers(numbered.getRulesById().keySet())).isEmpty()) {
				// The rules produce the stored entries: No commit is required to replace them.
				setLoadedRules(numbered.withGeneration(stored.getGeneration()));
				return true;
			}

			KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
			RuleSynchronization synchronization = new RuleSynchronization(storage, rules);
			Transaction tx = kb.beginTransaction(I18NConstants.ROLE_RULES_UPDATED);
			try {
				CommitHandler committer = (CommitHandler) kb;
				// Must be registered before the synchronization, which writes through it.
				storage.begin(committer);
				committer.addCommittable(synchronization);
				tx.commit();
			} finally {
				tx.rollback();
			}
			return synchronization.getResult();
		} catch (StorageException | RuntimeException ex) {
			Logger.error("Unable to update the security storage for changed role rules.", ex,
				StorageAccessManager.class);
		}
		// The rules are used nevertheless. The rules belong to no generation, so that the next
		// commit brings the storage in line with them.
		setLoadedRules(rules.withGeneration(LoadedRules.NO_GENERATION));
		return false;
	}

	/**
	 * The given rules with the numbers of the given stored state.
	 */
	private static LoadedRules numbered(LoadedRules rules, RoleRuleNumbers stored) {
		Set<String> ids = rules.getRulesById().keySet();
		return rules.withNumbers(numbersOf(stored.withNumbers(ids), ids), LoadedRules.NO_GENERATION);
	}

	/**
	 * Makes the rules evaluated in the running commit the rules the security storage was last
	 * updated with.
	 *
	 * <p>
	 * Called in each commit before its changes of the storage are computed. If the generation of
	 * the storage differs from the generation of the loaded rules, the storage was updated by
	 * another cluster node, or this node has loaded rules that are not yet brought in line with the
	 * storage: The rules are loaded again and the storage is brought in line with them, see
	 * {@link #synchronizeInCommit(ElementSecurityStorage, CommitHandler, LoadedRules, boolean)}.
	 * The rules are loaded in the commit, so that a {@link RoleRuleContributor} sees the changes of
	 * the running transaction. If the commit fails, the rules loaded before are restored.
	 * </p>
	 *
	 * <p>
	 * Must be called while synchronized on {@link #_ruleLock} within the commit.
	 * </p>
	 */
	private void catchUp(CommitHandler committer) {
		if (!(securityStorage instanceof ElementSecurityStorage storage) || securityStorage.isRebuilding()) {
			return;
		}
		PooledConnection connection = committer.createCommitContext().getConnection();
		try {
			long generation = RoleRuleNumbers.readGeneration(connection);
			LoadedRules loaded = getLoadedRules();
			if (generation == loaded.getGeneration()) {
				return;
			}
			RoleRuleNumbers stored = RoleRuleNumbers.read(connection);
			LoadedRules rules = collectRoleRules(loaded.getSecurityParents(),
				ids -> numbersOf(stored.withNumbers(ids), ids));
			if (rules == null) {
				Logger.error("Unable to load the role rules of generation " + generation
					+ ", the rules loaded before are used.", StorageAccessManager.class);
				return;
			}
			// Only if this node had loaded a generation, another node has stored a newer one.
			boolean foreign = loaded.getGeneration() != LoadedRules.NO_GENERATION;
			synchronizeInCommit(storage, committer, rules, foreign);
			LoadedRules installed = getLoadedRules();
			if (installed != loaded) {
				committer.addCommittable(new RestoreOnRollback(loaded, installed));
			}
		} catch (SQLException | StorageException ex) {
			throw new IllegalStateException("Unable to update the security storage for changed role rules.", ex);
		}
	}

	/**
	 * Replaces the loaded rules with the given ones and brings the security storage in line with
	 * them, within the running commit.
	 *
	 * <p>
	 * The commit holds the commit serialization of the {@link KnowledgeBase}: The revision number
	 * is allocated, which serializes the commits of all cluster nodes, and the cache is up to date
	 * with all earlier revisions. Therefore, the stored state read through the connection of the
	 * commit is the state of all earlier commits, and no other commit changes the storage until
	 * this commit is complete. A commit before this one computes its changes of the storage with the
	 * rules of the former generation, a commit after it with the rules of the new generation.
	 * </p>
	 *
	 * <p>
	 * If the stored hashes name the definitions of the given rules, only the loaded rules are
	 * replaced. Otherwise, the entries of the changed rules are computed again in this commit and
	 * the storage gets a new generation.
	 * </p>
	 *
	 * <p>
	 * Must be called while synchronized on {@link #_ruleLock} within the commit.
	 * </p>
	 *
	 * @param foreign
	 *        Whether the generation of the storage was stored by another cluster node after this
	 *        node had loaded the rules of the former generation. A difference of the rules then
	 *        means that the nodes run different rule definitions, which is reported.
	 * @return Whether the storage is consistent with the rules.
	 */
	private boolean synchronizeInCommit(ElementSecurityStorage storage, CommitHandler committer, LoadedRules rules,
			boolean foreign) throws SQLException, StorageException {
		PooledConnection connection = committer.createCommitContext().getConnection();
		for (int attempt = 0; attempt < MAX_SYNCHRONIZE_ATTEMPTS; attempt++) {
			RoleRuleNumbers stored = RoleRuleNumbers.read(connection);
			LoadedRules numbered = numbered(rules, stored);
			if (!stored.isStorageConsistent()) {
				requireRebuild(stored);
				setLoadedRules(numbered.withGeneration(stored.getGeneration()));
				return false;
			}
			RoleRuleNumbers allocated = stored.withNumbers(numbered.getRulesById().keySet());
			SyncPlan plan = createSyncPlan(storage, numbered, allocated);
			if (plan.isEmpty()) {
				setLoadedRules(numbered.withGeneration(stored.getGeneration()));
				return true;
			}
			RoleRuleNumbers updated = plan._updated.nextGeneration();
			if (!updated.store(connection)) {
				// Changed concurrently by a complete rebuild of the storage.
				continue;
			}
			if (foreign) {
				Logger.warn("The role rules of this node differ from the role rules of generation "
					+ stored.getGeneration() + " of the security storage, which another cluster node stored."
					+ " The entries of " + plan.describe() + " are computed with the rules of this node.",
					StorageAccessManager.class);
			}
			setLoadedRules(numbered.withGeneration(updated.getGeneration()));
			Logger.info("Updating security storage for " + plan.describe() + ".", StorageAccessManager.class);
			storage.begin(committer);
			setInvalidObjects(Collections.emptySet(), new HashMap<>(), plan._recompute);
			try {
				storage.updateRules(plan._recompute, plan._deleteNumbers);
			} finally {
				removeInvalidObjects();
			}
			return true;
		}
		throw new IllegalStateException("Unable to store the numbers of the role rules: They are changed"
			+ " concurrently.");
	}

	/**
	 * Determines the changes of the security storage required to make it consistent with the given
	 * rules.
	 *
	 * @param storage
	 *        The security storage.
	 * @param rules
	 *        The rules the storage is made consistent with, numbered according to the given
	 *        state.
	 * @param stored
	 *        The numbers and definitions of the entries in the storage, with a number for each of
	 *        the given rules.
	 */
	private SyncPlan createSyncPlan(ElementSecurityStorage storage, LoadedRules rules, RoleRuleNumbers stored)
			throws StorageException {
		Map<String, String> hashes = new HashMap<>();
		Set<RoleProvider> recompute = new HashSet<>();
		Set<BoundRole> changedRoles = new HashSet<>();
		for (RoleProvider rule : rules.getRulesById().values()) {
			RoleRuleNumbers.Entry entry = stored.getEntry(rule.getId());
			String hash = definitionHash(rules, rule);
			if (!hash.equals(entry.hash())) {
				recompute.add(rule);
				changedRoles.add(rule.getRole());
			}
		}

		List<String> removed = new ArrayList<>();
		Set<Integer> deleteNumbers = new HashSet<>();
		for (Map.Entry<String, RoleRuleNumbers.Entry> entry : stored.getEntries().entrySet()) {
			if (rules.getRulesById().containsKey(entry.getKey())) {
				continue;
			}
			removed.add(entry.getKey());
			Integer number = Integer.valueOf(entry.getValue().number());
			deleteNumbers.add(number);
			changedRoles.addAll(storage.getRoles(new Object[] { null, null, null, number }));
		}
		if (recompute.isEmpty() && removed.isEmpty()) {
			return SyncPlan.NONE;
		}

		// Inheritance rules derive their role from the roles granted by the changed rules.
		Deque<BoundRole> todo = new ArrayDeque<>(changedRoles);
		while (!todo.isEmpty()) {
			BoundRole role = todo.removeFirst();
			for (RoleProvider dependent : rules.getRulesById().values()) {
				if (dependent.getType() != Type.inheritance || !role.equals(dependent.getSourceRole())) {
					continue;
				}
				if (recompute.add(dependent)) {
					todo.addLast(dependent.getRole());
				}
			}
		}
		for (RoleProvider rule : recompute) {
			hashes.put(rule.getId(), definitionHash(rules, rule));
			deleteNumbers.add(rules.getNumber(rule.getId()));
		}
		return new SyncPlan(recompute, deleteNumbers, removed, stored.withChanges(hashes, removed));
	}

	/**
	 * Hash identifying the entries the given rule produces in the security storage.
	 */
	private static String definitionHash(LoadedRules rules, RoleProvider rule) {
		String hash = rules.getDefinitionHash(rule.getId());
		return rules.getAnalysis().isStored(rule) ? hash : hash + NOT_STORED_SUFFIX;
	}

	/**
	 * The changes of the security storage that make it consistent with a set of rules.
	 *
	 * @see StorageAccessManager#createSyncPlan(ElementSecurityStorage, LoadedRules, RoleRuleNumbers)
	 */
	private static final class SyncPlan {

		/**
		 * The storage is consistent with the rules.
		 */
		static final SyncPlan NONE =
			new SyncPlan(Collections.emptySet(), Collections.emptySet(), Collections.emptyList(), null);

		final Set<RoleProvider> _recompute;

		final Set<Integer> _deleteNumbers;

		final List<String> _removed;

		final RoleRuleNumbers _updated;

		SyncPlan(Set<RoleProvider> recompute, Set<Integer> deleteNumbers, List<String> removed,
				RoleRuleNumbers updated) {
			_recompute = recompute;
			_deleteNumbers = deleteNumbers;
			_removed = removed;
			_updated = updated;
		}

		/**
		 * Whether the storage needs no change.
		 */
		boolean isEmpty() {
			return this == NONE;
		}

		/**
		 * Description of the changed rules for the log.
		 */
		String describe() {
			List<String> changed = new ArrayList<>();
			for (RoleProvider rule : _recompute) {
				changed.add(rule.getId());
			}
			Collections.sort(changed);
			return "the changed role rules " + changed + " and the removed role rules " + _removed;
		}

	}

	/**
	 * Replaces the loaded rules and updates the entries of the security storage within a commit of
	 * the {@link KnowledgeBase}.
	 *
	 * <p>
	 * The work is done in {@link #prepare(CommitContext)}, which runs within the commit
	 * serialization of the {@link KnowledgeBase}, see
	 * {@link StorageAccessManager#synchronizeInCommit(ElementSecurityStorage, CommitHandler, LoadedRules, boolean)}.
	 * </p>
	 */
	private final class RuleSynchronization implements Committable {

		private final ElementSecurityStorage _storage;

		private final LoadedRules _rules;

		private boolean _result;

		private LoadedRules _previous;

		private LoadedRules _installed;

		RuleSynchronization(ElementSecurityStorage storage, LoadedRules rules) {
			_storage = storage;
			_rules = rules;
		}

		/**
		 * Whether the storage is consistent with the rules after the commit.
		 */
		boolean getResult() {
			return _result;
		}

		@Override
		public boolean prepare(CommitContext context) {
			synchronized (_ruleLock) {
				_previous = getLoadedRules();
				try {
					_result = synchronizeInCommit(_storage, (CommitHandler) PersistencyLayer.getKnowledgeBase(),
						_rules, false);
					_installed = getLoadedRules();
					return true;
				} catch (SQLException | StorageException | RuntimeException ex) {
					Logger.error("Unable to update the security storage for changed role rules.", ex,
						StorageAccessManager.class);
					return false;
				}
			}
		}

		@Override
		public boolean prepareDelete(CommitContext context) {
			return true;
		}

		@Override
		public boolean commit(CommitContext context) {
			return true;
		}

		@Override
		public boolean rollback(CommitContext context) {
			if (_installed != null) {
				replaceLoadedRules(_installed, _previous);
			}
			return true;
		}

	}

	/**
	 * Restores the rules loaded before a commit replaced them, if the commit fails.
	 */
	private final class RestoreOnRollback implements Committable {

		private final LoadedRules _previous;

		private final LoadedRules _installed;

		RestoreOnRollback(LoadedRules previous, LoadedRules installed) {
			_previous = previous;
			_installed = installed;
		}

		@Override
		public boolean prepare(CommitContext context) {
			return true;
		}

		@Override
		public boolean prepareDelete(CommitContext context) {
			return true;
		}

		@Override
		public boolean commit(CommitContext context) {
			return true;
		}

		@Override
		public boolean rollback(CommitContext context) {
			replaceLoadedRules(_installed, _previous);
			return true;
		}

	}

    /**
     * Waits until rebuilding of security storage is complete.
     */
    private void waitForRebuilding() {
        while (securityStorage.isRebuilding()) {
            try {
            	Logger.info("Waiting for rebuilding security storage.", StorageAccessManager.class);
                Thread.sleep(1000);
            }
            catch (InterruptedException ex) {
                // ignore
            }
        }
    }

	@Override
	public void handleSecurityUpdate(TLObjectChangeSet change, CommitHandler aHandler) {
        // Don't do anything if SecurityStorage is disabled
        if (!securityStorage.isAutoUpdate()) {
            return;
        }
        if (securityStorage.isRebuilding()) {
			if (_rebuildStrategy == RebuildStrategy.BLOCK && !ThreadContext.isAdmin()) {
                waitForRebuilding();
            }
            else {
                Logger.warn("A data change is about to be commited while security storage is rebuilding. Security could be inconsistent.", StorageAccessManager.class);
            }
        }
        super.handleSecurityUpdate(change, aHandler);
		doHandleSecurityUpdate(change, aHandler);
    }

    /**
     * Hook for subclasses to update the access manager in case of a security change.
     */
	protected void doHandleSecurityUpdate(TLObjectChangeSet change, CommitHandler aHandler) {
		synchronized (_ruleLock) {
			catchUp(aHandler);
			securityUpdateManager.handleSecurityUpdate(change, aHandler);
		}
	}


	@Override
	protected boolean useRoleMemo() {
		return super.useRoleMemo() && !securityStorage.isRebuilding();
	}

	@Override
	protected Set<Group> computeGroups(Wrapper wrapper, BoundRole role) {
		BoundObject object = (BoundObject) wrapper;
		if (!wrapper.tValid()) {
			// A deleted object: no rule applies, the storage is asked as for every current object.
			try {
				return new HashSet<>(securityStorage.getGroups(object, role));
			} catch (StorageException ex) {
				Logger.error("Unable to get groups from security storage.", ex, this);
				return new HashSet<>();
			}
		}
		boolean historic = RuleHistory.isHistoric(wrapper);
		Wrapper current = historic ? WrapperHistoryUtils.getCurrent(wrapper) : wrapper;
		if (securityStorage.isRebuilding() || !securityStorage.isAutoUpdate()
			|| (current != null && isInvalid((BoundObject) current, role))) {
			// Do not use rebuild strategy here!
			return super.computeGroups(wrapper, role);
		}
		RuleAnalysis analysis = getRuleAnalysis();
		try {
			if (!historic) {
				Set<Group> result = new HashSet<>(securityStorage.getGroups(object, role));
				if (wrapper.tType() instanceof TLClass type && analysis.hasNotStoredRule(type)) {
					addRuleGroups(result, wrapper, role, rule -> !analysis.isStored(rule));
				}
				return result;
			}
			// A historic version: The storage holds the roles of the current object. Of these, only
			// the entries of direct assignments and of rules evaluated on the current data hold for
			// the version, too.
			Set<Group> result = new HashSet<>();
			if (current != null) {
				addStoredGroupsOfIdentity(result, (BoundObject) current, role);
			}
			addRuleGroups(result, wrapper, role, rule -> !isStoredForEachVersion(rule));
			return result;
		} catch (StorageException ex) {
			Logger.error("Unable to get groups from security storage. Executing manually...", ex, this);
			return super.computeGroups(wrapper, role);
		}
	}

	/**
	 * Whether the entries the given rule produces in the storage for a current object hold for each
	 * version of the object.
	 */
	private boolean isStoredForEachVersion(RoleRule rule) {
		return rule.getHistory().getMode() == HistoryMode.CURRENT && getRuleAnalysis().isStored(rule);
	}

	private void addStoredGroupsOfIdentity(Set<Group> result, BoundObject current, BoundRole role)
			throws StorageException {
		if (!(role instanceof BoundedRole storedRole)) {
			return;
		}
		Set<Group> groups = storedRolesOfIdentity(current.getID()).get(storedRole.tIdLocal());
		if (groups != null) {
			result.addAll(groups);
		}
	}

	/**
	 * The groups by the identifier of the role they hold on each version of the object with the
	 * given identifier according to the storage: through a direct assignment, or through a rule
	 * that is evaluated on the current data.
	 *
	 * <p>
	 * All roles of an object are requested at once and kept for the current interaction.
	 * </p>
	 */
	private Map<TLID, Set<Group>> storedRolesOfIdentity(TLID id) throws StorageException {
		Map<TLID, Map<TLID, Set<Group>>> memo = versionRolesMemo();
		if (memo == null) {
			return loadStoredRoles(Collections.singletonList(id)).get(id);
		}
		Map<TLID, Set<Group>> roles = memo.get(id);
		if (roles == null) {
			roles = loadStoredRoles(Collections.singletonList(id)).get(id);
			memo.put(id, roles);
		}
		return roles;
	}

	private Map<TLID, Map<TLID, Set<Group>>> versionRolesMemo() {
		return useRoleMemo() ? VERSION_ROLES_MEMO.current(PersistencyLayer.getKnowledgeBase()) : null;
	}

	/**
	 * Requests {@link #storedRolesOfIdentity(TLID)} for all given identifiers at once.
	 *
	 * @return An entry for each of the given identifiers.
	 */
	private Map<TLID, Map<TLID, Set<Group>>> loadStoredRoles(Collection<TLID> ids) throws StorageException {
		Map<TLID, Map<TLID, Set<Group>>> result = new HashMap<>();
		for (TLID id : ids) {
			result.put(id, new HashMap<>());
		}
		for (StorageEntry entry : securityStorage.getEntries(null, ids, null)) {
			if (!entry.isDirectAssignment()) {
				RoleProvider reason = getRulefromPersitancyId(Integer.valueOf(entry.reason()));
				if (!(reason instanceof RoleRule rule) || !isStoredForEachVersion(rule)) {
					continue;
				}
			}
			Group group = Group.getInstance(entry.group());
			Map<TLID, Set<Group>> roles = result.get(entry.businessObject());
			if (group != null && roles != null) {
				roles.computeIfAbsent(entry.role(), role -> new HashSet<>()).add(group);
			}
		}
		return result;
	}

	/**
	 * Loads what is needed to check the historic versions among the given objects, before the
	 * objects are checked one by one: the values the rules navigate first, and the stored roles.
	 * The same is done for the historic versions among their role parents.
	 *
	 * <p>
	 * The number of requests to the database then depends on the depth of the chains of role
	 * parents, not on the number of objects.
	 * </p>
	 */
	private void prefetchVersions(PreloadContext preload, Collection<? extends BoundObject> objects) {
		if (objects.size() < 2) {
			return;
		}
		Map<TLID, Map<TLID, Set<Group>>> memo = securityStorage.isAutoUpdate() ? versionRolesMemo() : null;
		Set<BoundObject> seen = new HashSet<>();
		Collection<? extends BoundObject> level = objects;
		while (!level.isEmpty()) {
			List<BoundObject> versions = new ArrayList<>();
			for (BoundObject object : level) {
				if (seen.add(object) && object.tValid() && RuleHistory.isHistoric(object)) {
					versions.add(object);
				}
			}
			if (versions.isEmpty()) {
				break;
			}
			preloadRuleNavigation(preload, versions, false);
			if (memo != null) {
				Set<TLID> ids = new HashSet<>();
				for (BoundObject version : versions) {
					if (!memo.containsKey(version.getID())) {
						ids.add(version.getID());
					}
				}
				try {
					if (!ids.isEmpty()) {
						memo.putAll(loadStoredRoles(ids));
					}
				} catch (StorageException ex) {
					// The roles are requested again when the objects are checked.
					Logger.warn("Unable to get roles of historic versions from security storage.", ex, this);
					memo = null;
				}
			}
			List<BoundObject> parents = new ArrayList<>();
			for (BoundObject version : versions) {
				parents.addAll(version.getSecurityParents());
			}
			level = parents;
		}
	}

	private boolean isInvalid(BoundObject object, BoundRole role) {
		InvalidRoles invalidRoles = _invalidRoles;
		return invalidRoles != null && invalidRoles.contains(object, role);
	}

	/**
	 * Return the person specific role computation.
	 * 
	 * <p>
	 * The computation for the current person is kept for the current interaction, until the next commit.
	 * For another person, or while the current thread has uncommitted changes, the method returns a new
	 * computation.
	 * </p>
	 * 
	 * @param person
	 *        Person to get the computation for, must not be <code>null</code>.
	 * 
	 * @return The requested computation, never <code>null</code>.
	 */
	private RoleComputation getRoleComputation(Person person) {
		TLContext tlContext = TLContext.getContext();
		if (tlContext != null && Utils.equals(tlContext.getCurrentPersonWrapper(), person)) {
			Map<Person, RoleComputation> memo = PERSON_ROLE_MEMO.current(PersistencyLayer.getKnowledgeBase());
			if (memo != null) {
				return memo.computeIfAbsent(person, newPerson -> createRoleComputation(newPerson, true));
			}
		}
		return createRoleComputation(person, false);
	}

	/**
	 * Creates a new {@link RoleComputation} for the given person.
	 * 
	 * @param person
	 *        The person to create the computation for, must not be <code>null</code>.
	 * @param forCache
	 *        whether the returned computation is cached and reused.
	 * 
	 * @return The new computation, never <code>null</code>.
	 * 
	 * @see #getRoleComputation(Person)
	 */
	protected RoleComputation createRoleComputation(Person person, boolean forCache) {
		if (forCache && usePersonRoleCache) {
			return new PersonRoleCache(person, this);
		} else {
			return new SimpleRoleComputation(person, this);
		}
	}

	/**
	 * Key of an answer of {@link StorageAccessManager#internalHasRoleOnAnyObject(Person, Collection)}.
	 *
	 * @param person
	 *        The identifier of the person asked for.
	 * @param roleIDs
	 *        The identifiers of the roles asked for.
	 */
	private record RolesOfPerson(ObjectKey person, Set<TLID> roleIDs) {
		// Pure value.
	}

}
