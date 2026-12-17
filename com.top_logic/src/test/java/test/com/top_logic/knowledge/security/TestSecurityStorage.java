/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.base.cluster.ClusterManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.basic.DefaultTestFactory;

import com.top_logic.basic.LongID;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.dob.IdentifierTypes;
import com.top_logic.dob.attr.MOAttributeImpl;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.ex.DuplicateAttributeException;
import com.top_logic.dob.meta.MOClassImpl;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.security.SecurityStorage.StorageEntry;
import com.top_logic.knowledge.service.SimpleCommitHandler;
import com.top_logic.knowledge.service.StorageException;

/**
 * Test of the queries of {@link SecurityStorage}.
 */
public class TestSecurityStorage extends BasicTestCase {

	private static final int REASON_1 = 1;

	private static final int REASON_2 = 2;

	private static final TLID GROUP_1 = id(11);

	private static final TLID GROUP_2 = id(12);

	private static final TLID OBJECT_1 = id(21);

	private static final TLID OBJECT_2 = id(22);

	private static final TLID OBJECT_3 = id(23);

	private static final TLID ROLE = id(31);

	private ConnectionPool _pool;

	private DBSchema _schema;

	private SecurityStorage _storage;

	/** Transaction in which the entries of the test are written. */
	private SimpleCommitHandler _transaction;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		_schema = DBSchemaUtils.newDBSchema();
		_schema.getTables().add(SchemaSetup.createTable(securityStorageTable()));
		DBSchemaUtils.recreateTables(_pool, _schema);

		_storage = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(TypedConfiguration.newConfigItem(SecurityStorage.Config.class));
		beginTransaction();

