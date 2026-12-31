/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.KBTestUtils;

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.DataObjectException;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.identifier.DefaultObjectKey;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOReference.HistoryType;
import com.top_logic.dob.sql.DBTableMetaObject;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.event.Modification;
import com.top_logic.knowledge.service.event.ModificationListener;
import com.top_logic.knowledge.service.event.PendingChanges;

/**
 * Test case for the {@link PendingChanges} handed to a {@link ModificationListener}.
 */
@SuppressWarnings("javadoc")
public class TestPendingChanges extends AbstractDBKnowledgeBaseTest {

	private static final String FLEX_ATTRIBUTE = "flex";

	private static final String SOURCE = DBKnowledgeAssociation.REFERENCE_SOURCE_NAME;

	private static final String DESTINATION = DBKnowledgeAssociation.REFERENCE_DEST_NAME;

	private InspectingListener _listener;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_listener = new InspectingListener();
		kb().addModificationListener(_listener);
	}

	@Override
	protected void tearDown() throws Exception {
		kb().removeModificationListener(_listener);
		_listener = null;
		super.tearDown();
	}

	/**
	 * Commits the given transaction and runs the given inspection on the {@link PendingChanges}
	 * of the commit.
	 */
	private void commitInspecting(Transaction tx, Consumer<PendingChanges> inspection) throws Throwable {
		_listener.inspect(inspection);
		commit(tx);
		_listener.check();
	}

	public void testGroupedByTable() throws Throwable {
		Transaction createTx = begin();
		KnowledgeObject b1 = newB("b1");
		KnowledgeObject c1 = newC("c1");
		commitInspecting(createTx, changes -> {
			MetaObject bTable = b1.tTable();
			MetaObject cTable = c1.tTable();
			assertEquals(set(bTable, cTable), changes.getTables());
			assertEquals(list(b1), changes.getCreated(bTable));
			assertEquals(list(c1), changes.getCreated(cTable));
			assertEquals(Collections.emptyList(), changes.getUpdated(bTable));
			assertEquals(Collections.emptyList(), changes.getRemoved(cTable));
			assertEquals(set(b1.tId(), c1.tId()), changes.getCreated().keySet());
			assertTrue(changes.getUpdated().isEmpty());
			assertTrue(changes.getRemoved().isEmpty());
		});

		Transaction changeTx = begin();
		setA2(b1, "a2");
		c1.delete();
		KnowledgeObject b2 = newB("b2");
		commitInspecting(changeTx, changes -> {
			MetaObject bTable = b1.tTable();
			MetaObject cTable = c1.tTable();
			assertEquals(set(bTable, cTable), changes.getTables());
			assertEquals(list(b2), changes.getCreated(bTable));
			assertEquals(list(b1), changes.getUpdated(bTable));
			assertEquals(Collections.emptyList(), changes.getRemoved(bTable));
			assertEquals(Collections.emptyList(), changes.getCreated(cTable));
			assertEquals(Collections.emptyList(), changes.getUpdated(cTable));
			assertEquals(list(c1), changes.getRemoved(cTable));
		});
	}

	public void testChangedAttributes() throws Throwable {
		Transaction createTx = begin();
		KnowledgeObject b1 = newB("a1-old");
		setA2(b1, "a2-old");
		commit(createTx);

		Transaction changeTx = begin();
		setA1(b1, "a1-new");
		setA2(b1, "a2-intermediate");
		setA2(b1, "a2-old");
		commitInspecting(changeTx, changes -> {
			assertEquals(set(A1_NAME), changes.getChangedAttributes(b1));
			assertTrue(changes.isChanged(b1, A1_NAME));
			assertFalse("Attribute set back to its committed value reported as changed.",
				changes.isChanged(b1, A2_NAME));
			assertEquals("a1-old", changes.getCommittedValue(b1, A1_NAME));
			assertEquals("a2-old", changes.getCommittedValue(b1, A2_NAME));
		});
		assertEquals("a1-new", b1.getAttributeValue(A1_NAME));
	}

	public void testAllValuesSetBack() throws Throwable {
		Transaction createTx = begin();
		KnowledgeObject b1 = newB("a1-old");
		commit(createTx);

		Transaction changeTx = begin();
		setA1(b1, "a1-new");
		setA1(b1, "a1-old");
		commitInspecting(changeTx, changes -> {
			assertTrue(changes.getUpdated().containsKey(b1.tId()));
			assertEquals(Collections.emptySet(), changes.getChangedAttributes(b1));
		});
	}

	public void testFlexAttribute() throws Throwable {
		Transaction createTx = begin();
		KnowledgeObject e1 = newE("e1");
		e1.setAttributeValue(FLEX_ATTRIBUTE, "flex-old");
		KnowledgeObject e2 = newE("e2");
		e2.setAttributeValue(FLEX_ATTRIBUTE, "flex-old");
		commit(createTx);

		Transaction changeTx = begin();
		e1.setAttributeValue(FLEX_ATTRIBUTE, "flex-new");
		e2.setAttributeValue(FLEX_ATTRIBUTE, "flex-intermediate");
		e2.setAttributeValue(FLEX_ATTRIBUTE, "flex-old");
		setA2(e2, "a2");
		commitInspecting(changeTx, changes -> {
			assertEquals(set(FLEX_ATTRIBUTE), changes.getChangedAttributes(e1));
			assertEquals("flex-old", changes.getCommittedValue(e1, FLEX_ATTRIBUTE));
			assertNull("Flexible attribute without value.", changes.getCommittedValue(e1, "no-such-flex"));

			assertEquals("Flexible attribute set back to its committed value reported as changed.",
				set(A2_NAME), changes.getChangedAttributes(e2));
		});
		assertEquals("flex-new", e1.getAttributeValue(FLEX_ATTRIBUTE));
	}

	public void testFlexAttributeRemoved() throws Throwable {
		Transaction createTx = begin();
		KnowledgeObject e1 = newE("e1");
		e1.setAttributeValue(FLEX_ATTRIBUTE, "flex-old");
		commit(createTx);

		Transaction changeTx = begin();
		e1.setAttributeValue(FLEX_ATTRIBUTE, null);
		commitInspecting(changeTx, changes -> {
			assertEquals(set(FLEX_ATTRIBUTE), changes.getChangedAttributes(e1));
			assertEquals("flex-old", changes.getCommittedValue(e1, FLEX_ATTRIBUTE));
		});
	}

	public void testCommittedValueOfRemoved() throws Throwable {
		Transaction createTx = begin();
		KnowledgeObject b1 = newB("a1-old");
		KnowledgeObject e1 = newE("e1");
		e1.setAttributeValue(FLEX_ATTRIBUTE, "flex-old");
		commit(createTx);

		Transaction deleteTx = begin();
		setA1(b1, "a1-new");
		b1.delete();
		e1.delete();
		commitInspecting(deleteTx, changes -> {
			assertEquals(set(b1.tId(), e1.tId()), changes.getRemoved().keySet());
			assertEquals("a1-old", changes.getCommittedValue(b1, A1_NAME));
			assertEquals("flex-old", changes.getCommittedValue(e1, FLEX_ATTRIBUTE));
			try {
				changes.getChangedAttributes(b1);
				fail("Changed attributes of a removed item.");
			} catch (IllegalArgumentException ex) {
				// Expected.
			}
		});
	}

	public void testNoCommittedValueOfCreated() throws Throwable {
		Transaction createTx = begin();
		KnowledgeObject b1 = newB("b1");
		commitInspecting(createTx, changes -> {
			try {
				changes.getCommittedValue(b1, A1_NAME);
				fail("Committed value of an item created in the transaction.");
			} catch (IllegalArgumentException ex) {
				// Expected.
			}
		});
	}

	/**
	 * Only the link is removed, the objects it connects stay.
	 */
	public void testReferenceOfRemovedLink() throws Throwable {
		doTestReferenceOfRemovedLink(false);
		doTestReferenceOfRemovedLink(true);
	}

	private void doTestReferenceOfRemovedLink(boolean reload) throws Throwable {
		Transaction createTx = begin();
		ObjectKey sourceKey = newB("b1").tId();
		ObjectKey destKey = newD("d1").tId();
		ObjectKey linkKey = newLink(sourceKey, destKey).tId();
		commit(createTx);

		KnowledgeItem link = reload(reload, linkKey, sourceKey, destKey);

		Transaction deleteTx = begin();
		link.delete();
		commitInspecting(deleteTx, changes -> {
			assertEquals(set(linkKey), changes.getRemoved().keySet());
			assertReference(sourceKey, changes.getCommittedValue(link, SOURCE));
			assertReference(destKey, changes.getCommittedValue(link, DESTINATION));
			assertSame(resolve(sourceKey), changes.getCommittedValue(link, SOURCE));
			assertSame(resolve(destKey), changes.getCommittedValue(link, DESTINATION));
		});
	}

	/**
	 * The link is removed together with its destination.
	 */
	public void testReferenceToRemovedObject() throws Throwable {
		doTestReferenceToRemovedObject(false);
		doTestReferenceToRemovedObject(true);
	}

	private void doTestReferenceToRemovedObject(boolean reload) throws Throwable {
		Transaction createTx = begin();
		ObjectKey sourceKey = newB("b1").tId();
		ObjectKey destKey = newD("d1").tId();
		ObjectKey linkKey = newLink(sourceKey, destKey).tId();
		commit(createTx);

		KnowledgeItem link = reload(reload, linkKey, sourceKey, destKey);

		Transaction deleteTx = begin();
		link.delete();
		resolve(destKey).delete();
		commitInspecting(deleteTx, changes -> {
			assertEquals(set(linkKey, destKey), changes.getRemoved().keySet());
			assertReference(sourceKey, changes.getCommittedValue(link, SOURCE));

			KnowledgeItem dest = (KnowledgeItem) changes.getCommittedValue(link, DESTINATION);
			assertSame(changes.getRemoved().get(destKey), dest);
			assertEquals(destKey, dest.tId());
			assertEquals(D_NAME, dest.tTable().getName());
			assertEquals("d1", changes.getCommittedValue(dest, A1_NAME));
			assertFalse(dest.isAlive());
		});
	}

	/**
	 * A reference is set to another object, for all kinds of references stored by key (E) and by
	 * value (G).
	 */
	public void testChangedReference() throws Throwable {
		for (String table : new String[] { E_NAME, G_NAME }) {
			for (HistoryType historyType : HistoryType.values()) {
				for (boolean monomorphic : new boolean[] { true, false }) {
					for (boolean branchGlobal : new boolean[] { true, false }) {
						String reference = getReferenceAttr(monomorphic, historyType, branchGlobal);
						for (boolean reload : new boolean[] { false, true }) {
							doTestChangedReference(table, reference, historyType, reload);
						}
					}
				}
			}
		}
	}

	private void doTestChangedReference(String table, String reference, HistoryType historyType, boolean reload)
			throws Throwable {
		Transaction createTx = begin();
		ObjectKey targetKey = newD("old").tId();
		ObjectKey otherKey = newD("new").tId();
		commit(createTx);

		boolean historic = historyType == HistoryType.HISTORIC;
		Revision revision = createTx.getCommitRevision();
		KnowledgeItem oldTarget = historic ? inRevision(revision, resolve(targetKey)) : resolve(targetKey);
		ObjectKey oldKey = oldTarget.tId();

		Transaction setTx = begin();
		KnowledgeObject created = kb().createKnowledgeObject(table);
		setA1(created, "referrer");
		created.setAttributeValue(reference, oldTarget);
		ObjectKey referrerKey = created.tId();
		commit(setTx);

		KnowledgeItem referrer = reload(reload, referrerKey, targetKey, otherKey, oldKey);

		Transaction changeTx = begin();
		KnowledgeItem newTarget = historic ? inRevision(revision, resolve(otherKey)) : resolve(otherKey);
		referrer.setAttributeValue(reference, newTarget);
		String message = table + "." + reference + ", reload: " + reload;
		commitInspecting(changeTx, changes -> {
			assertEquals(message, set(reference), changes.getChangedAttributes(referrer));
			Object committed = changes.getCommittedValue(referrer, reference);
			assertReference(oldKey, committed);
			assertEquals(message, "old", value((KnowledgeItem) committed, A1_NAME));
			assertSame(message, newTarget, value(referrer, reference));
		});
	}

	/**
	 * A reference is set to another object, and the object referenced before is deleted.
	 */
	public void testChangedReferenceToRemovedObject() throws Throwable {
		for (String table : new String[] { E_NAME, G_NAME }) {
			for (String reference : new String[] { REFERENCE_CLEAR_POLICY_NAME, REFERENCE_DELETE_POLICY_NAME,
				REFERENCE_STABILISE_POLICY_NAME, REFERENCE_VETO_POLICY_NAME }) {
				doTestChangedReferenceToRemovedObject(table, reference, false);
				doTestChangedReferenceToRemovedObject(table, reference, true);
			}
		}
	}

	private void doTestChangedReferenceToRemovedObject(String table, String reference, boolean reload)
			throws Throwable {
		Transaction createTx = begin();
		ObjectKey targetKey = newD("old").tId();
		ObjectKey otherKey = newD("new").tId();
		KnowledgeObject created = kb().createKnowledgeObject(table);
		setA1(created, "referrer");
		created.setAttributeValue(reference, resolve(targetKey));
		ObjectKey referrerKey = created.tId();
		commit(createTx);

		KnowledgeItem referrer = reload(reload, referrerKey, targetKey, otherKey);

		Transaction changeTx = begin();
		referrer.setAttributeValue(reference, resolve(otherKey));
		resolve(targetKey).delete();
		String message = table + "." + reference + ", reload: " + reload;
		commitInspecting(changeTx, changes -> {
			assertEquals(message, set(targetKey), changes.getRemoved().keySet());
			KnowledgeItem committed = (KnowledgeItem) changes.getCommittedValue(referrer, reference);
			assertSame(message, changes.getRemoved().get(targetKey), committed);
			assertEquals(message, targetKey, committed.tId());
			assertEquals(message, "old", changes.getCommittedValue(committed, A1_NAME));
		});
	}

	public void testReferenceWithoutValue() throws Throwable {
		for (String table : new String[] { E_NAME, G_NAME }) {
			Transaction createTx = begin();
			KnowledgeObject target = newD("target");
			KnowledgeObject updated = kb().createKnowledgeObject(table);
			setA1(updated, "updated");
			KnowledgeObject removed = kb().createKnowledgeObject(table);
			setA1(removed, "removed");
			commit(createTx);

			Transaction changeTx = begin();
			updated.setAttributeValue(REFERENCE_POLY_CUR_GLOBAL_NAME, target);
			removed.delete();
			commitInspecting(changeTx, changes -> {
				assertNull(changes.getCommittedValue(updated, REFERENCE_POLY_CUR_GLOBAL_NAME));
				assertNull(changes.getCommittedValue(removed, REFERENCE_POLY_CUR_GLOBAL_NAME));
			});
		}
	}

	/**
	 * The key of a referenced object can be read without loading the object, and the referenced
	 * objects of many items can be loaded at once.
	 */
	public void testReferencedKeyWithoutLoading() throws Throwable {
		Transaction createTx = begin();
		ObjectKey source1 = newB("b1").tId();
		ObjectKey source2 = newB("b2").tId();
		ObjectKey destKey = newD("d1").tId();
		ObjectKey link1Key = newLink(source1, destKey).tId();
		ObjectKey link2Key = newLink(source2, destKey).tId();
		commit(createTx);

		KBTestUtils.clearCache(kb());
		KnowledgeItem link1 = resolve(link1Key);
		KnowledgeItem link2 = resolve(link2Key);

		Transaction deleteTx = begin();
		link1.delete();
		link2.delete();
		commitInspecting(deleteTx, changes -> {
			List<ObjectKey> keys = new ArrayList<>();
			for (KnowledgeItem link : changes.getRemoved(link1.tTable())) {
				keys.add(kb().withoutModifications(() -> link.getReferencedKey(SOURCE)));
			}
			assertEquals(set(source1, source2), toSet(keys));
			assertFalse("Reading the key loads the object.", KBTestUtils.isLoaded(kb(), source1));
			assertFalse("Reading the key loads the object.", KBTestUtils.isLoaded(kb(), source2));

			List<KnowledgeItem> sources = KBUtils.bulkLoad(kb(), keys);
			assertEquals(2, sources.size());
			assertTrue(sources.contains(changes.getCommittedValue(link1, SOURCE)));
			assertTrue(sources.contains(changes.getCommittedValue(link2, SOURCE)));
		});
	}

	/**
	 * A reference that cannot be resolved is logged and does not break the commit.
	 */
	public void testUnresolvableReference() throws Throwable {
		Transaction createTx = begin();
		ObjectKey sourceKey = newB("b1").tId();
		ObjectKey destKey = newD("d1").tId();
		ObjectKey linkKey = newLink(sourceKey, destKey).tId();
		commit(createTx);

		deleteRow(destKey);
		KBTestUtils.clearCache(kb());
		KnowledgeItem link = resolve(linkKey);

		Transaction deleteTx = begin();
		link.delete();
		commitInspecting(deleteTx, changes -> {
			assertNull(changes.getCommittedValue(link, DESTINATION));
			assertReference(sourceKey, changes.getCommittedValue(link, SOURCE));
		});
		assertNull(resolve(linkKey));
	}

	/**
	 * Damages the data by removing the row of the given object without the knowledge base.
	 */
	private void deleteRow(ObjectKey key) throws SQLException {
		ConnectionPool pool = kb().getConnectionPool();
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			DBHelper sqlDialect = pool.getSQLDialect();
			String table = ((DBTableMetaObject) key.getObjectType()).getDBName();
			try (PreparedStatement statement = connection.prepareStatement("DELETE FROM " + sqlDialect.tableRef(table)
				+ " WHERE " + sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ?")) {
				IdentifierUtil.setId(statement, 1, key.getObjectName());
				assertEquals(1, statement.executeUpdate());
			}
			connection.commit();
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * The item with the given key. If requested, it is loaded from the database, and the given other
	 * items are not in memory.
	 */
	private KnowledgeItem reload(boolean reload, ObjectKey key, ObjectKey... others) {
		if (reload) {
			KBTestUtils.clearCache(kb());
		}
		KnowledgeItem result = resolve(key);
		if (reload) {
			for (ObjectKey other : others) {
				assertFalse(KBTestUtils.isLoaded(kb(), other));
			}
		}
		return result;
	}

	private KnowledgeItem newLink(ObjectKey sourceKey, ObjectKey destKey) throws DataObjectException {
		return newAB((KnowledgeObject) resolve(sourceKey), (KnowledgeObject) resolve(destKey));
	}

	private KnowledgeItem resolve(ObjectKey key) {
		// A key of the knowledge base keeps a reference to its item, which bypasses the cache.
		return kb().resolveObjectKey(new DefaultObjectKey(key.getBranchContext(),
			key.getHistoryContext(), key.getObjectType(), key.getObjectName()));
	}

	private static Object value(KnowledgeItem item, String attribute) {
		return item.getAttributeValue(attribute);
	}

	private static void assertReference(ObjectKey expected, Object value) {
		assertInstanceof(value, KnowledgeItem.class);
		assertEquals(expected, ((KnowledgeItem) value).tId());
	}

	/**
	 * {@link ModificationListener} running an inspection of the {@link PendingChanges} of the next
	 * commit.
	 */
	private static class InspectingListener implements ModificationListener {

		private Consumer<PendingChanges> _inspection;

		private boolean _inspected;

		private Throwable _failure;

		/**
		 * Runs the given inspection in the next commit.
		 */
		void inspect(Consumer<PendingChanges> inspection) {
			_inspection = inspection;
			_inspected = false;
			_failure = null;
		}

		/**
		 * Reports the failure of the last inspection.
		 */
		void check() throws Throwable {
			assertTrue("Listener was not called.", _inspected);
			if (_failure != null) {
				throw _failure;
			}
		}

		@Override
		public Modification createModification(KnowledgeBase kb, CommitActions commitActions,
				PendingChanges changes) {
			Consumer<PendingChanges> inspection = _inspection;
			if (inspection != null) {
				_inspection = null;
				_inspected = true;
				try {
					inspection.accept(changes);
				} catch (Throwable ex) {
					_failure = ex;
				}
			}
			return Modification.NONE;
		}

		@Override
		public Modification notifyUpcomingDeletion(KnowledgeBase kb, CommitActions commitActions,
				KnowledgeItem item) {
			return Modification.NONE;
		}
	}

	public static Test suite() {
		return suite(TestPendingChanges.class);
	}

}
