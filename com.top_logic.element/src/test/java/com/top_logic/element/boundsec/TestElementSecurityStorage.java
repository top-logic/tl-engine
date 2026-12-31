/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.TLID;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.element.boundsec.manager.StorageAccessManager;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.security.SecurityStorage.StorageEntry;
import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.Committable;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.StorageException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Test for the incremental update of {@link ElementSecurityStorage}, when the storage contains
 * entries of groups that no longer exist.
 *
 * <p>
 * The role rule {@link #RULE} of the test application gives the owner of an object the role
 * {@link #ROLE} on it.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestElementSecurityStorage extends BasicTestCase {

	private static final String TYPE = "TestSecurityCoverage:Covered";

	private static final String OWNER = "owner";

	private static final String RULE = "TestSecurityCoverage_covered";

	private static final String ROLE = "TestSecurityCoverage.Reader";

	private static final String OTHER_ROLE = "TestSecurityCoverage.Direct";

	/** Number no role rule has. */
	private static final int UNKNOWN_REASON = 30000;

	/** Part of the warning logged for an entry whose group cannot be resolved. */
	private static final String UNRESOLVED_WARNING = "Failed to getWrapper for ID";

	private final List<Person> _accounts = new ArrayList<>();

	private final List<Group> _groups = new ArrayList<>();

	private BoundedRole _role;

	private BoundedRole _otherRole;

	private Person _first;

	private Person _second;

	private TLObject _object;

	private TLObject _otherObject;

	private int _ruleNumber;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		inTransaction(() -> {
			_role = BoundedRole.getRoleByName(ROLE);
			_otherRole = BoundedRole.getRoleByName(OTHER_ROLE);
			_first = createAccount("elementStorageFirst");
			_second = createAccount("elementStorageSecond");
			_object = createObject(_first);
			_otherObject = createObject(_first);
		});
		StorageAccessManager accessManager = accessManager();
		_ruleNumber = accessManager.getRules((TLClass) TLModelUtil.findType(TYPE)).stream()
			.filter(rule -> RULE.equals(rule.getConfigId()))
			.mapToInt(rule -> accessManager.getPersitancyId(rule).intValue())
			.findFirst().getAsInt();
	}

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> {
			_object.tDelete();
			_otherObject.tDelete();
			for (Person account : _accounts) {
				if (!account.tValid()) {
					// Its creation was rolled back.
					continue;
				}
				account.getRepresentativeGroup().tDelete();
				account.tDelete();
			}
			for (Group group : _groups) {
				if (group.tValid()) {
					group.tDelete();
				}
			}
		});
		_accounts.clear();
		_groups.clear();
		super.tearDown();
	}

	/**
	 * The update of an object for a rule deletes the entries of a deleted group for this object and
	 * rule only, and writes the entries of the existing groups as without them. The entry is
	 * reported once.
	 */
	public void testEntriesOfDeletedGroupAreDeleted() {
		TLID deleted = deletedGroup();
		Group existing = createGroup("elementStorageExisting");
		TLID object = _object.tIdLocal();
		TLID role = _role.tIdLocal();

		StorageEntry leftover = new StorageEntry(deleted, object, role, _ruleNumber);
		Set<StorageEntry> untouched = Set.of(
			// Another object, role and rule number.
			new StorageEntry(deleted, _otherObject.tIdLocal(), role, _ruleNumber),
			new StorageEntry(deleted, object, _otherRole.tIdLocal(), _ruleNumber),
			new StorageEntry(deleted, object, role, UNKNOWN_REASON),
			new StorageEntry(deleted, object, role, SecurityStorage.REASON_HAS_ROLE.intValue()),
			// Another group.
			new StorageEntry(existing.tIdLocal(), object, role, UNKNOWN_REASON),
			ruleEntry(_first, _otherObject));
		inTransaction(() -> {
			insert(leftover);
			untouched.stream().filter(entry -> !entry.equals(ruleEntry(_first, _otherObject))).forEach(this::insert);
		});
		assertEquals(union(untouched, leftover, ruleEntry(_first, _object)), entries());

		try {
			assertEquals(1, unresolvedWarnings(() -> inTransaction(() -> setOwner(_object, _second))));
			assertEquals(union(untouched, ruleEntry(_second, _object)), entries());

			assertEquals("Warning for an entry that was deleted.", 0,
				unresolvedWarnings(() -> inTransaction(() -> setOwner(_object, _first))));
			assertEquals(union(untouched, ruleEntry(_first, _object)), entries());
		} finally {
			inTransaction(() -> remove(deleted));
		}
	}

	/**
	 * The entry is deleted, too, if the update changes nothing else.
	 */
	public void testUpdateWithoutOwner() {
		TLID deleted = deletedGroup();
		inTransaction(() -> setOwner(_object, null));
		inTransaction(() -> insert(new StorageEntry(deleted, _object.tIdLocal(), _role.tIdLocal(), _ruleNumber)));

		inTransaction(() -> setOwner(_object, _first));
		assertEquals(Set.of(ruleEntry(_first, _object), ruleEntry(_first, _otherObject)), entries());
	}

	/**
	 * A rolled back update leaves the entry in the storage.
	 */
	public void testRollback() {
		TLID deleted = deletedGroup();
		StorageEntry leftover = new StorageEntry(deleted, _object.tIdLocal(), _role.tIdLocal(), _ruleNumber);
		inTransaction(() -> insert(leftover));
		Set<StorageEntry> before = entries();
		try {
			inTransaction(() -> {
				setOwner(_object, _second);
				((CommitHandler) kb()).addCommittable(new InCommit(() -> {
					// Nothing to do.
				}, false));
			});
			fail("Commit must fail.");
		} catch (RuntimeException ex) {
			// Expected.
		}
		assertEquals(before, entries());
		inTransaction(() -> remove(deleted));
	}

	/**
	 * A group created in the transaction that updates the storage exists.
	 */
	public void testGroupCreatedInSameTransaction() {
		Person[] created = new Person[1];
		int warnings = unresolvedWarnings(() -> inTransaction(() -> {
			created[0] = createAccount("elementStorageNew");
			setOwner(_object, created[0]);
			storage().begin((CommitHandler) kb());
			((CommitHandler) kb()).addCommittable(new InCommit(() -> {
				// The entry is stored before the storage is updated.
				insert(ruleEntry(created[0], _object));
				assertEquals(Set.of(),
					ElementSecurityStorage.deletedGroups(Set.of(created[0].getRepresentativeGroup().tIdLocal())));
			}, true));
		}));
		assertEquals(0, warnings);
		assertEquals(Set.of(ruleEntry(created[0], _object), ruleEntry(_first, _otherObject)), entries());
	}

	/**
	 * A group committed by another thread after the transaction has started, which is therefore not
	 * known in the transaction, exists for the update in the commit.
	 */
	public void testGroupCommittedConcurrently() throws Exception {
		Group[] concurrent = new Group[1];
		ExecutorService thread = Executors.newSingleThreadExecutor();
		try {
			inTransaction(() -> {
				setOwner(_object, _second);
				await(thread, () -> inTransaction(() -> {
					concurrent[0] = Group.createGroup("elementStorageConcurrent");
				}));
				_groups.add(concurrent[0]);
				TLID id = concurrent[0].tIdLocal();
				assertNull("The test requires a group not visible in the transaction.", Group.getInstance(id));
				checkInCommit(Set.of(), id);
			});
		} finally {
			thread.shutdown();
		}
		assertEquals(Set.of(ruleEntry(_second, _object), ruleEntry(_first, _otherObject)), entries());
	}

	/**
	 * A group the current user has no access to exists.
	 */
	public void testGroupWithoutAccess() {
		Group group = createGroup("elementStorageNoAccess");
		assertEquals(Set.of(), TLContextManager.inPersonContext(_second,
			() -> ElementSecurityStorage.deletedGroups(Set.of(group.tIdLocal()))));
	}

	/**
	 * A group existing in another branch only exists, although it is not found by its identifier.
	 */
	public void testGroupOfOtherBranch() {
		if (!PersistencyLayer.getKnowledgeBase().getMORepository().multipleBranches()) {
			// This test uses branches, but there is no multiple branch support.
			return;
		}

		Branch branch = HistoryUtils.createBranch(HistoryUtils.getTrunk(), HistoryUtils.getLastRevision());
		Group group = createGroup("elementStorageTrunk");
		TLID id = group.tIdLocal();
		TLID deleted = deletedGroup();

		Branch before = HistoryUtils.setContextBranch(branch);
		try {
			assertNull("The test requires a group not visible in the branch.",
				inSystemContext(() -> Group.getInstance(id)));
			assertEquals(Set.of(deleted),
				inSystemContext(() -> ElementSecurityStorage.deletedGroups(Set.of(id, deleted))));
		} finally {
			HistoryUtils.setContextBranch(before);
		}
	}

	/**
	 * A group deleted before does not exist. The entries of a group deleted in the current
	 * transaction are removed as those of a deleted object, so it need not be reported.
	 */
	public void testDeletedGroups() {
		TLID deletedBefore = deletedGroup();
		Group existing = createGroup("elementStorageExisting");
		Group group = createGroup("elementStorageDeleted");
		TLID id = group.tIdLocal();
		Set<StorageEntry> initial = entries();
		inTransaction(() -> insert(new StorageEntry(id, _object.tIdLocal(), _role.tIdLocal(), UNKNOWN_REASON)));
		inTransaction(() -> {
			group.tDelete();
			checkInCommit(Set.of(deletedBefore), id, deletedBefore, existing.tIdLocal());
		});
		assertEquals(initial, entries());
	}

	/**
	 * Checks {@link ElementSecurityStorage#deletedGroups(Set)} in the commit of the current
	 * transaction, before the storage is updated.
	 */
	private static void checkInCommit(Set<TLID> expected, TLID... groups) {
		((CommitHandler) kb()).addCommittable(new InCommit(
			() -> assertEquals(expected, ElementSecurityStorage.deletedGroups(Set.of(groups))), true));
	}

	private static void await(ExecutorService thread, Runnable job) {
		try {
			thread.submit(() -> ThreadContext.inSystemContext(TestElementSecurityStorage.class, job::run)).get(60,
				TimeUnit.SECONDS);
		} catch (Exception ex) {
			throw new RuntimeException(ex);
		}
	}

	private static int unresolvedWarnings(Runnable job) {
		CollectingLogListener warnings = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			job.run();
		} finally {
			warnings.deactivate();
		}
		int result = 0;
		for (LogEntry entry : warnings.getLogEntries()) {
			if (entry.getMessage().contains(UNRESOLVED_WARNING)) {
				result++;
			}
		}
		return result;
	}

	private static Set<StorageEntry> union(Set<StorageEntry> entries, StorageEntry... others) {
		Set<StorageEntry> result = new HashSet<>(entries);
		result.addAll(List.of(others));
		return result;
	}

	/** The entry the rule produces for the given owner of an object. */
	private StorageEntry ruleEntry(Person owner, TLObject object) {
		return new StorageEntry(owner.getRepresentativeGroup().tIdLocal(), object.tIdLocal(), _role.tIdLocal(),
			_ruleNumber);
	}

	/** The stored entries of the objects of the test. */
	private Set<StorageEntry> entries() {
		return inSystemContext(() -> {
			try {
				return new HashSet<>(
					storage().getEntries(null, List.of(_object.tIdLocal(), _otherObject.tIdLocal()), null));
			} catch (StorageException ex) {
				throw new RuntimeException(ex);
			}
		});
	}

	/** Adds an entry to the storage in the current transaction. */
	private void insert(StorageEntry entry) {
		try {
			storage().begin((CommitHandler) kb());
			assertTrue(storage().insert(
				new Object[] { entry.group(), entry.businessObject(), entry.role(), Integer.valueOf(entry.reason()) }));
		} catch (StorageException ex) {
			throw new RuntimeException(ex);
		}
	}

	/** Removes the entries of the given group in the current transaction. */
	private static void remove(TLID group) {
		try {
			storage().begin((CommitHandler) kb());
			storage().remove(new Object[] { group, null, null, null });
		} catch (StorageException ex) {
			throw new RuntimeException(ex);
		}
	}

	private Person createAccount(String name) {
		Person result = Person.create(kb(), name,
			TLSecurityDeviceManager.getInstance().getAuthenticationDevice("dbSecurity"));
		_accounts.add(result);
		return result;
	}

	private Group createGroup(String name) {
		inTransaction(() -> {
			_groups.add(Group.createGroup(name));
		});
		return _groups.get(_groups.size() - 1);
	}

	/** The identifier of a group that was deleted. */
	private TLID deletedGroup() {
		Group group = createGroup("elementStorageGone");
		TLID result = group.tIdLocal();
		inTransaction(() -> group.tDelete());
		return result;
	}

	private static TLObject createObject(Person owner) {
		TLObject result =
			ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(TYPE));
		setOwner(result, owner);
		return result;
	}

	private static void setOwner(TLObject object, Person owner) {
		object.tUpdateByName(OWNER, owner);
	}

	private static StorageAccessManager accessManager() {
		return (StorageAccessManager) AccessManager.getInstance();
	}

	private static SecurityStorage storage() {
		return accessManager().getSecurityStorage();
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static <T> T inSystemContext(Supplier<T> job) {
		return ThreadContext.inSystemContext(TestElementSecurityStorage.class, job::get);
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
	 * {@link Committable} running a job in the commit before the security storage is updated.
	 */
	private static final class InCommit implements Committable {

		private final Runnable _job;

		private final boolean _success;

		InCommit(Runnable job, boolean success) {
			_job = job;
			_success = success;
		}

		@Override
		public boolean prepare(CommitContext context) {
			_job.run();
			return true;
		}

		@Override
		public boolean prepareDelete(CommitContext context) {
			return true;
		}

		@Override
		public boolean commit(CommitContext context) {
			return _success;
		}

		@Override
		public boolean rollback(CommitContext context) {
			return true;
		}

	}

	/** Return the suite of tests to perform. */
	public static Test suite() {
		return KBSetup.withAndWithoutBranches(TestElementSecurityStorage::kbTest);
	}

	private static Test kbTest() {
		return ElementWebTestSetup.createElementWebTestSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestElementSecurityStorage.class), TLSecurityDeviceManager.Module.INSTANCE,
			PersonManager.Module.INSTANCE));
	}

}
