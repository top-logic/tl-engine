/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.meta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import junit.framework.Test;

import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.dob.identifier.DefaultObjectKey;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.changelog.ChangeLogBuilder;
import com.top_logic.element.changelog.ChangeSetReverter;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.event.ChangeSetReader;
import com.top_logic.knowledge.event.CommitEvent;
import com.top_logic.knowledge.event.DefaultEventWriter;
import com.top_logic.knowledge.event.EventWriter;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.event.PendingChanges;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.initializer.TLObjectInitializer;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test that the {@link TLObjectInitializer}s do not run for objects that are
 * {@link PendingChanges#isReplayed(ObjectKey) re-created from recorded changes}.
 */
@SuppressWarnings("javadoc")
public class TestReplayWithoutInitializers extends TestWithModelExtension {

	private static final String MODULE = TestReplayWithoutInitializers.class.getName();

	private static final String MAIN = "Main";

	private static final String COMPANION = "Companion";

	private static final String CODE = "code";

	private static final String VALUE = "value";

	private static final String COMPANIONS = "companions";

	private static final String INITIAL = "initial";

	private static final String CHANGED = "changed";

	/**
	 * Number of calls of {@link Init} since the last {@link #setUp()}.
	 */
	static int INIT_CALLS;

	private TLModule _module;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_module = TLModelUtil.findModule(MODULE);
		INIT_CALLS = 0;
	}

	@Override
	protected void tearDown() throws Exception {
		List<TLObject> remaining = new ArrayList<>();
		remaining.addAll(MetaElementUtil.getAllDirectInstancesOf(type(MAIN), TLObject.class));
		remaining.addAll(MetaElementUtil.getAllDirectInstancesOf(type(COMPANION), TLObject.class));
		if (!remaining.isEmpty()) {
			delete(remaining.toArray(TLObject[]::new));
		}
		super.tearDown();
	}

	public void testInitializerOnCreate() {
		TLObject main = create("a");
		assertEquals(1, INIT_CALLS);
		assertEquals(INITIAL, main.tValueByName(VALUE));
		assertEquals(1, companions(main).size());
		assertEquals(1, allCompanions().size());
	}

	public void testRevertDeletion() {
		ObjectKey key = createChangeDelete("a");
		Revision beforeDelete = lastRevision(-1);
		Revision afterDelete = lastRevision(0);

		KBUtils.revert(_kb, afterDelete, history().getTrunk(), beforeDelete, history().getTrunk());

		assertRestored(key);
		assertInitializerOnNewCreate();
	}

	public void testRevertDeletionWithoutReplayWriter() {
		ObjectKey key = createChangeDelete("a");
		Revision beforeDelete = lastRevision(-1);
		Revision afterDelete = lastRevision(0);

		// A writer that does not replay recorded changes runs the initializers of created objects.
		try (ChangeSetReader reader = _kb.getDiffReader(afterDelete, history().getTrunk(), beforeDelete,
			history().getTrunk(), false);
				EventWriter writer = new DefaultEventWriter(_kb)) {
			while (true) {
				com.top_logic.knowledge.event.ChangeSet cs = reader.read();
				if (cs == null) {
					break;
				}
				writer.write(cs);
			}
			long revision = history().getLastRevision() + 1;
			com.top_logic.knowledge.event.ChangeSet commit = new com.top_logic.knowledge.event.ChangeSet(revision);
			commit.setCommit(new CommitEvent(revision, ThreadContextManager.getSubSession().getContextId(),
				System.currentTimeMillis(), I18NConstants.SYNTHESIZED_COMMIT_DURING_REPLAY));
			writer.write(commit);
		}

		TLObject main = resolve(key);
		assertTrue(main.tValid());
		assertEquals(1, INIT_CALLS);
		assertEquals(2, companions(main).size());
	}

	public void testRevertValueChange() {
		TLObject main = create("a");
		Revision beforeChange = lastRevision(0);
		update(main, VALUE, CHANGED);
		Revision afterChange = lastRevision(0);
		INIT_CALLS = 0;

		KBUtils.revert(_kb, afterChange, history().getTrunk(), beforeChange, history().getTrunk());

		assertEquals(INITIAL, main.tValueByName(VALUE));
		assertEquals(0, INIT_CALLS);
		assertEquals(1, companions(main).size());
		assertEquals(1, allCompanions().size());
	}

	public void testRevertDeletionChecksConstraints() {
		ObjectKey key = createChangeDelete("a");
		Revision beforeDelete = lastRevision(-1);
		Revision afterDelete = lastRevision(0);
		TLObject other = create("a");
		INIT_CALLS = 0;

		try {
			KBUtils.revert(_kb, afterDelete, history().getTrunk(), beforeDelete, history().getTrunk());
			fail("Reverting the deletion violates the unique constraint of '" + CODE + "'.");
		} catch (RuntimeException ex) {
			assertTrue("Revert must fail with a constraint violation: " + ex, isConstraintViolation(ex));
		}

		TLObject notRestored = resolve(key);
		assertTrue(notRestored == null || !notRestored.tValid());
		assertTrue(other.tValid());
		assertEquals(0, INIT_CALLS);
		assertEquals(1, allCompanions().size());
	}

	public void testRevertDeletionChangeSet() {
		ObjectKey key = createChangeDelete("a");
		Revision afterDelete = lastRevision(0);

		List<?> problems = ChangeSetReverter.revert(_kb, changeAt(afterDelete), false);

		assertEquals(List.of(), problems);
		assertRestored(key);
		assertInitializerOnNewCreate();
	}

	public void testRevertDeletionChangeSets() {
		ObjectKey key = createChangeDelete("a");
		Revision afterDelete = lastRevision(0);

		List<?> problems = ChangeSetReverter.revertAll(_kb, List.of(changeAt(afterDelete)),
			I18NConstants.SYNTHESIZED_COMMIT_DURING_REPLAY);

		assertEquals(List.of(), problems);
		assertRestored(key);
		assertInitializerOnNewCreate();
	}

	public void testRevertDeletionInTransactionWithCreations() {
		ObjectKey key = createChangeDelete("a");
		ChangeSet deletion = changeAt(lastRevision(0));

		TLObject before;
		TLObject after;
		try (Transaction tx = beginTX()) {
			before = newObject(MAIN);
			before.tUpdateByName(CODE, "b");
			List<?> problems = ChangeSetReverter.revertAll(List.of(deletion));
			assertEquals(List.of(), problems);
			after = newObject(MAIN);
			after.tUpdateByName(CODE, "c");
			tx.commit();
		}

		TLObject restored = resolve(key);
		assertNotNull(restored);
		assertTrue(restored.tValid());
		assertEquals(CHANGED, restored.tValueByName(VALUE));
		assertEquals(1, companions(restored).size());

		assertEquals(2, INIT_CALLS);
		assertEquals(INITIAL, before.tValueByName(VALUE));
		assertEquals(1, companions(before).size());
		assertEquals(INITIAL, after.tValueByName(VALUE));
		assertEquals(1, companions(after).size());
		assertEquals(3, allCompanions().size());
	}

	public void testRevertDeletionAroundEarlyRun() {
		ObjectKey key = createChangeDelete("a");
		ChangeSet deletion = changeAt(lastRevision(0));

		TLObject before;
		try (Transaction tx = beginTX()) {
			before = newObject(MAIN);
			before.tUpdateByName(CODE, "b");
			_kb.runModificationListeners();
			assertEquals(1, INIT_CALLS);

			assertEquals(List.of(), ChangeSetReverter.revertAll(List.of(deletion)));
			_kb.runModificationListeners();
			assertEquals(1, INIT_CALLS);

			before.tUpdateByName(CODE, "c");
			tx.commit();
		}

		assertEquals(1, INIT_CALLS);
		assertEquals(1, companions(before).size());
		TLObject restored = resolve(key);
		assertEquals(CHANGED, restored.tValueByName(VALUE));
		assertEquals(1, companions(restored).size());
		assertEquals(2, allCompanions().size());
	}

	public void testRollbackOfRevertDeletion() {
		ObjectKey key = createChangeDelete("a");
		ChangeSet deletion = changeAt(lastRevision(0));

		try (Transaction tx = beginTX()) {
			List<?> problems = ChangeSetReverter.revertAll(List.of(deletion));
			assertEquals(List.of(), problems);
			tx.rollback(null);
		}

		TLObject notRestored = resolve(key);
		assertTrue(notRestored == null || !notRestored.tValid());
		assertEquals(0, INIT_CALLS);
		assertEquals(0, allCompanions().size());

		assertInitializerOnNewCreate();
	}

	public void testOpenReplaySectionEndsWithTransaction() {
		try (Transaction tx = beginTX()) {
			// Left open on purpose: the rollback ends it.
			_kb.beginReplay();
			tx.rollback(null);
		}

		assertInitializerOnNewCreate();
	}

	public void testReplaySectionWithoutTransaction() {
		try {
			_kb.beginReplay();
			fail("A replay section needs a transaction.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
	}

	/**
	 * Creates an object, changes its value and deletes it together with its companion in three
	 * commits.
	 *
	 * @return The key of the deleted object.
	 */
	private ObjectKey createChangeDelete(String code) {
		TLObject main = create(code);
		assertEquals(1, INIT_CALLS);
		update(main, VALUE, CHANGED);
		ObjectKey key = main.tId();
		delete(main);
		assertFalse(main.tValid());
		assertEquals(0, allCompanions().size());
		INIT_CALLS = 0;
		return key;
	}

	private void assertRestored(ObjectKey key) {
		TLObject main = resolve(key);
		assertNotNull(main);
		assertTrue(main.tValid());
		assertEquals(CHANGED, main.tValueByName(VALUE));
		assertEquals(0, INIT_CALLS);
		assertEquals(1, companions(main).size());
		assertEquals(1, allCompanions().size());
	}

	private void assertInitializerOnNewCreate() {
		TLObject created = create("b");
		assertEquals(1, INIT_CALLS);
		assertEquals(INITIAL, created.tValueByName(VALUE));
		assertEquals(1, companions(created).size());
	}

	private ChangeSet changeAt(Revision revision) {
		Collection<ChangeSet> log = new ChangeLogBuilder(_kb, ModelService.getApplicationModel()).build();
		for (ChangeSet cs : log) {
			if (cs.getRevision().getCommitNumber() == revision.getCommitNumber()) {
				return cs;
			}
		}
		fail("No change set for revision " + revision + ".");
		return null;
	}

	/**
	 * The revision that is the given number of commits before the last commit.
	 */
	private Revision lastRevision(int offset) {
		return history().getRevision(history().getLastRevision() + offset);
	}

	private static boolean isConstraintViolation(Throwable ex) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			if (cause instanceof I18NRuntimeException i18n
				&& com.top_logic.util.model.I18NConstants.CONSTRAINTS_VIOLATED.equals(i18n.getErrorKey())) {
				return true;
			}
		}
		return false;
	}

	private HistoryManager history() {
		return _kb.getHistoryManager();
	}

	private TLObject resolve(ObjectKey key) {
		ObjectKey current =
			new DefaultObjectKey(key.getBranchContext(), Revision.CURRENT_REV, key.getObjectType(), key.getObjectName());
		KnowledgeItem item = _kb.resolveObjectKey(current);
		return item == null ? null : item.getWrapper();
	}

	private List<TLObject> allCompanions() {
		return MetaElementUtil.getAllDirectInstancesOf(type(COMPANION), TLObject.class);
	}

	private static Collection<?> companions(TLObject main) {
		return (Collection<?>) main.tValueByName(COMPANIONS);
	}

	private TLObject create(String code) {
		try (Transaction tx = beginTX()) {
			TLObject result = newObject(MAIN);
			result.tUpdateByName(CODE, code);
			tx.commit();
			return result;
		}
	}

	private void update(TLObject object, String attribute, Object value) {
		try (Transaction tx = beginTX()) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	private TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(_module, name);
	}

	static TLObject newObject(String typeName) {
		TLClass type = (TLClass) TLModelUtil.findType(TLModelUtil.findModule(MODULE), typeName);
		return DynamicModelService.getFactoryFor(MODULE).createObject(type);
	}

	/**
	 * {@link TLObjectInitializer} creating a {@link TestReplayWithoutInitializers#COMPANION}, adding
	 * it to {@link TestReplayWithoutInitializers#COMPANIONS} and setting
	 * {@link TestReplayWithoutInitializers#VALUE}.
	 */
	public static class Init implements TLObjectInitializer {

		@Override
		public void initializeObject(TLObject object) {
			INIT_CALLS++;
			List<Object> companions = new ArrayList<>(companions(object));
			companions.add(newObject(COMPANION));
			object.tUpdateByName(COMPANIONS, companions);
			object.tUpdateByName(VALUE, INITIAL);
		}

	}

	public static Test suite() {
		return suite(new ModelExtensionTestSetup(TestReplayWithoutInitializers.class));
	}

}
