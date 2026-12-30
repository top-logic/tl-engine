/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.stream.Collectors;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.DebugHelper;
import com.top_logic.basic.Logger;
import com.top_logic.basic.TLID;
import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.col.MapUtil;
import com.top_logic.basic.col.map.MultiMaps;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.StopWatch;
import com.top_logic.element.boundsec.manager.ElementAccessManager;
import com.top_logic.element.boundsec.manager.rule.RoleProvider;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.BranchParam;
import com.top_logic.knowledge.search.RangeParam;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.service.BasicTypes;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.StorageException;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.Group;

/**
 * The {@link SecurityStorage} stores the security permissions respecting rules.
 *
 * @author <a href="mailto:CBR@top-logic.com">CBR</a>
 */
public class ElementSecurityStorage extends SecurityStorage {

	/** Number of objects whose entries are compared at once, when a rule is computed for all objects. */
	private static final int REBUILD_BLOCK_SIZE = 1000;

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link ElementSecurityStorage}.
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
	public ElementSecurityStorage(InstantiationContext context, Config config) {
		super(context, config);
    }

	@Override
	public void startUp(AccessManager accessManager) {
		if (!(accessManager instanceof ElementAccessManager)) {
			throw new IllegalArgumentException(
				"Cannot get instance of ElementAccessManager. Configured AccessManager must be instanceof ElementAccessManager.");
		}
		super.startUp(accessManager);
	}

	@Override
	protected ElementAccessManager getAccessManager() {
		return (ElementAccessManager) super.getAccessManager();
	}

    /**
	 * Updates the database entries based on rules by reevaluating affected rules for affected
	 * business objects.
	 *
	 * This is a optimized version. It only commits changes to the security storage, i.e. removes
	 * only entries which will not be added again and adds only entries that are not already in the
	 * storage. Entries of the updated rules and objects whose group no longer exists are removed, too.
	 *
	 * @param aChangesInformation
	 *        A {@link Map} of {@link RoleProvider} -> {@link Collection} of {@link Wrapper}
	 *        containing all rules and business objects affected by a change
	 * @throws StorageException
	 *         if some error occurs while requesting the database
	 */
    @Override
	public void internalUpdateSecurity(Object aChangesInformation) throws StorageException {
        if (!(aChangesInformation instanceof Map)) {
            throw new IllegalArgumentException("aChangesInformation must be instanceof Map.");
        }
        Map<RoleProvider,Collection<BoundObject>> theChangedMap = (Map<RoleProvider,Collection<BoundObject>>) aChangesInformation;
		ElementAccessManager theAM = getAccessManager();
        // vector for insert parameters - group, object, role, rule
		Object[] theVector = new Object[] { null, null, null, null };

        // Reevaluate rules in second step:
        int            iCount       = 0;
		List<Object[]> batchRemoves = new ArrayList<>();
		List<Object[]> batchInserts = new ArrayList<>();
		Map<Object, Object> sharedIds = new HashMap<>();

		// Cache mode has no real effect when using incremental updates
		theAM.beginCacheMode();
        try {
            // Iterator <RoleRule>
            long startTime = System.currentTimeMillis();
            for (RoleProvider theRule : theChangedMap.keySet()) {
				if (!theAM.getRuleAnalysis().isStored(theRule)) {
					// The rule is evaluated whenever access is checked.
					continue;
				}
            	long startRule = System.currentTimeMillis();
            	long existingTime = 0;
            	long newTime      = 0;
                Collection<BoundObject> theBusinessObjects = theChangedMap.get(theRule);
				Integer theRuleId = theAM.getPersitancyId(theRule);
				assert theRuleId != null : "Rule " + theRule + " has no ID in the persistency layer.";

                theVector[0] = null;
                theVector[1] = null;
                theVector[2] = roleId(theRule);
                theVector[3] = theRuleId;
                
                Map<BoundObject, Collection<Wrapper>> someToAdd    = new HashMap<>();
                Map<BoundObject, Collection<Wrapper>> someToRemove = new HashMap<>();
                
                long compEA = System.currentTimeMillis();
				Map<TLID, List<Group>> someExisting;
				Map<TLID, Set<TLID>> unresolvedGroups = new HashMap<>();
                try {
					someExisting =
						this.executor.getGroupsByObject(theVector, CollectionUtil.toList(theBusinessObjects),
							(object, group) -> MultiMaps.add(unresolvedGroups, object, group));
                }
                catch (SQLException e) {
                    throw new StorageException("Error while requesting the database.", e);
                }
				Set<TLID> deletedGroups = deletedGroups(
					unresolvedGroups.values().stream().flatMap(Set::stream).collect(Collectors.toSet()));
                long compEB = System.currentTimeMillis();
                existingTime = compEB - compEA;
                // Iterator <Business Object>
                for (BoundObject theBusinessObject : theBusinessObjects) {
					TLID theBOId = theBusinessObject.getID();
					theVector[1] = theBOId.toStorageValue();

                    if (theVector[1] == null) {
                        // the object has no id, so security can be cleaned.
                        // this is not a security problem because the referenced object is no longer valid,
                        // so no false roles will be available.
                        //
                        // This may result in garbage in the security storage.
                        continue;
                    }

                    theVector[0] = null;

					Collection<Group> theExistingGroups = CollectionUtil.toCollection(someExisting.get(theBOId));
                    Collection<Group> theNewGroups      = theRule.getGroups(theBusinessObject);

                    Collection<Wrapper> theGroupsToAdd    = new HashSet<>(theNewGroups);
                    Collection<Wrapper> theGroupsToRemove = new HashSet<>(theExistingGroups);

                    theGroupsToAdd   .removeAll(theExistingGroups);
                    theGroupsToRemove.removeAll(theNewGroups);
                    
                    someToAdd   .put(theBusinessObject, theGroupsToAdd);
                    someToRemove.put(theBusinessObject, theGroupsToRemove);

                }
                for (BoundObject theBusinessObject : theBusinessObjects) {
					theVector[1] = securityId(theBusinessObject);

                    if (theVector[1] == null) {
                        // the object has no id, so security can be cleaned.
                        // this is not a security problem because the referenced object is no longer valid,
                        // so no false roles will be available.
                        //
                        // This may result in garbage in the security storage.
                        continue;
                    }

                    theVector[0] = null;
                    
                    for (Wrapper theGroup : someToRemove.get(theBusinessObject)) {
						theVector[0] = securityId(((BoundObject) theGroup));
                        try {
							batchInsert(theVector, batchRemoves, sharedIds);
                            iCount++;
                        }
                        catch (IllegalArgumentException e) {
                            Logger.warn("An element is null - something is wrong in this world.", e, ElementSecurityStorage.class);
                        }
                    }
                    

					for (TLID group : unresolvedGroups.getOrDefault(theBusinessObject.getID(), Collections.emptySet())) {
						if (deletedGroups.contains(group)) {
							theVector[0] = storageValue(group);
							batchInsert(theVector, batchRemoves, sharedIds);
							iCount++;
						}
					}

                	for (Wrapper theGroup : someToAdd.get(theBusinessObject)) {
						theVector[0] = securityId(((BoundObject) theGroup));
                        try {
							batchInsert(theVector, batchInserts, sharedIds);
                            iCount++;
                        }
                        catch (IllegalArgumentException e) {
                            Logger.warn("An element is null - something is wrong in this world.", e, ElementSecurityStorage.class);
                        }
                    }
                }
				flushDeleteAndInsert(batchRemoves, batchInserts, sharedIds);
            }

            multiDeleteAndInsert(batchRemoves, batchInserts);
			sharedIds = null; // release memory

			int numberBatches = iCount;
			Logger
				.debug(
					() -> "ElementSecurityStorage: Reevaluate rules in second step with " + numberBatches
							+ " inserts : " + DebugHelper.getTime(System.currentTimeMillis() - startTime),
					ElementSecurityStorage.class);
        }
        finally {
            theAM.endCacheMode();
        }
	}

	/**
	 * Those of the given groups that do not exist.
	 *
	 * <p>
	 * Must only be called while the security storage is updated in a commit: Commits run one after the
	 * other, and a commit starts by updating its view on the data to the last revision. Therefore, a
	 * group that is not found was neither committed before nor created in the current transaction. A
	 * group existing in another branch only is not found by its identifier, but exists.
	 * </p>
	 *
	 * <p>
	 * A group deleted in the current transaction is not reported: its entries are removed by
	 * {@link #removeObjects(Map)}.
	 * </p>
	 *
	 * @param groupIds
	 *        The identifiers of the groups to check.
	 */
	static Set<TLID> deletedGroups(Set<TLID> groupIds) {
		Set<TLID> result = new HashSet<>(groupIds);
		result.removeIf(id -> Group.getInstance(id) != null);
		if (result.isEmpty()) {
			return result;
		}
		DBKnowledgeBase kb = (DBKnowledgeBase) PersistencyLayer.getKnowledgeBase();
		for (List<TLID> chunk : CollectionUtil
			.toIterable(CollectionUtil.chunk(kb.getChunkSize(), List.copyOf(result).iterator()))) {
			for (KnowledgeObject group : kb.search(
				queryUnresolved(BranchParam.all, RangeParam.complete, NO_QUERY_PARAMETERS,
					filter(
						allOf(Group.OBJECT_NAME),
						inLiteralSet(attribute(BasicTypes.ITEM_TYPE_NAME, BasicTypes.IDENTIFIER_ATTRIBUTE_NAME),
							chunk)),
					NO_ORDER))) {
				result.remove(group.tId().getObjectName());
			}
		}
		return result;
	}

	/**
	 * Computes the given rules for all objects they apply to, and writes the differences to the
	 * stored entries.
	 *
	 * <p>
	 * The objects are processed in blocks. The changes are made in the transaction passed to
	 * {@link #begin(com.top_logic.knowledge.service.CommitHandler)} before.
	 * </p>
	 *
	 * @param rules
	 *        The rules to compute.
	 * @param maxObjects
	 *        The maximum number of objects to report for a rule, see {@link RuleChanges#objects()}.
	 * @return The changes of the entries for each of the given rules.
	 * @throws StorageException
	 *         If accessing the database fails.
	 */
	public Map<RoleProvider, RuleChanges> rebuildRules(Collection<? extends RoleProvider> rules, int maxObjects)
			throws StorageException {
		ElementAccessManager accessManager = getAccessManager();
		Map<RoleProvider, ChangeCollector> changes = new HashMap<>();
		for (RoleProvider rule : rules) {
			changes.put(rule, new ChangeCollector(maxObjects));
		}

		accessManager.beginCacheMode();
		try {
			for (Entry<TLClass, Collection<RoleProvider>> entry : rulesByType(rules).entrySet()) {
				List<RoleProvider> storedRules =
					entry.getValue().stream().filter(accessManager.getRuleAnalysis()::isStored).toList();
				if (storedRules.isEmpty()) {
					// The rules are evaluated whenever access is checked.
					continue;
				}
				try (CloseableIterator<TLObject> objects =
					AttributeOperations.allDirectInstances(entry.getKey(), true, TLObject.class)) {
					Map<TLID, BoundObject> block = new HashMap<>();
					while (objects.hasNext()) {
						TLObject object = objects.next();
						block.put(KBUtils.getWrappedObjectName(object), (BoundObject) object);
						if (block.size() >= REBUILD_BLOCK_SIZE || !objects.hasNext()) {
							rebuildBlock(storedRules, block, changes);
							block.clear();
						}
					}
				}
			}
		} finally {
			accessManager.endCacheMode();
		}

		Map<RoleProvider, RuleChanges> result = new HashMap<>();
		changes.forEach((rule, collector) -> result.put(rule, collector.toChanges()));
		return result;
	}

	private void rebuildBlock(List<RoleProvider> rules, Map<TLID, BoundObject> block,
			Map<RoleProvider, ChangeCollector> changes) throws StorageException {
		List<Object[]> removes = new ArrayList<>();
		List<Object[]> inserts = new ArrayList<>();
		for (RoleProvider rule : rules) {
			int reason = getAccessManager().getPersitancyId(rule).intValue();
			TLID role = rule.getRole().getID();

			Set<StorageEntry> stored = new HashSet<>(getEntriesOfReason(reason, block.keySet()));
			Set<StorageEntry> computed = new HashSet<>();
			for (Entry<TLID, BoundObject> entry : block.entrySet()) {
				for (Group group : rule.getGroups(entry.getValue())) {
					computed.add(new StorageEntry(group.getID(), entry.getKey(), role, reason));
				}
			}

			Set<TLID> changedObjects = new HashSet<>();
			addDifference(removes, changedObjects, stored, computed);
			addDifference(inserts, changedObjects, computed, stored);
			changes.get(rule).add(block, changedObjects);
		}
		multiDeleteAndInsert(removes, inserts);
	}

	/**
	 * Adds the vectors of the entries that are not contained in <code>others</code>, and the objects
	 * of these entries.
	 */
	private static void addDifference(List<Object[]> vectors, Set<TLID> changedObjects, Set<StorageEntry> entries,
			Set<StorageEntry> others) {
		for (StorageEntry entry : entries) {
			if (!others.contains(entry)) {
				vectors.add(new Object[] { storageValue(entry.group()), storageValue(entry.businessObject()),
					storageValue(entry.role()), Integer.valueOf(entry.reason()) });
				changedObjects.add(entry.businessObject());
			}
		}
	}

	/**
	 * The changes of the entries of a rule that was computed for all objects it applies to.
	 *
	 * @param objects
	 *        The objects on which the entries of the rule changed: The rule grants its role to
	 *        further groups, or to some group no longer. <code>null</code>, if there are more objects
	 *        than requested.
	 * @param changed
	 *        The number of objects on which the entries of the rule changed.
	 * @param instances
	 *        The number of objects the rule was computed for.
	 *
	 * @see ElementSecurityStorage#rebuildRules(Collection, int)
	 */
	public record RuleChanges(Set<BoundObject> objects, int changed, int instances) {
		// Pure data.
	}

	/**
	 * Builder of {@link RuleChanges}.
	 */
	private static final class ChangeCollector {

		private final int _maxObjects;

		private Set<BoundObject> _objects = new HashSet<>();

		private int _changed;

		private int _instances;

		ChangeCollector(int maxObjects) {
			_maxObjects = maxObjects;
		}

		void add(Map<TLID, BoundObject> block, Set<TLID> changedObjects) {
			_instances += block.size();
			_changed += changedObjects.size();
			if (_changed > _maxObjects) {
				_objects = null;
			} else {
				for (TLID id : changedObjects) {
					_objects.add(block.get(id));
				}
			}
		}

		RuleChanges toChanges() {
			return new RuleChanges(_objects, _changed, _instances);
		}

	}

	/**
	 * Recomputes the entries of the given rules and deletes the entries stored under the given
	 * numbers.
	 *
	 * <p>
	 * The entries of all other rules are not touched. The entries of a recomputed rule are stored
	 * under its {@link ElementAccessManager#getPersitancyId(RoleProvider) number}, whose old
	 * entries must be deleted, too. The changes are made in the transaction passed to
	 * {@link #begin(com.top_logic.knowledge.service.CommitHandler)} before.
	 * </p>
	 *
	 * @param recompute
	 *        The rules whose entries are computed for all objects they apply to.
	 * @param deleteNumbers
	 *        The rule numbers whose entries are deleted before the rules are computed.
	 * @throws StorageException
	 *         If accessing the database fails.
	 */
	public void updateRules(Collection<? extends RoleProvider> recompute, Collection<Integer> deleteNumbers)
			throws StorageException {
		ElementAccessManager accessManager = getAccessManager();
		try {
			if (!deleteNumbers.isEmpty()) {
				int removedEntries = executor.removeReasons(deleteNumbers.iterator());
				Logger.debug(() -> "Removed " + removedEntries + " entries of changed and removed rules.",
					ElementSecurityStorage.class);
			}
		} catch (SQLException ex) {
			throw new StorageException("Unable to delete the entries of changed role rules.", ex);
		}
		if (!recompute.isEmpty()) {
			accessManager.beginCacheMode();
			try {
				computeRoles(recompute, true);
			} finally {
				accessManager.endCacheMode();
			}
		}
	}

	/**
	 * Executes all pending deletions and insertions and clears the given buffers.
	 * 
	 * @param batchRemoves
	 *        Entries to remove from the storage.
	 * @param batchInserts
	 *        Entries to insert into the storage.
	 * @param sharedIds
	 *        Cache of shared identifiers for the entries, see
	 *        {@link #batchInsert(Object[], List, Map)}.
	 */
	protected void flushDeleteAndInsert(List<Object[]> batchRemoves, List<Object[]> batchInserts, Map<?, ?> sharedIds) throws StorageException {
        multiDeleteAndInsert(batchRemoves, batchInserts);
        batchRemoves.clear();
        batchInserts.clear();
		sharedIds.clear();
    }

    /**
	 * Prepares an entry to get inserted to the database. Instead of inserting it directly, it is
	 * added only to the given {@code batchInserts} list. Call {@link #multiInsert(List)} to insert
	 * all entries which were prepared by this method before. See {@link #insert(Object[])} for
	 * parameter details.
	 * 
	 * @param aVector
	 *        the parameter array, must be of length 4.
	 * @param batchInserts
	 *        result list for entries to insert after computation is finished
	 * @param sharedIds
	 *        map to share stings for batch inserts to reduce memory usage
	 */
	protected void batchInsert(Object[] aVector, List<Object[]> batchInserts, Map<Object, Object> sharedIds) {
        if (aVector == null || aVector.length != 4 || aVector[0] == null || aVector[1] == null || aVector[2] == null || aVector[3] == null) {
            throw new IllegalArgumentException("Illegal Arguments: aVector must be of length 4 and no parameter must be null.");
        }
        // cloning is required because the given vector is reused by calling methods
		Object[] clone = new Object[aVector.length];
        for (int i = 0; i < aVector.length; i++) {
			clone[i] = MapUtil.shareObject(sharedIds, aVector[i]);
        }
        batchInserts.add(clone);
    }



    /**
     * Creates the database entries based on rules.
     *
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
    @Override
    protected void doComputeRoles() throws StorageException {
		ElementAccessManager theAM = getAccessManager();
        super.doComputeRoles();

		theAM.beginCacheMode();
        try {
            Logger.info("Computing rules...", ElementSecurityStorage.class);
			StopWatch sw = StopWatch.createStartedWatch();
            computeMERuleBasedRoles();
			Logger.info("Computing of rules completed in " + sw + ".", ElementSecurityStorage.class);
        }
        finally {
			theAM.endCacheMode();
        }
    }



    /**
	 * Creates the database entries based on {@link TLClass} rules.
	 *
	 * @throws StorageException
	 *         if some error occurs while requesting the database
	 */
    protected void computeMERuleBasedRoles() throws StorageException {
		Logger.info("Computing ME rules...", ElementSecurityStorage.class);
		StopWatch sw = StopWatch.createStartedWatch();

		RoleComputationResult counter =
			internalComputeMERuleBasedRoles(getAccessManager().getResolvedMERules(), false);

		Logger.info("Done in " + sw + ". Executed " + counter.executions() + " ME based rules (business objects: "
				+ counter.objects() + ", rules: " + counter.rules() + "). Computed entries: " + counter.entries() + ".",
			ElementSecurityStorage.class);
	}

	/**
	 * Creates the database entries for the given rules.
	 *
	 * @throws StorageException
	 *         if some error occurs while requesting the database
	 */
	protected void computeRoles(Collection<? extends RoleProvider> rules, boolean inTransaction)
			throws StorageException {
		internalComputeMERuleBasedRoles(rulesByType(rules), inTransaction);
	}

	/**
	 * The given rules by the types of the objects they apply to.
	 */
	private Map<TLClass, Collection<RoleProvider>> rulesByType(Collection<? extends RoleProvider> rules) {
		Map<TLClass, Collection<RoleProvider>> allRules = getAccessManager().getResolvedMERules();
		Map<TLClass, Collection<RoleProvider>> filtered = new HashMap<>();
		for (Entry<TLClass, Collection<RoleProvider>> e : allRules.entrySet()) {
			HashSet<RoleProvider> rulesForType = new HashSet<>(e.getValue());
			rulesForType.retainAll(rules);
			if (!rulesForType.isEmpty()) {
				filtered.put(e.getKey(), rulesForType);
			}
		}

		return filtered;
	}

	/**
	 * Creates the database entries for the given types.
	 * 
	 * @param rulesByType
	 *        Mapping from the type to the rules for which roles must be computed.
	 * @param inTransaction
	 *        Whether the uncommitted changes has to be considered.
	 */
	protected RoleComputationResult internalComputeMERuleBasedRoles(Map<TLClass, Collection<RoleProvider>> rulesByType,
			boolean inTransaction) throws StorageException {
        int counterBOs = 0, counterRules = 0, counterExecs = 0, counterEntries = 0;

		List<Object[]> batchInserts = new ArrayList<>();
		Map<Object, Object> sharedIds = new HashMap<>();

        // Vector for insert parameters - group, object, role, rule
		Object[] theVector = new Object[] { null, null, null, null };
		ElementAccessManager am = getAccessManager();

		Iterator<TLClass> itME = rulesByType.keySet().iterator();
        while (itME.hasNext()) {
			TLClass theME = itME.next();
			Collection<RoleProvider> theRules = rulesByType.get(theME);
            counterRules += theRules.size();

			try (CloseableIterator<TLObject> objects =
				AttributeOperations.allDirectInstances(theME, inTransaction, TLObject.class)) {
				while (objects.hasNext()) {
					TLObject theBusinessObject = objects.next();
					theVector[1] = objectId(theBusinessObject);
					counterBOs++;

					Iterator<RoleProvider> itRule = theRules.iterator();
					while (itRule.hasNext()) {
						RoleProvider theRule = itRule.next();
						if (!am.getRuleAnalysis().isStored(theRule)) {
							// The rule is evaluated whenever access is checked.
							continue;
						}
					    theVector[2] = roleId(theRule);
						theVector[3] = am.getPersitancyId(theRule);
						Collection<Group> theGroups = theRule.getGroups((BoundObject) theBusinessObject);
					    counterExecs++;

						Iterator<Group> itGroup = theGroups.iterator();
					    while (itGroup.hasNext()) {
							Group theGroup = itGroup.next();
							theVector[0] = securityId(theGroup);
					        try {
								batchInsert(theVector, batchInserts, sharedIds);
					            counterEntries++;
					        }
					        catch (IllegalArgumentException e) {
					            Logger.warn("An element is null - something is wrong in this world.", e, ElementSecurityStorage.class);
					        }
					    }
					}
                }
            }
        }
		multiInsert(batchInserts);

		return new RoleComputationResult(counterBOs, counterRules, counterExecs, counterEntries);
	}

	private static record RoleComputationResult(int objects, int rules, int executions, int entries) {
	}

	private Object roleId(RoleProvider theRule) {
		return securityId(theRule.getRole());
	}

}
