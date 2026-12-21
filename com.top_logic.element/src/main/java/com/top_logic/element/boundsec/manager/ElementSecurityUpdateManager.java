/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.DebugHelper;
import com.top_logic.basic.Logger;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.InstanceDefault;
import com.top_logic.basic.util.Computation;
import com.top_logic.element.boundsec.ElementSecurityStorage;
import com.top_logic.element.boundsec.ElementSecurityStorage.RuleChanges;
import com.top_logic.element.boundsec.manager.rule.BaseObjects;
import com.top_logic.element.boundsec.manager.rule.RoleProvider;
import com.top_logic.element.boundsec.manager.rule.RoleProvider.Type;
import com.top_logic.element.boundsec.manager.rule.RoleRule;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.StorageException;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.cs.TLObjectChange;
import com.top_logic.model.cs.TLObjectChangeSet;
import com.top_logic.model.cs.TLObjectCreation;
import com.top_logic.model.cs.TLObjectDeletion;
import com.top_logic.model.cs.TLObjectUpdate;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * Algorithm updating the {@link SecurityStorage} when business objects change.
 * 
 * @see #startUp(ElementAccessManager, SecurityStorage) Must be called with the {@link AccessManager}
 *      and {@link SecurityStorage} before the {@link ElementSecurityUpdateManager} is used.
 * 
 * @author <a href="mailto:tsa@top-logic.com">tsa</a>
 */
public class ElementSecurityUpdateManager implements ConfiguredInstance<ElementSecurityUpdateManager.Config> {

	/**
	 * {@link TypedConfiguration} interface for the {@link ElementSecurityUpdateManager}.
	 */
	public interface Config extends PolymorphicConfiguration<ElementSecurityUpdateManager> {

		/** Property name of {@link #getLogHandler()}. */
		String LOG_HANDLER = "log-handler";

		/**
		 * The {@link LogHandler} is used to log security updates.
		 * 
		 * @see ElementSecurityUpdateManager#getLogHandler()
		 */
		@Name(LOG_HANDLER)
		@InstanceFormat
		@InstanceDefault(NullLogHandler.class)
		LogHandler getLogHandler();

	}

	/** Saves the security storage instance. */
	protected SecurityStorage securityStorage;

    /** Saves the element access manager instance. */
	protected ElementAccessManager accessManager;

	/**
	 * Maximum number of objects whose changed role is passed on to the dependent inheritance rules
	 * object by object, when a rule was computed for all objects.
	 *
	 * <p>
	 * If the role changed on more objects, the dependent rules are computed for all objects, too. This
	 * limits the memory required for the changed objects and the time to determine the dependent
	 * objects of each of them.
	 * </p>
	 *
	 * @see #MAX_CHANGED_SHARE
	 */
	public static final int MAX_CHANGED_OBJECTS = 10000;

	/**
	 * Maximum share of changed objects among all objects a rule was computed for, up to which the
	 * changed role is passed on to the dependent inheritance rules object by object.
	 *
	 * @see #MAX_CHANGED_OBJECTS
	 */
	public static final double MAX_CHANGED_SHARE = 0.1;

	/**
	 * Maximum number of rounds of an update, and maximum length of a chain of objects passing on a
	 * role, for which the dependent objects are determined one by one.
	 *
	 * <p>
	 * Beyond that limit, the remaining dependent rules are computed for all objects.
	 * </p>
	 */
	private static final int MAX_DEPTH = 50;

	private int _maxChangedObjects = MAX_CHANGED_OBJECTS;

	private double _maxChangedShare = MAX_CHANGED_SHARE;

	private final LogHandler _logHandler;