		for (TLID object : List.of(OBJECT_1, OBJECT_2, OBJECT_3)) {
			insert(GROUP_1, object, REASON_1);
			insert(GROUP_1, object, REASON_2);
		}
		insert(GROUP_2, OBJECT_1, REASON_1);
	}

	@Override
	protected void tearDown() throws Exception {
		_transaction.rollback();
		_transaction.close();
		DBSchemaUtils.dropTables(_pool, _schema);
		_storage = null;
		_schema = null;
		_pool = null;
		super.tearDown();
	}

	/**
	 * Only the entries of the requested reason on the requested objects are delivered, also while
	 * they are not yet committed.
	 */
	public void testEntriesOfReason() throws Exception {
		Set<StorageEntry> expected = Set.of(
			entry(GROUP_1, OBJECT_1, REASON_1),
			entry(GROUP_2, OBJECT_1, REASON_1),
			entry(GROUP_1, OBJECT_2, REASON_1));
		assertEntries(expected, REASON_1, List.of(OBJECT_1, OBJECT_2));

		assertTrue(_transaction.commit());
		_transaction.close();
		beginTransaction();

		assertEntries(expected, REASON_1, List.of(OBJECT_1, OBJECT_2));
	}

	/**
	 * An entry removed in the current transaction is not delivered.
	 */
	public void testEntriesOfReasonAfterRemove() throws Exception {
		assertTrue(_transaction.commit());
		_transaction.close();
		beginTransaction();

		_storage.remove(new Object[] { GROUP_1, OBJECT_1, ROLE, REASON_1 });

		assertEntries(Set.of(entry(GROUP_2, OBJECT_1, REASON_1)), REASON_1, List.of(OBJECT_1));
	}

	/**
	 * Without objects, there are no entries.
	 */
	public void testEntriesOfReasonWithoutObjects() throws Exception {
		assertEntries(Set.of(), REASON_1, List.of());
	}

	/**
	 * More objects than fit into a single database query are requested, some of them repeatedly.
	 */
	public void testEntriesOfReasonManyObjects() throws Exception {
		List<TLID> objects = new ArrayList<>();
		objects.add(OBJECT_1);
		int maxSetSize = _pool.getSQLDialect().getMaxSetSize();
		for (int n = 0; n < maxSetSize; n++) {
			objects.add(id(1000 + n));
		}
		objects.add(OBJECT_1);
		objects.add(OBJECT_3);

		assertEntries(
			Set.of(
				entry(GROUP_1, OBJECT_1, REASON_1),
				entry(GROUP_2, OBJECT_1, REASON_1),
				entry(GROUP_1, OBJECT_3, REASON_1)),
			REASON_1, objects);
	}

	/**
	 * During a transaction, the reads see its changes in the thread that began it. Other threads see the
	 * committed state.
	 */
	public void testReadsInTransaction() throws Exception {
		assertVisible(true);
		inParallel(() -> assertVisible(false)).check();

		assertTrue(_transaction.commit());
		assertVisible(true);
		inParallel(() -> assertVisible(true)).check();
		_transaction.close();
		// The connection of the transaction is no longer available.
		assertVisible(true);

		beginTransaction();
		_storage.remove(new Object[] { GROUP_2, OBJECT_1, ROLE, REASON_1 });
		assertVisible(false, GROUP_2);
		inParallel(() -> assertVisible(true, GROUP_2)).check();
	}

	/**
	 * After a rollback, the thread sees the committed state.
	 */
	public void testReadsAfterRollback() throws Exception {
		assertVisible(true);
		_transaction.rollback();
		assertVisible(false);
		_transaction.close();
		assertVisible(false);

		beginTransaction();
	}

	/**
	 * A transaction that is closed without commit, e.g. after an exception, is finished for the thread.
	 */
	public void testReadsAfterCloseWithoutCommit() throws Exception {
		_transaction.close();
		assertVisible(false);

		beginTransaction();
		insert(GROUP_1, OBJECT_1, REASON_1);
		assertVisible(true);
	}

	/**
	 * Checks that all reads agree on whether the entry of the group {@link #GROUP_1} on
	 * {@link #OBJECT_1} exists.
	 */
	private void assertVisible(boolean expected) throws StorageException {
		assertVisible(expected, GROUP_1);
		assertEquals(!expected, _storage.isEmpty());
	}

	private void assertVisible(boolean expected, TLID group) throws StorageException {
		StorageEntry entry = entry(group, OBJECT_1, REASON_1);
		assertEquals(expected, _storage.getEntries(List.of(group), null, null).contains(entry));
		assertEquals(expected, _storage.getEntriesOfReason(REASON_1, List.of(OBJECT_1)).contains(entry));
		assertEquals(expected, _storage.hasRole(List.of(group), List.of(OBJECT_1), List.of(ROLE)));
		assertEquals(expected, _storage.hasRole(new Object[] { group, OBJECT_1, ROLE, null }));
		assertEquals(expected,
			_storage.getReasons(new Object[] { group, OBJECT_1, ROLE, null }).contains(REASON_1));
	}

	private void beginTransaction() {
		_transaction = new SimpleCommitHandler(_pool);
		_transaction.begin();
		_storage.begin(_transaction);
	}

	private void insert(TLID group, TLID object, int reason) throws StorageException {
		assertTrue(_storage.insert(new Object[] { group, object, ROLE, reason }));
	}

	private void assertEntries(Set<StorageEntry> expected, int reason, Collection<TLID> objects)
			throws StorageException {
		List<StorageEntry> entries = _storage.getEntriesOfReason(reason, objects);
		assertEquals(expected, Set.copyOf(entries));
		assertEquals("No duplicates expected.", expected.size(), entries.size());
	}

	private static StorageEntry entry(TLID group, TLID object, int reason) {
		return new StorageEntry(group, object, ROLE, reason);
	}

	private static TLID id(long value) {
		return LongID.valueOf(value);
	}

	private static MOClassImpl securityStorageTable() throws DuplicateAttributeException {
		MOClassImpl type = new MOClassImpl(SecurityStorage.SECURITY_STORAGE_OBJECT_NAME);
		type.setDBName(SecurityStorage.TABLE_NAME);
		MOAttributeImpl group = IdentifierTypes.newIdentifierAttribute("group", SecurityStorage.ATTRIBUTE_GROUP);
		MOAttributeImpl object =
			IdentifierTypes.newIdentifierAttribute("object", SecurityStorage.ATTRIBUTE_BUSINESS_OBJECT);
		MOAttributeImpl role = IdentifierTypes.newIdentifierAttribute("role", SecurityStorage.ATTRIBUTE_ROLE);
		MOAttributeImpl reason = new MOAttributeImpl("reason", MOPrimitive.SHORT);
		reason.setDBName(SecurityStorage.ATTRIBUTE_REASON);
		for (MOAttributeImpl column : List.of(group, object, role, reason)) {
			column.setMandatory(true);
			type.addAttribute(column);
		}
		type.setPrimaryKey(group, object, role, reason);
		return type;
	}

	/**
	 * Suite running the test on each configured database.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(DatabaseTestSetup.getDBTest(TestSecurityStorage.class,
			ClusterManagerSetup.setupClusterManager(DefaultTestFactory.INSTANCE)));
	}

}
