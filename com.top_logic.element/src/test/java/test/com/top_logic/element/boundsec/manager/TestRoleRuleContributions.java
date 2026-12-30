/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.ReloadableManager;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.element.boundsec.manager.LoadedRulesAccess;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.element.boundsec.manager.RoleRuleContributor;
import com.top_logic.element.boundsec.manager.StorageAccessManager;
import com.top_logic.element.boundsec.manager.rule.PathElement;
import com.top_logic.element.boundsec.manager.rule.RoleProvider;
import com.top_logic.element.boundsec.manager.rule.RoleProvider.Type;
import com.top_logic.element.boundsec.manager.rule.RoleRule;
import com.top_logic.element.boundsec.manager.rule.config.RoleRuleConfig;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.security.SecurityStorage.StorageEntry;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.Committable;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.StorageException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.model.ModelService;

/**
 * Test for role rules of a {@link RoleRuleContributor} in the {@link StorageAccessManager}: the
 * security storage is updated for the rules that changed, the entries of the other rules are not
 * computed again, and the numbers of the rules stay stable.
 *
 * <p>
 * The rules are delivered by the {@link TestingRoleRuleContributor} configured in the test
 * application. Their paths consist of a {@link CountingGroupPath}, whose counters show which rules
 * were evaluated.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestRoleRuleContributions extends BasicTestCase {

	private static final String TYPE = "TestAccessParentAnyOf:Mixed";

	private static final String ROLE = "TestSecurityCoverage.Ghost";

	private static final String GROUP_A = "ruleContributionA";

	private static final String GROUP_B = "ruleContributionB";

	private static final String GROUP_C = "ruleContributionC";

	private static final String RULE_A = "contributedA";

	private static final String RULE_B = "contributedB";

	private static final String RULE_C = "contributedC";

	private static final String DERIVED_RULE = "contributedDerived";

	/** Name of {@link #_deletedRole}. */
	private static final String DELETED_ROLE = "TestRoleRuleContributions.deleted";

	/** Identifier of a rule configured for the test application. */
	private static final String CONFIGURED_RULE = "TestSecurityCoverage_covered";

	/** The role of {@link #CONFIGURED_RULE}. */
	private static final String CONFIGURED_ROLE = "TestSecurityCoverage.Reader";

	private final List<TLObject> _objects = new ArrayList<>();

	private final Map<String, Group> _groups = new HashMap<>();

	private BoundedRole _role;

	/** The role of the {@link #derivedRule()}. */
	private BoundedRole _derivedRole;

	/** Role that is deleted by the test. */
	private BoundedRole _deletedRole;

	/** An account in each of the {@link #_groups}, by the name of the group. */
	private final Map<String, Person> _members = new HashMap<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		inTransaction(() -> {
			_role = BoundedRole.getRoleByName(ROLE);
			assertNotNull(_role);
			for (String name : List.of(GROUP_A, GROUP_B, GROUP_C)) {
				_groups.put(name, Group.createGroup(name));
			}
			TLClass type = (TLClass) TLModelUtil.findType(TYPE);
			for (int n = 0; n < 2; n++) {
				_objects.add(ModelService.getInstance().getFactory().createObject(type));
			}
		});
		CountingGroupPath.resetCounters();
	}

	@Override
	protected void tearDown() throws Exception {
		TestingRoleRuleContributor.onNextRequest(null);
		TestingRoleRuleContributor.setRules(Collections.emptyList());
		inSystemContext(() -> assertTrue(accessManager().reloadRoleRules()));
		inTransaction(() -> {
			for (TLObject object : _objects) {
				object.tDelete();
			}
			for (Person member : _members.values()) {
				member.getRepresentativeGroup().tDelete();
				member.tDelete();
			}
			for (Group group : _groups.values()) {
				group.tDelete();
			}
			if (_deletedRole != null && _deletedRole.tValid()) {
				_deletedRole.tDelete();
			}
		});
		_members.clear();
		_objects.clear();
		_groups.clear();
		super.tearDown();
	}

	public void testChangesUpdateOnlyAffectedRules() {
		load(rule(RULE_A, GROUP_A, "a"), rule(RULE_B, GROUP_B, "b"));
		assertTrue(CountingGroupPath.count("a") > 0);
		assertTrue(CountingGroupPath.count("b") > 0);
		int numberA = number(RULE_A);
		int numberB = number(RULE_B);
		assertEntries(Map.of(numberA, GROUP_A, numberB, GROUP_B));

		// A rule is added: only the new rule is computed.
		CountingGroupPath.resetCounters();
		load(rule(RULE_A, GROUP_A, "a"), rule(RULE_B, GROUP_B, "b"), rule(RULE_C, GROUP_C, "c"));
		assertEquals("Unchanged rule computed again.", 0, CountingGroupPath.count("a"));
		assertEquals("Unchanged rule computed again.", 0, CountingGroupPath.count("b"));
		assertTrue("New rule not computed.", CountingGroupPath.count("c") > 0);
		assertEquals(numberA, number(RULE_A));
		assertEquals(numberB, number(RULE_B));
		int numberC = number(RULE_C);
		assertEntries(Map.of(numberA, GROUP_A, numberB, GROUP_B, numberC, GROUP_C));

		// The definition of a rule is changed: only the changed rule is computed.
		CountingGroupPath.resetCounters();
		load(rule(RULE_A, GROUP_A, "a"), rule(RULE_B, GROUP_C, "b2"), rule(RULE_C, GROUP_C, "c"));
		assertEquals("Unchanged rule computed again.", 0, CountingGroupPath.count("a"));
		assertEquals("Unchanged rule computed again.", 0, CountingGroupPath.count("c"));
		assertTrue("Changed rule not computed.", CountingGroupPath.count("b2") > 0);
		assertEquals("Number of a changed rule must not change.", numberB, number(RULE_B));
		assertEntries(Map.of(numberA, GROUP_A, numberB, GROUP_C, numberC, GROUP_C));

		// A rule is removed: its entries are deleted, the other rules keep their numbers.
		CountingGroupPath.resetCounters();
		load(rule(RULE_B, GROUP_C, "b2"), rule(RULE_C, GROUP_C, "c"));
		assertEquals("Unchanged rule computed again.", 0, CountingGroupPath.count("b2"));
		assertEquals("Unchanged rule computed again.", 0, CountingGroupPath.count("c"));
		assertNull(accessManager().getRulefromPersitancyId(numberA));
		assertEquals(numberB, number(RULE_B));
		assertEquals(numberC, number(RULE_C));
		assertEntries(Map.of(numberB, GROUP_C, numberC, GROUP_C));

		// Loading the same rules again computes nothing.
		CountingGroupPath.resetCounters();
		load(rule(RULE_B, GROUP_C, "b2"), rule(RULE_C, GROUP_C, "c"));
		assertEquals(0, CountingGroupPath.count("b2"));
		assertEquals(0, CountingGroupPath.count("c"));
		assertEquals(numberB, number(RULE_B));
		assertEquals(numberC, number(RULE_C));
	}

	public void testNumbersStableAcrossRebuild() {
		load(rule(RULE_A, GROUP_A, "a"), rule(RULE_B, GROUP_B, "b"));
		int numberA = number(RULE_A);
		int numberB = number(RULE_B);

		inSystemContext(() -> assertTrue(accessManager().reload()));
		assertEquals(numberA, number(RULE_A));
		assertEquals(numberB, number(RULE_B));
		assertEntries(Map.of(numberA, GROUP_A, numberB, GROUP_B));

		// The rebuild recorded the rules it computed.
		CountingGroupPath.resetCounters();
		load(rule(RULE_A, GROUP_A, "a"), rule(RULE_B, GROUP_B, "b"));
		assertEquals(0, CountingGroupPath.count("a"));
		assertEquals(0, CountingGroupPath.count("b"));
	}

	public void testContributedRuleIsEffective() {
		load(rule(RULE_A, GROUP_A, "a"));
		inSystemContext(() -> {
			for (TLObject object : _objects) {
				assertEquals(Set.of(_groups.get(GROUP_A)),
					new HashSet<>(accessManager().getGroups((BoundObject) object, _role)));
			}
		});
	}

	public void testRefreshRequest() throws Exception {
		TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_A, "a")));
		Future<Boolean> refresh = accessManager().refreshRoleRules();
		assertTrue(refresh.get(60, TimeUnit.SECONDS));
		assertTrue("Rule not computed after the refresh request.", CountingGroupPath.count("a") > 0);
		assertEntries(Map.of(number(RULE_A), GROUP_A));

		TestingRoleRuleContributor.setRules(Collections.emptyList());
		assertTrue(accessManager().refreshRoleRules().get(60, TimeUnit.SECONDS));
		assertEntries(Map.of());
	}

	/**
	 * The access manager is restarted while a refresh loads a changed rule: the restart waits for
	 * the refresh, which finishes with the services it has started with.
	 */
	public void testRestartWaitsForRunningRefresh() throws Exception {
		load(rule(RULE_A, GROUP_A, "a"));
		StorageAccessManager before = accessManager();
		TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_B, "a2")));

		assertStopWaitsForRefresh(before, () -> {
			ModuleUtil.INSTANCE.restart(AccessManager.Module.INSTANCE);
			return null;
		}, () -> assertSame("Access manager stopped during the refresh.", before, accessManager()));

		assertNotSame("Access manager not restarted.", before, accessManager());
		assertTrue("Changed rule not computed.", CountingGroupPath.count("a2") > 0);
		assertEntries(Map.of(number(RULE_A), GROUP_B));

		// The restarted access manager loads rules in the background, too.
		TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_C, "a3")));
		assertTrue(accessManager().refreshRoleRules().get(60, TimeUnit.SECONDS));
		assertEntries(Map.of(number(RULE_A), GROUP_C));
	}

	/**
	 * Stopping an access manager that is not the active service waits for its refresh, and does not
	 * affect the active one.
	 */
	public void testStopOfInactiveAccessManagerWaitsForRunningRefresh() throws Exception {
		load(rule(RULE_A, GROUP_A, "a"));
		StorageAccessManager active = accessManager();
		StorageAccessManager inactive = createInactive();
		inSystemContext(() -> LoadedRulesAccess.start(inactive));

		assertStopWaitsForRefresh(inactive, () -> {
			inSystemContext(() -> LoadedRulesAccess.stop(inactive));
			return null;
		}, () -> {
			// Nothing else to check.
		});

		assertSame(active, accessManager());
		assertTrue("Active access manager accepts no requests.",
			active.refreshRoleRules().get(60, TimeUnit.SECONDS));
	}

	/**
	 * While the access manager starts and has already read the rules, another thread changes a rule,
	 * commits and requests a refresh: the changed rule is loaded after the startup.
	 */
	public void testRefreshRequestedDuringStartup() throws Exception {
		assertLoadedAfterStartup(() -> {
			Future<Boolean> refresh = accessManager().refreshRoleRules();
			assertSame("Requests during the startup must share one load.", refresh,
				accessManager().refreshRoleRules());
			return refresh;
		});
	}

	/**
	 * Same as {@link #testRefreshRequestedDuringStartup()}, but another cluster node has loaded the
	 * changed rules.
	 */
	public void testLoadOfAnotherNodeDuringStartup() throws Exception {
		assertLoadedAfterStartup(LoadedRulesAccess::announceLoadOfAnotherNode);
	}

	private void assertLoadedAfterStartup(Callable<Future<Boolean>> request) throws Exception {
		load(rule(RULE_A, GROUP_A, "a"));
		StorageAccessManager before = accessManager();
		CountDownLatch loading = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		TestingRoleRuleContributor.onNextRequest(() -> {
			loading.countDown();
			try {
				release.await(60, TimeUnit.SECONDS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		});

		CollectingLogListener errors = new CollectingLogListener(Set.of(Level.ERROR, Level.FATAL), true);
		ExecutorService thread = Executors.newSingleThreadExecutor();
		try {
			Future<Void> restart = thread.submit(() -> {
				ModuleUtil.INSTANCE.restart(AccessManager.Module.INSTANCE);
				return null;
			});
			assertTrue("Startup does not load the rules.", loading.await(60, TimeUnit.SECONDS));
			assertNotSame(before, accessManager());

			TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_B, "a2")));
			createObject();
			Future<Boolean> refresh = request.call();
			assertFalse("Request completed during the startup.", refresh.isDone());

			release.countDown();
			restart.get(60, TimeUnit.SECONDS);
			assertTrue("Rules not loaded after the startup.", refresh.get(60, TimeUnit.SECONDS));
		} finally {
			release.countDown();
			thread.shutdown();
			errors.deactivate();
		}
		assertNoErrors(errors);
		assertTrue("Changed rule not computed.", CountingGroupPath.count("a2") > 0);
		assertEntries(Map.of(number(RULE_A), GROUP_B));
	}

	/**
	 * A refresh requested during a startup that fails is completed without loading the rules.
	 */
	public void testRefreshRequestedDuringFailingStartup() throws Exception {
		StorageAccessManager inactive = createInactive();
		List<Future<Boolean>> refreshes = new ArrayList<>();
		Error failure = new Error("Expected failure of the startup.");
		TestingRoleRuleContributor.onNextRequest(() -> {
			refreshes.add(inactive.refreshRoleRules());
			throw failure;
		});
		try {
			inSystemContext(() -> LoadedRulesAccess.start(inactive));
			fail("Startup must fail.");
		} catch (Error ex) {
			assertSame(failure, ex);
		}
		assertEquals(1, refreshes.size());
		assertNotLoaded(refreshes.get(0));
		assertNotLoaded(inactive.refreshRoleRules());
	}

	/**
	 * Creates an access manager that is not the active service.
	 */
	private static StorageAccessManager createInactive() {
		StorageAccessManager active = accessManager();
		try {
			return LoadedRulesAccess.createInactive();
		} finally {
			// Each access manager registers itself under the same name.
			ReloadableManager.getInstance().addReloadable(active);
		}
	}

	private static void assertNoErrors(CollectingLogListener errors) {
		assertEquals("Errors logged.", List.of(),
			errors.getLogEntries().stream().map(LogEntry::getMessage).toList());
	}

	/**
	 * Stops the given access manager while its refresh is loading the rules and checks that the
	 * stop waits for the refresh, which is neither interrupted nor fails.
	 *
	 * @param stop
	 *        Stops the given access manager.
	 * @param whileWaiting
	 *        Checks to run while the stop waits for the refresh.
	 */
	private static void assertStopWaitsForRefresh(StorageAccessManager accessManager, Callable<Void> stop,
			Runnable whileWaiting) throws Exception {
		CountDownLatch loading = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		AtomicBoolean released = new AtomicBoolean();
		TestingRoleRuleContributor.onNextRequest(() -> {
			loading.countDown();
			try {
				released.set(release.await(60, TimeUnit.SECONDS));
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		});

		CollectingLogListener errors = new CollectingLogListener(Set.of(Level.ERROR, Level.FATAL), true);
		ExecutorService thread = Executors.newSingleThreadExecutor();
		try {
			Future<Boolean> refresh = accessManager.refreshRoleRules();
			assertTrue("Refresh does not load the rules.", loading.await(60, TimeUnit.SECONDS));

			Future<Void> stopped = thread.submit(stop);
			try {
				stopped.get(2, TimeUnit.SECONDS);
				fail("The stop does not wait for the running refresh.");
			} catch (TimeoutException ex) {
				// Expected.
			}
			whileWaiting.run();
			assertNotLoaded(accessManager.refreshRoleRules());

			release.countDown();
			assertTrue("Refresh failed.", refresh.get(60, TimeUnit.SECONDS));
			assertTrue("Refresh interrupted.", released.get());
			stopped.get(60, TimeUnit.SECONDS);
			assertNotLoaded(accessManager.refreshRoleRules());
		} finally {
			release.countDown();
			thread.shutdown();
			errors.deactivate();
		}
		assertNoErrors(errors);
	}

	private static void assertNotLoaded(Future<Boolean> refresh) throws Exception {
		assertTrue("Request accepted by an access manager being stopped.", refresh.isDone());
		assertFalse("Reported as loaded.", refresh.get());
	}

	public void testDuplicateIdWithConfiguredRule() {
		RoleRuleConfig duplicate = rule(CONFIGURED_RULE, GROUP_A, "duplicate");
		setRole(duplicate, CONFIGURED_ROLE);
		TestingRoleRuleContributor.setRules(List.of(duplicate, rule(RULE_B, GROUP_B, "b")));

		boolean[] result = { true };
		inSystemContext(() -> result[0] = accessManager().reloadRoleRules());
		assertFalse("Duplicate rule identifier not reported.", result[0]);

		assertEquals("Duplicate rule must not be evaluated.", 0, CountingGroupPath.count("duplicate"));
		String configuredId = CONFIGURED_RULE + "_" + CONFIGURED_ROLE;
		RoleProvider configured = accessManager().getRulefromPersitancyId(numberOfId(configuredId));
		assertNotNull("Configured rule must be kept.", configured);
		assertEquals("TestSecurityCoverage:Covered",
			TLModelUtil.qualifiedName(((RoleRule) configured).getMetaElement()));
		assertTrue("Other contributed rule must be used.", CountingGroupPath.count("b") > 0);
	}

	/**
	 * A commit that has updated the security storage with the former rules, but is not yet
	 * committed, when the rules are changed: the update of the storage for the changed rules waits
	 * for the commit and includes its changes.
	 */
	public void testUpdateWaitsForRunningCommit() throws Exception {
		load(rule(RULE_A, GROUP_A, "a"));
		int numberA = number(RULE_A);

		CountDownLatch commitReached = new CountDownLatch(1);
		CountDownLatch releaseCommit = new CountDownLatch(1);
		Committable blocker = new BlockingCommittable(commitReached, releaseCommit);
		TLClass type = (TLClass) TLModelUtil.findType(TYPE);

		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			Future<TLObject> creation = threads.submit(() -> {
				TLObject[] created = { null };
				inSystemContext(() -> inTransaction(() -> {
					created[0] = ModelService.getInstance().getFactory().createObject(type);
					((CommitHandler) kb()).addCommittable(blocker);
				}));
				return created[0];
			});
			assertTrue("Commit does not reach the committables.", commitReached.await(60, TimeUnit.SECONDS));

			// The commit has computed its entries with the former rule and is not yet committed.
			TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_B, "a2")));
			Future<Boolean> reload = threads.submit(() -> {
				boolean[] result = { false };
				inSystemContext(() -> result[0] = accessManager().reloadRoleRules());
				return Boolean.valueOf(result[0]);
			});
			try {
				reload.get(2, TimeUnit.SECONDS);
				fail("The update of the security storage does not wait for the running commit.");
			} catch (TimeoutException ex) {
				// Expected.
			} finally {
				releaseCommit.countDown();
			}

			_objects.add(creation.get(60, TimeUnit.SECONDS));
			assertTrue(reload.get(60, TimeUnit.SECONDS));
		} finally {
			releaseCommit.countDown();
			threads.shutdown();
		}
		assertEquals(numberA, number(RULE_A));
		assertEntries(Map.of(numberA, GROUP_B));
	}

	/**
	 * Another cluster node has updated the security storage for changed rules, and this node did
	 * not receive the refresh request: the next commit of this node loads the rules before it
	 * computes its changes of the storage.
	 */
	public void testCommitCatchesUpWithRulesOfAnotherNode() {
		load(rule(RULE_A, GROUP_A, "a"), rule(RULE_B, GROUP_B, "b"));
		int numberA = number(RULE_A);
		int numberB = number(RULE_B);
		Object outdated = LoadedRulesAccess.current();

		// The other node: rule A changed, rule B removed, rule C added.
		load(rule(RULE_A, GROUP_C, "a2"), rule(RULE_C, GROUP_B, "c"));
		int numberC = number(RULE_C);
		long generation = LoadedRulesAccess.storedGeneration();
		assertEquals(generation, LoadedRulesAccess.loadedGeneration());

		// This node still has the rules from before.
		LoadedRulesAccess.restore(outdated);
		assertEquals(numberB, number(RULE_B));
		CountingGroupPath.resetCounters();
		TestingRoleRuleContributor.resetRequests();

		createObject();

		assertTrue("Rules not loaded in the commit.", TestingRoleRuleContributor.requests() > 0);
		assertEquals("Outdated rule evaluated.", 0, CountingGroupPath.count("a"));
		assertEquals("Removed rule evaluated.", 0, CountingGroupPath.count("b"));
		assertTrue("Current rule not evaluated.", CountingGroupPath.count("a2") > 0);
		assertEquals("Storage computed again although the rules are the same.", generation,
			LoadedRulesAccess.storedGeneration());
		assertEquals(generation, LoadedRulesAccess.loadedGeneration());
		assertEquals(numberA, number(RULE_A));
		assertEquals(numberC, number(RULE_C));
		assertEntries(Map.of(numberA, GROUP_C, numberC, GROUP_B));
	}

	/**
	 * A commit whose generation matches the stored one does not load the rules.
	 */
	public void testNoLoadWithCurrentGeneration() {
		load(rule(RULE_A, GROUP_A, "a"));
		assertEquals(LoadedRulesAccess.storedGeneration(), LoadedRulesAccess.loadedGeneration());
		TestingRoleRuleContributor.resetRequests();

		createObject();

		assertEquals("Rules loaded although they are current.", 0, TestingRoleRuleContributor.requests());
		assertEntries(Map.of(number(RULE_A), GROUP_A));
	}

	/**
	 * Another cluster node has updated the security storage with rules that differ from the rules
	 * of this node: the next commit of this node brings the storage in line with its own rules.
	 */
	public void testCommitWithDifferentRulesUpdatesStorage() {
		load(rule(RULE_A, GROUP_A, "a"));
		int numberA = number(RULE_A);
		Object outdated = LoadedRulesAccess.current();

		// The other node has another definition of rule A.
		load(rule(RULE_A, GROUP_B, "a2"));
		long generation = LoadedRulesAccess.storedGeneration();

		// This node has the former definition, and its contributor still delivers it.
		LoadedRulesAccess.restore(outdated);
		TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_A, "a")));
		CountingGroupPath.resetCounters();

		CollectingLogListener warnings = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			createObject();
		} finally {
			warnings.deactivate();
		}

		assertEquals("Differing rules of another node not reported.", 1, foreignRuleWarnings(warnings));
		assertTrue("Rule of this node not computed.", CountingGroupPath.count("a") > 0);
		assertEquals("Rule of the other node evaluated.", 0, CountingGroupPath.count("a2"));
		assertEquals(generation + 1, LoadedRulesAccess.storedGeneration());
		assertEquals(generation + 1, LoadedRulesAccess.loadedGeneration());
		assertEntries(Map.of(numberA, GROUP_A));
	}

	/**
	 * A node whose loaded rules belong to no generation (e.g. during the startup) commits a change
	 * of the data its contributed rules are derived from: the commit brings the storage in line with
	 * the changed rules without reporting another node.
	 */
	public void testOwnRuleChangeInCommitIsNotForeign() {
		load(rule(RULE_A, GROUP_A, "a"));
		int numberA = number(RULE_A);
		long generation = LoadedRulesAccess.storedGeneration();
		LoadedRulesAccess.restore(LoadedRulesAccess.withoutGeneration(LoadedRulesAccess.current()));
		TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_B, "a2")));

		CollectingLogListener warnings = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			createObject();
		} finally {
			warnings.deactivate();
		}

		assertEquals("Own change reported as rules of another node.", 0, foreignRuleWarnings(warnings));
		assertEquals(generation + 1, LoadedRulesAccess.storedGeneration());
		assertEquals(generation + 1, LoadedRulesAccess.loadedGeneration());
		assertEntries(Map.of(numberA, GROUP_B));
	}

	/**
	 * A role was deleted together with its rule, whose entries are still stored, when the rules are
	 * loaded: the entries are deleted.
	 */
	public void testLoadAfterDeletionOfRoleWithItsRule() {
		checkDeletionOfRoleWithItsRule(() -> {
			long generation = LoadedRulesAccess.storedGeneration();
			inTransaction(() -> _deletedRole.tDelete());
			assertEquals("Storage updated before the load.", generation, LoadedRulesAccess.storedGeneration());

			// The entries of the deleted role grant nothing, all others stay in effect.
			assertRoles(Set.of(), GROUP_A);
			assertRoles(Set.of(_role, _derivedRole), GROUP_B);
			assertRoles(Set.of(_role, _derivedRole), GROUP_C);

			inSystemContext(() -> assertTrue(accessManager().reloadRoleRules()));
		});
	}

	/**
	 * The commit deleting a role is the one that brings the storage in line with the rules without
	 * the rule of the role, as for a startup action of a migration.
	 */
	public void testDeletionOfRoleInCommitUpdatingRules() {
		checkDeletionOfRoleWithItsRule(() -> {
			LoadedRulesAccess.restore(LoadedRulesAccess.withoutGeneration(LoadedRulesAccess.current()));
			inTransaction(() -> _deletedRole.tDelete());
		});
	}

	/**
	 * Removes the rule of {@link #_deletedRole}, and a rule of {@link #_role}, on which an
	 * inheritance rule depends.
	 *
	 * @param deletion
	 *        Deletes {@link #_deletedRole} and brings the storage in line with the remaining rules.
	 */
	private void checkDeletionOfRoleWithItsRule(Runnable deletion) {
		inTransaction(() -> {
			_deletedRole = BoundedRole.createBoundedRole(DELETED_ROLE);
			for (Map.Entry<String, Group> group : _groups.entrySet()) {
				Person member = Person.create(kb(), "member-" + group.getKey(),
					TLSecurityDeviceManager.getInstance().getAuthenticationDevice("dbSecurity"));
				group.getValue().addMember(member);
				_members.put(group.getKey(), member);
			}
		});
		_derivedRole = BoundedRole.getRoleByName(CONFIGURED_ROLE);
		RoleRuleConfig ruleA = rule(RULE_A, GROUP_A, "a");
		setRole(ruleA, DELETED_ROLE);
		RoleRuleConfig ruleB = rule(RULE_B, GROUP_B, "b");
		RoleRuleConfig ruleC = rule(RULE_C, GROUP_C, "c");
		RoleRuleConfig derived = derivedRule();
		load(ruleA, ruleB, ruleC, derived);

		int numberA = numberOfId(RULE_A + "_" + DELETED_ROLE);
		int numberB = number(RULE_B);
		int numberC = number(RULE_C);
		int numberDerived = numberOfId(DERIVED_RULE + "_" + CONFIGURED_ROLE + "=" + ROLE);
		assertRoles(Set.of(_deletedRole), GROUP_A);
		assertRoles(Set.of(_role, _derivedRole), GROUP_B);
		assertRoles(Set.of(_role, _derivedRole), GROUP_C);
		TLID deletedRole = _deletedRole.tIdLocal();
		assertEquals(
			entries(
				new RuleEntry(GROUP_A, deletedRole, numberA),
				new RuleEntry(GROUP_B, _role.tIdLocal(), numberB),
				new RuleEntry(GROUP_C, _role.tIdLocal(), numberC),
				new RuleEntry(GROUP_B, _derivedRole.tIdLocal(), numberDerived),
				new RuleEntry(GROUP_C, _derivedRole.tIdLocal(), numberDerived)),
			storedEntries());

		CountingGroupPath.resetCounters();
		TestingRoleRuleContributor.setRules(List.of(ruleC, derived));
		CollectingLogListener errors = new CollectingLogListener(Set.of(Level.ERROR, Level.FATAL), true);
		try {
			deletion.run();
		} finally {
			errors.deactivate();
		}
		assertNoErrors(errors);

		assertEquals("Unchanged rule computed again.", 0, CountingGroupPath.count("c"));
		assertEquals(LoadedRulesAccess.storedGeneration(), LoadedRulesAccess.loadedGeneration());
		assertEquals(
			entries(
				new RuleEntry(GROUP_C, _role.tIdLocal(), numberC),
				new RuleEntry(GROUP_C, _derivedRole.tIdLocal(), numberDerived)),
			storedEntries());
		assertRoles(Set.of(), GROUP_A);
		assertRoles(Set.of(), GROUP_B);
		assertRoles(Set.of(_role, _derivedRole), GROUP_C);
	}

	/**
	 * Entries of a deleted group grant nothing and do not hinder the evaluation of the other
	 * entries, neither when asking for the groups of an object nor when computing a rule that
	 * derives its groups from them.
	 */
	public void testEntriesOfDeletedGroup() {
		RoleRuleConfig ruleA = rule(RULE_A, GROUP_A, "a");
		RoleRuleConfig ruleB = rule(RULE_B, GROUP_B, "b");
		load(ruleA, ruleB);
		int numberA = number(RULE_A);
		int numberB = number(RULE_B);
		_derivedRole = BoundedRole.getRoleByName(CONFIGURED_ROLE);
		assertGroups(Set.of(_groups.get(GROUP_A), _groups.get(GROUP_B)), _role);

		Group groupB = _groups.get(GROUP_B);
		Group deletedGroup = _groups.remove(GROUP_A);
		TLID deletedId = deletedGroup.tIdLocal();
		inTransaction(() -> {
			deletedGroup.tDelete();

			// The entries of the group are removed in the commit.
			assertGroups(Set.of(groupB), _role);
		});
		assertGroups(Set.of(groupB), _role);
		assertEquals(entries(new RuleEntry(GROUP_B, _role.tIdLocal(), numberB)), storedEntries());

		// The group was deleted without the storage being updated.
		inTransaction(() -> {
			for (TLObject object : _objects) {
				insert(new StorageEntry(deletedId, object.tIdLocal(), _role.tIdLocal(), numberA));
			}
		});
		assertGroups(Set.of(groupB), _role);

		load(ruleA, ruleB, derivedRule());
		assertGroups(Set.of(groupB), _role);
		assertGroups(Set.of(groupB), _derivedRole);
		int numberDerived = numberOfId(DERIVED_RULE + "_" + CONFIGURED_ROLE + "=" + ROLE);
		Set<StorageEntry> ofExistingGroups = new HashSet<>(storedEntries());
		ofExistingGroups.removeIf(entry -> entry.group().equals(deletedId));
		assertEquals(
			entries(
				new RuleEntry(GROUP_B, _role.tIdLocal(), numberB),
				new RuleEntry(GROUP_B, _derivedRole.tIdLocal(), numberDerived)),
			ofExistingGroups);
		assertTrue("The deleted group received a derived role.", storedEntries().stream()
			.noneMatch(entry -> entry.group().equals(deletedId) && entry.reason() == numberDerived));
	}

	/** Checks the groups having the given role on each object of the test. */
	private void assertGroups(Set<Group> expected, BoundedRole role) {
		inSystemContext(() -> {
			for (TLObject object : _objects) {
				assertEquals(expected, new HashSet<>(accessManager().getGroups((BoundObject) object, role)));
			}
		});
	}

	/** Adds an entry to the storage in the current transaction. */
	private static void insert(StorageEntry entry) {
		try {
			SecurityStorage storage = accessManager().getSecurityStorage();
			storage.begin((CommitHandler) kb());
			assertTrue(storage.insert(
				new Object[] { entry.group(), entry.businessObject(), entry.role(), Integer.valueOf(entry.reason()) }));
		} catch (StorageException ex) {
			throw new RuntimeException(ex);
		}
	}

	/** An entry a rule produces on each object of the test. */
	private record RuleEntry(String group, TLID role, int number) {
		// Pure value.
	}

	private Set<StorageEntry> entries(RuleEntry... entries) {
		Set<StorageEntry> result = new HashSet<>();
		for (TLObject object : _objects) {
			for (RuleEntry entry : entries) {
				result.add(new StorageEntry(_groups.get(entry.group()).tIdLocal(), object.tIdLocal(), entry.role(),
					entry.number()));
			}
		}
		return result;
	}

	private Set<StorageEntry> storedEntries() {
		List<TLID> ids = _objects.stream().map(TLObject::tIdLocal).toList();
		Set<StorageEntry> result = new HashSet<>();
		inSystemContext(() -> {
			try {
				result.addAll(accessManager().getSecurityStorage().getEntries(null, ids, null));
			} catch (StorageException ex) {
				throw new RuntimeException(ex);
			}
		});
		return result;
	}

	/**
	 * Checks the roles the member of the given group has on each object of the test.
	 */
	private void assertRoles(Set<BoundedRole> expected, String group) {
		inSystemContext(() -> {
			for (TLObject object : _objects) {
				assertEquals(expected, accessManager().getRoles(_members.get(group), (BoundObject) object));
			}
		});
	}

	/**
	 * A rule giving {@link #CONFIGURED_ROLE} on an object to all who have {@link #ROLE} on it.
	 */
	private static RoleRuleConfig derivedRule() {
		RoleRuleConfig result = TypedConfiguration.newConfigItem(RoleRuleConfig.class);
		result.setId(DERIVED_RULE);
		result.setMetaElement(TYPE);
		setRole(result, CONFIGURED_ROLE);
		result.update(result.descriptor().getProperty(RoleRuleConfig.XML_ATTRIBUTE_TYPE), Type.inheritance);
		result.update(result.descriptor().getProperty(RoleRuleConfig.XML_ATTRIBUTE_SOURCE_ROLE), List.of(ROLE));
		return result;
	}

	/**
	 * A commit that loads changed rules and fails afterwards leaves the loaded rules unchanged.
	 */
	public void testFailedCommitRestoresRules() {
		load(rule(RULE_A, GROUP_A, "a"));
		int numberA = number(RULE_A);
		Object outdated = LoadedRulesAccess.current();
		load(rule(RULE_A, GROUP_B, "a2"));
		long generation = LoadedRulesAccess.storedGeneration();

		LoadedRulesAccess.restore(outdated);
		TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_C, "a3")));
		TLClass type = (TLClass) TLModelUtil.findType(TYPE);
		try {
			inTransaction(() -> {
				ModelService.getInstance().getFactory().createObject(type);
				((CommitHandler) kb()).addCommittable(new FailingCommittable());
			});
			fail("Commit must fail.");
		} catch (RuntimeException ex) {
			// Expected.
		}

		assertSame("Rules of a failed commit kept.", outdated, LoadedRulesAccess.current());
		assertEquals(generation, LoadedRulesAccess.storedGeneration());
		assertEntries(Map.of(numberA, GROUP_B));
	}

	/**
	 * The stored state of the rules is missing, as in a database whose storage was never built:
	 * commits and loads before the rebuild at the end of the startup report nothing, and the
	 * rebuild uses the rules current at that time.
	 */
	public void testRebuildAtEndOfStartupUsesCurrentRules() {
		load(rule(RULE_A, GROUP_A, "a"));
		LoadedRulesAccess.clearStoredState();

		CollectingLogListener messages = new CollectingLogListener(Set.of(Level.INFO, Level.WARN), true);
		boolean[] reloaded = { true };
		try {
			// A startup hook changes the data of the contributed rules and commits.
			TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_B, "a2")));
			createObject();

			// A load requested by the change runs before the rebuild.
			TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_B, "a2"), rule(RULE_C, GROUP_C, "c")));
			inSystemContext(() -> reloaded[0] = accessManager().reloadRoleRules());

			// A further change whose load is requested but not yet run, when the rebuild starts.
			TestingRoleRuleContributor.setRules(List.of(rule(RULE_A, GROUP_C, "a3"), rule(RULE_C, GROUP_C, "c")));
			inSystemContext(() -> accessManager().initSecurityAfterStartup());
		} finally {
			messages.deactivate();
		}
		assertFalse("Load without stored state reported as consistent.", reloaded[0]);
		// The test setup does not run the end of the startup before: the rebuild follows.
		assertEquals("Missing state reported before the rebuild at the end of the startup.", 0,
			count(messages, "not consistent"));
		assertEquals("Reported as rules of another node.", 0, count(messages, "another cluster node"));

		assertEquals(LoadedRulesAccess.storedGeneration(), LoadedRulesAccess.loadedGeneration());
		assertEntries(Map.of(number(RULE_A), GROUP_C, number(RULE_C), GROUP_C));

		// The requested load after the rebuild finds nothing to do.
		long generation = LoadedRulesAccess.storedGeneration();
		CountingGroupPath.resetCounters();
		inSystemContext(() -> assertTrue(accessManager().reloadRoleRules()));
		assertEquals(generation, LoadedRulesAccess.storedGeneration());
		assertEquals(0, CountingGroupPath.count("a3"));
	}

	private static int foreignRuleWarnings(CollectingLogListener log) {
		return count(log, "another cluster node");
	}

	private static int count(CollectingLogListener log, String text) {
		int result = 0;
		for (LogEntry entry : log.getLogEntries()) {
			if (entry.getCaller() == StorageAccessManager.class && entry.getMessage().contains(text)) {
				result++;
			}
		}
		return result;
	}

	private void createObject() {
		TLClass type = (TLClass) TLModelUtil.findType(TYPE);
		TLObject[] created = { null };
		inTransaction(() -> created[0] = ModelService.getInstance().getFactory().createObject(type));
		_objects.add(created[0]);
	}

	private void load(RoleRuleConfig... rules) {
		TestingRoleRuleContributor.setRules(List.of(rules));
		inSystemContext(() -> assertTrue(accessManager().reloadRoleRules()));
	}

	/**
	 * Asserts that the objects of the test have exactly the entries of the given rules in the
	 * security storage.
	 *
	 * @param expected
	 *        The group name by rule number.
	 */
	private void assertEntries(Map<Integer, String> expected) {
		List<TLID> ids = new ArrayList<>();
		for (TLObject object : _objects) {
			ids.add(((BoundObject) object).getID());
		}
		Map<TLID, Map<Integer, TLID>> expectedEntries = new HashMap<>();
		for (TLID id : ids) {
			Map<Integer, TLID> entries = new HashMap<>();
			for (Map.Entry<Integer, String> entry : expected.entrySet()) {
				entries.put(entry.getKey(), _groups.get(entry.getValue()).tIdLocal());
			}
			expectedEntries.put(id, entries);
		}
		Map<TLID, Map<Integer, TLID>> actual = new HashMap<>();
		for (TLID id : ids) {
			actual.put(id, new HashMap<>());
		}
		inSystemContext(() -> {
			try {
				for (StorageEntry entry : accessManager().getSecurityStorage().getEntries(null, ids, null)) {
					assertEquals(_role.tIdLocal(), entry.role());
					Object before = actual.get(entry.businessObject()).put(entry.reason(), entry.group());
					assertNull("Several groups for one rule.", before);
				}
			} catch (Exception ex) {
				throw new RuntimeException(ex);
			}
		});
		assertEquals(expectedEntries, actual);
	}

	private int number(String configId) {
		return numberOfId(configId + "_" + ROLE);
	}

	private int numberOfId(String ruleId) {
		for (RoleProvider rule : allRules()) {
			if (rule.getId().equals(ruleId)) {
				return accessManager().getPersitancyId(rule).intValue();
			}
		}
		fail("No rule " + ruleId);
		return -1;
	}

	private static List<RoleProvider> allRules() {
		List<RoleProvider> result = new ArrayList<>();
		accessManager().getRules().values().forEach(result::addAll);
		return result;
	}

	private static RoleRuleConfig rule(String id, String group, String counter) {
		RoleRuleConfig result = TypedConfiguration.newConfigItem(RoleRuleConfig.class);
		result.setId(id);
		result.setMetaElement(TYPE);
		setRole(result, ROLE);
		CountingGroupPath.Config path = TypedConfiguration.newConfigItem(CountingGroupPath.Config.class);
		path.update(path.descriptor().getProperty(CountingGroupPath.Config.GROUP), group);
		path.update(path.descriptor().getProperty(CountingGroupPath.Config.COUNTER), counter);
		List<PolymorphicConfiguration<? extends PathElement>> elements = new ArrayList<>();
		elements.add(path);
		result.update(result.descriptor().getProperty(RoleRuleConfig.XML_TAG_PATH_ELEMENT), elements);
		return result;
	}

	private static void setRole(RoleRuleConfig rule, String role) {
		rule.update(rule.descriptor().getProperty(RoleRuleConfig.XML_ATTRIBUTE_ROLE), List.of(role));
	}

	private static StorageAccessManager accessManager() {
		return (StorageAccessManager) AccessManager.getInstance();
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static void inSystemContext(Runnable job) {
		ThreadContext.inSystemContext(TestRoleRuleContributions.class, job::run);
	}

	private static void inTransaction(Runnable modification) {
		ThreadContext.withoutSecurityChecks(() -> {
			try (Transaction tx =
				kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				modification.run();
				tx.commit();
			}
		});
	}

	/**
	 * {@link Committable} that blocks the commit of its transaction after the security storage was
	 * updated and before the database transaction is committed.
	 */
	private static final class BlockingCommittable implements Committable {

		private final CountDownLatch _reached;

		private final CountDownLatch _release;

		BlockingCommittable(CountDownLatch reached, CountDownLatch release) {
			_reached = reached;
			_release = release;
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
			_reached.countDown();
			try {
				return _release.await(60, TimeUnit.SECONDS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				return false;
			}
		}

		@Override
		public boolean rollback(CommitContext context) {
			return true;
		}

	}

	/**
	 * {@link Committable} failing the commit of its transaction after the security storage was
	 * updated.
	 */
	private static final class FailingCommittable implements Committable {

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
			return false;
		}

		@Override
		public boolean rollback(CommitContext context) {
			return true;
		}

	}

	/** Return the suite of tests to perform. */
	public static Test suite() {
		return ElementWebTestSetup.createElementWebTestSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestRoleRuleContributions.class), TLSecurityDeviceManager.Module.INSTANCE,
			PersonManager.Module.INSTANCE));
	}

}