	private final Config _config;

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link ElementSecurityUpdateManager}.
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
	public ElementSecurityUpdateManager(InstantiationContext context, Config config) {
		_config = config;
		_logHandler = getLogHandler(context, config);
	}

	private LogHandler getLogHandler(InstantiationContext context, Config config) {
		LogHandler logHandler = config.getLogHandler();
		if (logHandler == null) {
			String message = "LogHandler is not allowed to be null. Use " + NullLogHandler.class.getSimpleName()
				+ " to disable logging.";
			context.error(message, new NullPointerException(message));
		}
		return logHandler;
	}

	/**
	 * Has to be called before this class is used.
	 * <p>
	 * Every caller has to call {@link #shutDown()}, too.
	 * </p>
	 * 
	 * @param accessManager
	 *        The {@link ElementAccessManager} which uses this {@link ElementSecurityUpdateManager}
	 * @param securityStorage
	 *        The {@link SecurityStorage} which is used together with this
	 *        {@link ElementSecurityUpdateManager}
	 */
	public void startUp(ElementAccessManager accessManager, SecurityStorage securityStorage) {
		this.accessManager = accessManager;
		this.securityStorage = securityStorage;
	}

	/**
	 * Has to be called when this instance is no longer used.
	 * 
	 * @see #startUp(ElementAccessManager, SecurityStorage)
	 */
	public void shutDown() {
		// Hook for shutdown code, for potential subclasses and to keep the symmetry with "startUp".
	}

	@Override
	public Config getConfig() {
		return _config;
	}

	/**
	 * @see Config#getLogHandler()
	 * 
	 * @return Never null.
	 */
	public LogHandler getLogHandler() {
		return _logHandler;
	}

	/**
	 * Replaces {@link #MAX_CHANGED_OBJECTS} and {@link #MAX_CHANGED_SHARE}, so that a test can reach the
	 * limits with few objects.
	 */
	public synchronized void setChangeLimits(int maxObjects, double maxShare) {
		_maxChangedObjects = maxObjects;
		_maxChangedShare = maxShare;
	}

	/**
	 * Updates the security storage for the changes of the given change set.
	 * 
	 * @param change
	 *        The changes that were made in a commit.
	 * @param aHandler
	 *        The commit handler to use for updating the security storage.
	 */
	public synchronized void handleSecurityUpdate(TLObjectChangeSet change, CommitHandler aHandler) {

		KnowledgeBase kb = change.kb();
		List<TLObjectCreation> creations = change.creations();
		List<TLObjectDeletion> deletions = change.deletions();
		List<TLObjectUpdate> updates = change.updates();
		if (creations.isEmpty() && deletions.isEmpty() && updates.isEmpty()) {
			return;
		}
		
		Map<TLID, KnowledgeItem> someRemoved = deletions.stream().map(TLObjectDeletion::object)
			.collect(Collectors.toMap(object -> object.tIdLocal(), object -> object.tHandle()));

		// Reset temporary
		Map<RoleProvider, Set<BoundObject>> rulesToObjectsMap = new HashMap<>();
		Map<RoleProvider, Set<BoundObject>> rulesToDeletedObjectsMap = new HashMap<>();

		/* Map holding new role assignments. The value for a {@link BoundedRole} are the objects for
		 * which a new {@link BoundedRole#ROLE_ASSIGNMENT_TYPE role assignment} is created. */
		Map<BoundRole, Set<Object>> newRoleAssignments = new HashMap<>();
		/* Map holding deleted role assignments. The value for a {@link BoundedRole} are the objects
		 * for which a {@link BoundedRole#ROLE_ASSIGNMENT_TYPE role assignment} was deleted. */
		Map<BoundRole, Set<Object>> deletedRoleAssignments = new HashMap<>();
		/* Collection of all objects for which a {@link BoundedRole#ROLE_ASSIGNMENT_TYPE role
		 * assignment} was created or deleted. */
		Set<BoundObject> invalidObjects = new HashSet<>();
		/* All {@link RoleProvider} for which no invalid objects could be determined. The security
		 * storage for these rules must be rebuild. */
		Set<RoleProvider> invalidRules = new HashSet<>();

		securityStorage.begin(aHandler);
		
		Map<TLObject, Map<TLStructuredTypePart, Supplier<?>>> added = new HashMap<>();
		Set<TLObject> addedDirectRoles = new HashSet<>();
		Map<TLObject, Map<TLStructuredTypePart, Supplier<?>>> removed = new HashMap<>();
		Set<TLObject> removedDirectRoles = new HashSet<>();
		if (!creations.isEmpty()) {
			handleCreationAndDeletion(creations, added, addedDirectRoles);
		}
		if (!deletions.isEmpty()) {
			kb.withoutModifications(() -> {
				handleCreationAndDeletion(deletions, removed, removedDirectRoles);
				return null;
			});
		}
		if (!updates.isEmpty()) {
			/* The oldValues and newValues of an TLObjectUpdate may not contain the same parts. */
			HashSet<TLStructuredTypePart> processedParts = new HashSet<>();

			for (TLObjectUpdate update : updates) {
				TLObject updatedObject = update.object();
				TLStructuredType objType = updatedObject.tType();
				if (BoundedRole.ROLE_ASSIGNMENT_TYPE.equals(TLModelUtil.qualifiedName(objType))) {
					/* For simplicity: Role assignment is added to remove and to add. */
					removedDirectRoles.add(updatedObject);
					addedDirectRoles.add(updatedObject);
				} else {
					processedParts.clear();
					Map<TLStructuredTypePart, Object> newValues = update.newValues();
					for (Entry<TLStructuredTypePart, Object> oldPartValue : update.oldValues().entrySet()) {
						TLStructuredTypePart part = oldPartValue.getKey();
						Object oldValue = oldPartValue.getValue();
						Object newValue = newValues.get(part);
						if (part instanceof TLReference reference) {
							/* Check whether the change is actually an collection add or collection
							 * remove. */
							if (newValue == null) {
								if (!newValues.containsKey(reference)) {
									// no new value. Maybe part deleted?
									put(removed, updatedObject, reference, () -> oldValue);
								} else {
									put(removed, updatedObject, reference, () -> oldValue);
								}
							} else {
								if (oldValue == null) {
									put(added, updatedObject, reference, () -> newValue);
								} else if (oldValue instanceof Collection oldColValue) {
									if (newValue instanceof Collection newColValue) {
										/* Both differences are computed between sets: AbstractSet.removeAll()
										 * iterates over the set and calls contains() on its argument whenever
										 * the set is not larger than the argument, which scans a list argument
										 * once per element (JDK-6394757). With a reference holding tens of
										 * thousands of elements, appending one would make the commit take
										 * seconds. */
										Set<Object> oldSet = new HashSet<>(oldColValue);
										Set<Object> newSet = new HashSet<>(newColValue);
										Set<Object> addedValues = new HashSet<>(newSet);
										addedValues.removeAll(oldSet);
										if (!addedValues.isEmpty()) {
											put(added, updatedObject, reference, () -> addedValues);
										}
										Set<Object> removedValues = new HashSet<>(oldSet);
										removedValues.removeAll(newSet);
										if (!removedValues.isEmpty()) {
											put(removed, updatedObject, reference, () -> removedValues);
										}
									} else {
										/* Strange situation: multiplicity of attribute changed in
										 * this commit. */
										put(removed, updatedObject, reference, () -> oldValue);
										put(added, updatedObject, reference, () -> newValue);
									}
								} else {
									put(removed, updatedObject, reference, () -> oldValue);
									put(added, updatedObject, reference, () -> newValue);
								}
							}
						} else {
							put(removed, updatedObject, part, () -> oldValue);
							put(added, updatedObject, part, () -> newValue);
						}
						processedParts.add(part);
					}
					for (Entry<TLStructuredTypePart, Object> partValue : newValues.entrySet()) {
						TLStructuredTypePart part = partValue.getKey();
						if (processedParts.contains(part)) {
							// new value for part already processed.
							continue;
						}
						// register as change
						Object newValue = partValue.getValue();
						put(added, updatedObject, part, () -> newValue);
					}
				}
			}

		}
		for (TLObject addedDirectRole : addedDirectRoles) {
			handleRoleAssignment(addedDirectRole, newRoleAssignments, invalidObjects, true);
		}
		for (Entry<TLObject, Map<TLStructuredTypePart, Supplier<?>>> e : added.entrySet()) {
			TLObject object = e.getKey();
			e.getValue().entrySet()
				.forEach(entry -> handleReference(object, entry.getKey(), entry.getValue(),
					rulesToObjectsMap, invalidRules, true));
		}
		kb.withoutModifications(() -> {
			for (TLObject removedDirectRole : removedDirectRoles) {
				handleRoleAssignment(removedDirectRole, deletedRoleAssignments, invalidObjects, false);
			}
			for (Entry<TLObject, Map<TLStructuredTypePart, Supplier<?>>> e : removed.entrySet()) {
				TLObject object = e.getKey();
				e.getValue().entrySet()
					.forEach(entry -> handleReference(object, entry.getKey(), entry.getValue(),
						rulesToDeletedObjectsMap, invalidRules, false));
			}
			return null;
		});

		handleInheritance(kb, someRemoved.values(), newRoleAssignments, deletedRoleAssignments, rulesToObjectsMap,
			rulesToDeletedObjectsMap, invalidRules);
		handleNewObjects(creations, rulesToObjectsMap, invalidRules);

		getLogHandler().logSecurityUpdate(change, rulesToObjectsMap, invalidObjects);

		updateSecurityStorage(someRemoved, invalidObjects, rulesToObjectsMap, invalidRules);
	}

	/**
	 * Handles both {@link TLObjectCreation} and {@link TLObjectDeletion}. In this case all
	 * attributes are treated as changed.
	 * 
	 * @param changes
	 *        Collection of creations or deletions.
	 * @param changedParts
	 *        Map to store values for the created or deleted object
	 * @param directRoles
	 *        Collection to store element in the case when the created or deleted object is a direct
	 *        role assignment.
	 */
	private void handleCreationAndDeletion(List<? extends TLObjectChange> changes,
			Map<TLObject, Map<TLStructuredTypePart, Supplier<?>>> changedParts, Set<TLObject> directRoles) {
		for (TLObjectChange change : changes) {
			TLObject changedObject = change.object();
			TLStructuredType objType = changedObject.tType();
			if (BoundedRole.ROLE_ASSIGNMENT_TYPE.equals(TLModelUtil.qualifiedName(objType))) {
				directRoles.add(changedObject);
			} else {
				objType.getAllParts().stream()
					/* Changes on derived attributes are not reported, therefore it is not possible
					 * to define RoleRules with derived attributes. Therefore it is not necessary to
					 * check derived attributes in creations and deletions. */
					.filter(Predicate.not(TLStructuredTypePart::isDerived))
					.forEach(part -> {
						put(changedParts, changedObject, part, () -> changedObject.tValue(part));
					});
			}
		}
	}

		private static void put(Map<TLObject, Map<TLStructuredTypePart, Supplier<?>>> map, TLObject object, TLStructuredTypePart ref,
			Supplier<?> value) {
		map.computeIfAbsent(object, unused -> new HashMap<>()).put(ref, value);
	}

	/**
	 * Consider all rules for the concrete type: It is not enough to consider only the rules for all
	 * attributes of the type, because there may be inheritance rules which inherit a role without
	 * attribute; e.g. inherit a role from a root object to all instances of a certain type.
	 */
	private void handleNewObjects(List<TLObjectCreation> creations,
			Map<RoleProvider, Set<BoundObject>> rulesToObjectsMap, Set<RoleProvider> invalidRules) {
		Map<TLClass, Collection<RoleProvider>> meRules = accessManager.getResolvedMERules();

		for (TLObjectCreation creation : creations) {
			TLObject createdObject = creation.object();
			TLStructuredType objType = createdObject.tType();
			if (BoundedRole.ROLE_ASSIGNMENT_TYPE.equals(TLModelUtil.qualifiedName(objType))) {
				continue;
			} else {
				Collection<RoleProvider> rulesForType = meRules.getOrDefault(objType, Collections.emptyList());
				for (RoleProvider rule : rulesForType) {
					if (invalidRules.contains(rule)) {
						// Rule is completely rebuild.
						continue;
					}
					if (!rule.matches((BoundObject) createdObject)) {
						// object is inadequate for the rule
						continue;
					}
					add(rulesToObjectsMap, rule, (BoundObject) createdObject);
				}
			}
		}
	}

	private void updateSecurityStorage(Map<TLID, KnowledgeItem> someRemoved, Set<BoundObject> invalidObjects,
			Map<RoleProvider, Set<BoundObject>> rulesToObjectsMap, Set<RoleProvider> invalidRules) {
		long start = System.currentTimeMillis();
		try {
			try { // remove security entries of removed objects
				securityStorage.removeObjects(someRemoved);
			} catch (StorageException ex) {
				Logger.error("Failed to remove security entries of removed objects.", ex, this);
			}

			try { // update security entries of changed objects
				updateInRounds(invalidObjects, rulesToObjectsMap, invalidRules);
			} catch (StorageException ex) {
				Logger.error("Failed to update security entries of changed objects.", ex, this);
			}
		} finally {
			long delta = System.currentTimeMillis() - start;
			if (delta > 3000) {
				Logger.warn("Incremental security update needed " + DebugHelper.getTime(delta),
					ElementSecurityUpdateManager.class);
			}
		}
	}

	/**
	 * Updates the entries of the affected objects and rules.
	 *
	 * <p>
	 * For a rule that must be computed for all objects, the objects on which its role changes are only
	 * known afterwards. The update therefore consists of rounds: Each round writes the entries of the
	 * affected objects and of the rules to compute completely. The objects on which the role of such a
	 * rule has changed determine the affected objects of the next round.
	 * </p>
	 *
	 * <p>
	 * While the entries of a round are computed, each stored role that may be outdated is marked as
	 * invalid and therefore computed instead of being read: the roles written in this round, and the
	 * roles of all rules that may depend on a rule computed completely in this round, since these are
	 * updated in a later round. Each round thus writes final entries, which depend neither on the order
	 * of the computation nor on entries written later. A rule is computed completely at most once.
	 * </p>
	 *
	 * @param changedAssignments
	 *        The objects on which a direct role assignment changed.
	 * @param affected
	 *        The objects affected by the change for each rule, including the objects affected through
	 *        inheritance rules. Is modified.
	 * @param invalidRules
	 *        The rules for which the affected objects are not known.
	 */
	private void updateInRounds(Set<BoundObject> changedAssignments, Map<RoleProvider, Set<BoundObject>> affected,
			Set<RoleProvider> invalidRules) throws StorageException {
		Set<RoleProvider> rebuilt = new HashSet<>();
		Set<RoleProvider> toRebuild = new HashSet<>(invalidRules);
		for (int round = 1; !affected.isEmpty() || !toRebuild.isEmpty(); round++) {
			Set<RoleProvider> possiblyOutdated = withDependentRules(toRebuild, rebuilt);
			if (round >= MAX_DEPTH && !toRebuild.isEmpty()) {
				Logger.warn("Security update needs more than " + MAX_DEPTH
					+ " rounds, all remaining dependent rules are computed completely: " + ids(possiblyOutdated),
					ElementSecurityUpdateManager.class);
				toRebuild = possiblyOutdated;
			}
			affected.keySet().removeAll(toRebuild);

			Map<RoleProvider, RuleChanges> changes =
				updateEntries(changedAssignments, affected, toRebuild, possiblyOutdated);
			if (toRebuild.isEmpty()) {
				break;
			}
			getLogHandler().logCompleteRules(round, toRebuild);
			rebuilt.addAll(toRebuild);

			// Rules already computed completely have their final entries.
			Set<RoleProvider> excluded = new HashSet<>(rebuilt);
			for (Entry<RoleProvider, RuleChanges> entry : changes.entrySet()) {
				if (isAboveLimit(entry.getValue())) {
					excluded.addAll(withDependentRules(Collections.singleton(entry.getKey()), rebuilt));
				}
			}
			affected = new HashMap<>();
			for (Entry<RoleProvider, RuleChanges> entry : changes.entrySet()) {
				if (!isAboveLimit(entry.getValue())) {
					addInheritedRules(affected, entry.getKey().getRole(), entry.getValue().objects(),
						Collections.emptySet(), excluded);
				}
			}
			addDependentObjects(affected, excluded);

			excluded.removeAll(rebuilt);
			toRebuild = excluded;
			changedAssignments = Collections.emptySet();
		}
	}

	private Map<RoleProvider, RuleChanges> updateEntries(Set<BoundObject> changedAssignments,
			Map<RoleProvider, Set<BoundObject>> affected, Set<RoleProvider> toRebuild,
			Set<RoleProvider> possiblyOutdated) throws StorageException {
		StorageAccessManager marks = accessManager instanceof StorageAccessManager sam ? sam : null;
		if (marks != null) {
			marks.setInvalidObjects(changedAssignments, mergeValuesByRole(affected), possiblyOutdated);
		}
		try {
			securityStorage.updateSecurity(affected);
			if (toRebuild.isEmpty() || !(securityStorage instanceof ElementSecurityStorage storage)
				|| !storage.isAutoUpdate()) {
				return Collections.emptyMap();
			}
			return storage.rebuildRules(toRebuild, _maxChangedObjects);
		} finally {
			if (marks != null) {
				marks.removeInvalidObjects();
			}
		}
	}

	private boolean isAboveLimit(RuleChanges changes) {
		return changes.changed() > _maxChangedObjects || changes.changed() > changes.instances() * _maxChangedShare;
	}

	/**
	 * The given rules and all inheritance rules that may pass on a role granted by one of them,
	 * directly or through other rules.
	 *
	 * @param excluded
	 *        Rules not to consider as dependent rules.
	 */
	private Set<RoleProvider> withDependentRules(Set<RoleProvider> rules, Set<RoleProvider> excluded) {
		Set<RoleProvider> result = new HashSet<>(rules);
		Deque<RoleProvider> todo = new ArrayDeque<>(rules);
		while (!todo.isEmpty()) {
			RoleProvider rule = todo.removeFirst();
			for (RoleProvider dependent : accessManager.getRulesWithSourceRole(rule.getRole(), Type.inheritance)) {
				if (!excluded.contains(dependent) && result.add(dependent)) {
					todo.addLast(dependent);
				}
			}
		}
		return result;
	}

	private static List<String> ids(Collection<RoleProvider> rules) {
		return rules.stream().map(RoleProvider::getId).sorted().toList();
	}

	private void handleReference(TLObject baseObject, TLStructuredTypePart part,
			Supplier<?> partValue, Map<RoleProvider, Set<BoundObject>> rulesToObjectsMap,
			Set<RoleProvider> invalidRules, boolean isAdded) {
		try {
			for (Iterator<RoleProvider> theIt = accessManager.getRules(part).iterator(); theIt.hasNext();) {
				RoleProvider theRule = theIt.next();
				if (invalidRules.contains(theRule)) {
					/* Rule must be completely recomputed. Remove potentially previously added
					 * elements. */
					rulesToObjectsMap.remove(theRule);
					continue;
				}
				if (!(theRule instanceof RoleRule)) {
					continue;
				}

				BaseObjects<Set<BoundObject>> baseObjects =
					ElementAccessHelper.navigateRoleRuleBackwards((RoleRule) theRule, baseObject, part, partValue);
				if (baseObjects.isAll()) {
					invalidRules.add(theRule);
				} else {
					Set<BoundObject> theBaseObjects = baseObjects.get();
					if (!CollectionUtil.isEmptyOrNull(theBaseObjects)) {
						addAll(rulesToObjectsMap, theRule, theBaseObjects);
					}
				}
			}
		} catch (Exception ex) {
			Logger.error("Failed to handle " + (isAdded ? "new" : "removed") + " reference value change.",
				ex, ElementSecurityUpdateManager.class);
		}

	}

	private void handleRoleAssignment(TLObject roleAssignment, Map<BoundRole, Set<Object>> roleAssignments,
			Set<BoundObject> invalidObjects, boolean isAdded) {
		BoundRole role =
			((KnowledgeItem) roleAssignment.tValueByName(BoundedRole.ATTRIBUTE_ROLE)).getWrapper();
		BoundObject businessObject =
			((KnowledgeItem) roleAssignment.tValueByName(BoundedRole.ATTRIBUTE_OBJECT))
				.getWrapper();

		add(roleAssignments, role, businessObject);
		invalidObjects.add(businessObject);

		// update security storage with direct haseRole associations
		try {
			if (isAdded) {
				securityStorage.insert(roleAssignment.tHandle());
			} else {
				securityStorage.remove(roleAssignment.tHandle());
			}
		} catch (StorageException ex) {
			Logger.warn("Could not update role assignment in security storage.", ex,
				ElementSecurityUpdateManager.class);
		}

	}

    /**
	 * This method handles inheritance.
	 */
	private void handleInheritance(KnowledgeBase kb, final Collection<KnowledgeItem> removed,
			Map<BoundRole, Set<Object>> newRoleAssignments,
			Map<BoundRole, Set<Object>> deletedRoleAssignments,
			Map<RoleProvider, Set<BoundObject>> rulesToObjectsMap,
			Map<RoleProvider, Set<BoundObject>> rulesToDeletedObjectsMap, Set<RoleProvider> invalidRules) {

		/* For each role we have a set of affected objects */
		for (Entry<BoundRole, Set<Object>> entry : newRoleAssignments.entrySet()) {
			addInheritedRules(rulesToObjectsMap, entry.getKey(), entry.getValue(), Collections.emptySet(),
				invalidRules);
		}

		kb.withoutModifications(new Computation<Void>() {

			@Override
			public Void run() {
				for (Entry<BoundRole, Set<Object>> entry : deletedRoleAssignments.entrySet()) {
					addInheritedRules(rulesToObjectsMap, entry.getKey(), entry.getValue(), removed, invalidRules);
				}
				for (Entry<RoleProvider, Set<BoundObject>> entry : rulesToDeletedObjectsMap.entrySet()) {
					addInheritedRules(rulesToObjectsMap, entry.getKey().getRole(), entry.getValue(), removed,
						invalidRules);
				}
				return null;
			}
		});

		addDependentObjects(rulesToObjectsMap, invalidRules);

		// Enhance output map with deleted objects.
		mergeMaps(rulesToDeletedObjectsMap, rulesToObjectsMap);

		rulesToObjectsMap.keySet().removeAll(invalidRules);
    }

	/**
	 * Adds the objects that inherit a role, directly or through other objects, from one of the affected
	 * objects.
	 *
	 * @param affected
	 *        The affected objects for each rule, whose role may have changed. The dependent objects are
	 *        added.
	 * @param invalidRules
	 *        The rules to compute for all objects. Rules for which the dependent objects can not be
	 *        determined are added. These rules are not contained in <code>affected</code> afterwards.
	 */
	private void addDependentObjects(Map<RoleProvider, Set<BoundObject>> affected, Set<RoleProvider> invalidRules) {
		Map<RoleProvider, Set<BoundObject>> added = new HashMap<>();
		mergeMaps(affected, added);
		for (int depth = 0; !added.isEmpty(); depth++) {
			if (depth >= MAX_DEPTH) {
				Logger.warn("Inheritance of roles is deeper than " + MAX_DEPTH
					+ " objects, the remaining rules are computed completely: " + ids(added.keySet()),
					ElementSecurityUpdateManager.class);
				invalidRules.addAll(added.keySet());
				break;
			}
			Map<RoleProvider, Set<BoundObject>> dependent = new HashMap<>();
			for (Entry<RoleProvider, Set<BoundObject>> entry : added.entrySet()) {
				addInheritedRules(dependent, entry.getKey().getRole(), entry.getValue(), Collections.emptySet(),
					invalidRules);
			}
			// Objects that are already known have been considered before.
			for (Entry<RoleProvider, Set<BoundObject>> entry : dependent.entrySet()) {
				entry.getValue().removeAll(affected.getOrDefault(entry.getKey(), Collections.emptySet()));
			}
			dependent.values().removeIf(Set::isEmpty);
			mergeMaps(dependent, affected);
			added = dependent;
		}
		affected.keySet().removeAll(invalidRules);
	}

	/**
	 * Finds for a {@link BoundedRole} the inheritance rules with that role as source rule, and
	 * computes the objects that must be evaluated on the inheritance rule when the objects inherits
	 * the rule from one of the given target objects.
	 * 
	 * @param out
	 *        Map to store {@link RoleProvider} together with the base objects. The rules must be
	 *        reevaluated on the base objects.
	 * @param role
	 *        The role which is assigned to <code>objects</code>.
	 * @param objects
	 *        The objects to which <code>role</code> is assigned.
	 * @param removed
	 *        All removed items. Only elements that are not contained in this collection must be
	 *        stored in <code>out</code>.
	 * @param invalidRules
	 *        Set of {@link RoleProvider} for which no base objects could be determined. A complete
	 *        rebuild for these rules must be performed.
	 */
	private void addInheritedRules(Map<RoleProvider, Set<BoundObject>> out, BoundRole role,
			Collection<?> objects, Collection<KnowledgeItem> removed, Set<RoleProvider> invalidRules) {

		/* We take all inheritance rules that declare the given role as source role. */
		for (RoleProvider inheritRule : accessManager.getRulesWithSourceRole(role, Type.inheritance)) {
			/* For each inheritance rule we determine the affected base objects starting from
			 * the objects affected by the given role assignment. All these objects are added to
			 * the new "rules to be considered" map. */
			if (invalidRules.contains(inheritRule)) {
				continue;
			}
			for (Object object : objects) {
				BaseObjects<Set<BoundObject>> baseObjectsObj = inheritRule.getBaseObjects(object);
				if (baseObjectsObj.isAll()) {
					invalidRules.add(inheritRule);
					// inherited rule is completely invalid
					break;
				}
				Set<BoundObject> baseObjects = baseObjectsObj.get();

				if (CollectionUtil.isEmptyOrNull(baseObjects)) {
					continue;
				}
				if (removed.isEmpty()) {
					addAll(out, inheritRule, baseObjects);
				} else {
					Iterator<BoundObject> iterator = baseObjects.iterator();
					BoundObject notDeleted = null;
					while (iterator.hasNext()) {
						BoundObject affectedObject = iterator.next();
						if (removed.contains(affectedObject.tHandle())) {
							// Skip elements that are deleted
							continue;
						}
						notDeleted = affectedObject;
						break;
					}
					if (notDeleted == null) {
						// all affected are also deleted
						continue;
					}
					Collection<BoundObject> inheritedRuleObjects = getOrCreateSet(out, inheritRule);
					inheritedRuleObjects.add(notDeleted);
					while (iterator.hasNext()) {
						BoundObject affectedObject = iterator.next();
						if (removed.contains(affectedObject.tHandle())) {
							// Skip elements that are deleted
							continue;
						}
						inheritedRuleObjects.add(affectedObject);
					}
				}
		    }
		}
		/* For rebuild roles no objects are stored in "out". These rules are handled explicit. */
		out.keySet().removeAll(invalidRules);
	}

	private void mergeMaps(
			Map<RoleProvider, Set<BoundObject>> source,
			Map<RoleProvider, Set<BoundObject>> into) {
		for (Map.Entry<RoleProvider, Set<BoundObject>> entry : source.entrySet()) {
			RoleProvider rule = entry.getKey();
			Set<BoundObject> objects = entry.getValue();
			if (!CollectionUtil.isEmptyOrNull(objects)) {
				addAll(into, rule, objects);
		    }
		}
	}

	private Map<BoundRole, Set<BoundObject>> mergeValuesByRole(Map<RoleProvider, Set<BoundObject>> rulesToObjectsMap) {
		Map<BoundRole, Set<BoundObject>> invalidObjectsByRole = new HashMap<>();

		for (Map.Entry<RoleProvider, Set<BoundObject>> entry : rulesToObjectsMap.entrySet()) {
			BoundRole theRole = entry.getKey().getRole();
			addAll(invalidObjectsByRole, theRole, entry.getValue());
		}

		return invalidObjectsByRole;
	}

	private static <U, V> void add(Map<U, Set<V>> map, U key, V value) {
		getOrCreateSet(map, key).add(value);
	}

	private static <U, V> void addAll(Map<U, Set<V>> map, U key, Collection<? extends V> values) {
		getOrCreateSet(map, key).addAll(values);
	}

	private static <U, V> Set<V> getOrCreateSet(Map<U, Set<V>> aMap, U aKey) {
		Set<V> theResult = aMap.get(aKey);
        if (theResult == null) {
            theResult = new HashSet<>();
            aMap.put(aKey, theResult);
        }
        return theResult;
    }

}
