/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations.changelog;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Assume;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyTemplate;
import com.top_logic.element.changelog.ChangeSetRestriction;
import com.top_logic.element.changelog.ChangeSetReverter;
import com.top_logic.element.changelog.I18NConstants;
import com.top_logic.element.changelog.UnreadableValue;
import com.top_logic.element.changelog.model.Change;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.changelog.model.Creation;
import com.top_logic.element.changelog.model.Modification;
import com.top_logic.element.changelog.model.Update;
import com.top_logic.element.changelog.model.trans.TransientChangeSet;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.AnnotatedSearchExpression;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the change log and of the revert of changes with values that cannot be read
 * ({@link UnreadableValue}).
 *
 * <p>
 * The test uses the model <code>TestUnreadableChangeValues.model.xml</code>: the {@code script} of
 * an {@code Item} references the type {@link #REFERENCED}, which the test creates and deletes. The
 * access manager is active, since it analyzes the changed values in each commit.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestUnreadableChangeValues extends AbstractSearchExpressionTest {

	private static final String MODULE = "TestUnreadableChangeValues";

	private static final String ITEM = "Item";

	private static final String REFERENCED = "Referenced";

	private static final String NAME = "name";

	private static final String SCRIPT = "script";

	/** Source of a script that cannot be read after the type {@link #REFERENCED} is deleted. */
	private static final String BROKEN = "all(`" + MODULE + ":" + REFERENCED + "`)";

	private static final String FIRST = "x -> $x + 1";

	private static final String SECOND = "x -> $x + 2";

	@Override
	protected void setUp() throws Exception {
		Assume.assumeTrue("A knowledge base without history has no change log.",
			kb().getHistoryManager().hasHistory());

		super.setUp();
		commit(() -> TLModelUtil.addClass(TLModelUtil.findModule(MODULE), REFERENCED));
	}

	@Override
	protected void tearDown() throws Exception {
		commit(() -> KBUtils.deleteAll(items()));
		deleteReferencedType();
		super.tearDown();
	}

	/**
	 * A value that cannot be read is replaced by a marker at its place, all other values and changes
	 * are reported as usual.
	 */
	public void testChangeLog() throws Exception {
		TLObject item = createItem("a", FIRST);
		long rename = setName(item, "b");
		long toBroken = setScript(item, BROKEN);
		long fromBroken = setScript(item, SECOND);
		long lastRename = setName(item, "c");
		deleteReferencedType();

		Collection<?> log = (Collection<?>) execute(search("obj -> changeLog($obj)"), item);
		assertEquals(5, log.size());

		assertModification(change(rename), NAME, "a", "b");
		assertModification(change(lastRename), NAME, "b", "c");

		Modification breaking = modification(change(toBroken));
		assertEquals(FIRST, source(single(breaking.getOldValue())));
		assertUnreadable(breaking.getNewValue());

		Modification repairing = modification(change(fromBroken));
		assertUnreadable(repairing.getOldValue());
		assertEquals(SECOND, source(single(repairing.getNewValue())));
	}

	/**
	 * The creation and the deletion of an object with a value that cannot be read are reported.
	 */
	public void testChangeLogOfDeletionAndCreation() throws Exception {
		TLObject item = createItem("a", BROKEN);
		long creation = lastRevision();
		long deletion = commit(() -> item.tDelete());
		deleteReferencedType();

		assertTrue(single(change(creation).getChanges()) instanceof Creation);
		assertEquals(1, change(deletion).getChanges().size());
	}

	/**
	 * The marker has a label with the reason, also in TL-Script, and it is kept by the restriction to
	 * what a user may see and by the inversion of a change set.
	 */
	public void testMarker() throws Exception {
		TLObject item = createItem("a", BROKEN);
		long change = setScript(item, FIRST);
		deleteReferencedType();

		ChangeSet changeSet = change(change);
		UnreadableValue marker = assertUnreadable(modification(changeSet).getOldValue());

		String label = MetaLabelProvider.INSTANCE.getLabel(marker);
		String reason = Resources.getInstance().getString(marker.getReason());
		assertTrue("Reason names the missing type: " + reason, reason.contains(REFERENCED));
		assertTrue(label, label.contains(reason));
		assertEquals(Resources.getInstance().getString(I18NConstants.UNREADABLE_VALUE__REASON.fill(marker.getReason())),
			label);
		assertEquals(label, execute(search("cs -> $cs.get(`tl.changelog:ChangeSet#changes`)"
			+ ".flatMap(c -> $c.get(`tl.changelog:Update#modifications`))"
			+ ".flatMap(m -> $m.get(`tl.changelog:Modification#oldValue`)).toString()"), changeSet));

		Person root = PersonManager.getManager().getRoot();
		ChangeSet restricted = new ChangeSetRestriction(root).restrict(changeSet);
		assertFalse(restricted.getIncomplete());
		assertSame(marker, single(modification(restricted).getOldValue()));

		assertSame(marker, single(modification(changeSet.revert()).getNewValue()));
	}

	/**
	 * The revert to a value that cannot be read is refused.
	 */
	public void testRevertToUnreadableRefused() throws Exception {
		TLObject item = createItem("a", BROKEN);
		long change = commit(() -> {
			item.tUpdateByName(SCRIPT, FIRST);
			item.tUpdateByName(NAME, "b");
		});
		deleteReferencedType();
		long before = lastRevision();

		ChangeSet changeSet = change(change);
		assertRefused(() -> ChangeSetReverter.revert(kb(), changeSet, false));
		assertRefused(() -> ChangeSetReverter.revert(kb(), changeSet, true));
		assertRefused(() -> ChangeSetReverter.checkWritable(changeSet, PersonManager.getManager().getRoot()));

		assertEquals(before, lastRevision());
		assertEquals("b", item.tValueByName(NAME));
		assertEquals(FIRST, source(item.tValueByName(SCRIPT)));
	}

	/**
	 * If one of several change sets cannot be reverted, none of them is.
	 */
	public void testRevertAllRefusedCompletely() throws Exception {
		TLObject item = createItem("a", BROKEN);
		long change = setScript(item, FIRST);
		long healthy = setName(item, "b");
		deleteReferencedType();

		List<ChangeSet> changes = List.of(change(change), change(healthy));
		commit(() -> assertRefused(() -> ChangeSetReverter.revertAll(changes)));
		assertEquals("b", item.tValueByName(NAME));
		assertEquals(FIRST, source(item.tValueByName(SCRIPT)));

		commit(() -> assertRefused(() -> execute(search("cs -> revertChanges($cs)"), changes)));
		assertEquals("b", item.tValueByName(NAME));
	}

	/**
	 * A change of a deleted object is checked, if the same revert creates the object again.
	 */
	public void testRevertAllWithDeletionRefusedCompletely() throws Exception {
		TLObject item = createItem("a", BROKEN);
		long change = setScript(item, FIRST);
		long deletion = commit(() -> item.tDelete());
		deleteReferencedType();

		commit(() -> assertRefused(() -> ChangeSetReverter.revertAll(List.of(change(change), change(deletion)))));
		assertTrue(items().isEmpty());

		// Without the deletion, the revert has nothing to restore.
		assertEquals(1, ChangeSetReverter.revert(kb(), change(change), true).size());
	}

	/**
	 * The revert of the deletion of an object with a value that cannot be read is refused.
	 */
	public void testRevertDeletionRefused() throws Exception {
		TLObject item = createItem("a", BROKEN);
		long deletion = commit(() -> item.tDelete());
		deleteReferencedType();

		ChangeSet changeSet = change(deletion);
		assertRefused(() -> ChangeSetReverter.revert(kb(), changeSet, true));
		assertRefused(() -> ChangeSetReverter.checkWritable(changeSet, PersonManager.getManager().getRoot()));
		assertTrue(items().isEmpty());
	}

	/**
	 * A value that cannot be read is replaced by the readable value before it, after a confirmation.
	 */
	public void testRevertUnreadableNewValue() throws Exception {
		TLObject item = createItem("a", FIRST);
		long change = setScript(item, BROKEN);
		deleteReferencedType();

		assertRevertedWithConfirmation(item, change);
	}

	/**
	 * A current value that cannot be read is replaced by the revert of an earlier change, after a
	 * confirmation.
	 */
	public void testRevertUnreadableCurrentValue() throws Exception {
		TLObject item = createItem("a", FIRST);
		long change = setScript(item, SECOND);
		setScript(item, BROKEN);
		deleteReferencedType();

		assertRevertedWithConfirmation(item, change);
	}

	private void assertRevertedWithConfirmation(TLObject item, long change) throws Exception {
		long before = lastRevision();

		ResKey problem = single(ChangeSetReverter.revert(kb(), change(change), false));
		assertEquals(
			com.top_logic.element.changelog.model.I18NConstants.PROBLEM_UNREADABLE_VALUE_REPLACED__OBJ_PART_REASON_NEW
				.getKey(),
			problem.getKey());
		assertEquals(before, lastRevision());

		assertEquals(1, ChangeSetReverter.revert(kb(), change(change), true).size());
		assertEquals(before + 1, lastRevision());
		assertEquals(FIRST, source(item.tValueByName(SCRIPT)));
	}

	/**
	 * A script that was not changed in between is reverted without a conflict.
	 */
	public void testRevertReadableScript() throws Exception {
		TLObject item = createItem("a", FIRST);
		long change = setScript(item, SECOND);

		assertEquals(List.of(), ChangeSetReverter.revert(kb(), change(change), false));
		assertEquals(FIRST, source(item.tValueByName(SCRIPT)));
	}

	/**
	 * A script that was changed in between is a conflict.
	 */
	public void testRevertReadableScriptWithConflict() throws Exception {
		TLObject item = createItem("a", FIRST);
		long change = setScript(item, SECOND);
		setScript(item, "x -> $x + 3");

		assertEquals(1, ChangeSetReverter.revert(kb(), change(change), false).size());
	}

	/**
	 * A change set whose changes cannot be determined is not taken for a complete one without
	 * changes.
	 */
	public void testFailingInitializer() throws Exception {
		assertIncomplete(changeSet -> assertTrue(changeSet.getChanges().isEmpty()));
		assertIncomplete(changeSet -> assertIncompleteRefused(() -> ChangeSetReverter.revert(kb(), changeSet, true)));
		assertIncomplete(changeSet -> commit(
			() -> assertIncompleteRefused(() -> ChangeSetReverter.revertAll(List.of(changeSet)))));

		Person root = PersonManager.getManager().getRoot();
		assertIncomplete(
			changeSet -> assertIncompleteRefused(() -> ChangeSetReverter.checkWritable(changeSet, root)));
		assertIncomplete(changeSet -> {
			ChangeSet restricted = new ChangeSetRestriction(root).restrict(changeSet);
			assertTrue(restricted.getIncomplete());
			assertTrue(restricted.getChanges().isEmpty());
		});
		assertIncomplete(changeSet -> assertTrue(changeSet.revert().getIncomplete()));
	}

	/**
	 * Passes a change set with a failing initializer to the given access, and checks that the
	 * initializer is called once, its failure is logged, and the change set is incomplete then.
	 */
	private static void assertIncomplete(ThrowingConsumer<ChangeSet> access) throws Exception {
		AtomicInteger calls = new AtomicInteger();
		RuntimeException failure = new RuntimeException("Expected failure of the test.");
		TransientChangeSet changeSet = new TransientChangeSet(self -> {
			calls.incrementAndGet();
			throw failure;
		}, ChangeSet.CHANGES_ATTR);
		changeSet.setRevision(kb().getHistoryManager().getRevision(lastRevision()));
		changeSet.setDate(new Date());
		changeSet.setMessage(ResKey.text("change"));

		AssertNoErrorLogListener log = new AssertNoErrorLogListener(false);
		try {
			access.accept(changeSet);
			assertTrue(changeSet.getChanges().isEmpty());
			assertTrue(changeSet.getIncomplete());
			assertEquals(1, calls.get());

			LogEntry error = single(log.getAndClearLogEntries());
			assertSame(failure, error.getException().get());
		} finally {
			log.deactivate();
		}
	}

	private static void assertIncompleteRefused(ThrowingRunnable revert) throws Exception {
		assertRefused(I18NConstants.ERROR_REVERT_INCOMPLETE_CHANGE_SET__DATE, revert);
	}

	private static void assertRefused(ThrowingRunnable revert) throws Exception {
		String message = assertRefused(I18NConstants.ERROR_REVERT_UNREADABLE_VALUE__OBJECT_ATTRIBUTE_REASON, revert);
		assertTrue(message, message.contains(REFERENCED));
	}

	/**
	 * Checks that the given revert fails with the given error.
	 *
	 * @return The error message.
	 */
	private static String assertRefused(ResKeyTemplate expected, ThrowingRunnable revert) throws Exception {
		try {
			revert.run();
		} catch (TopLogicException ex) {
			assertEquals(expected.getKey(), ex.getErrorKey().getKey());
			return Resources.getInstance().getString(ex.getErrorKey());
		}
		throw new AssertionError("The revert must be refused.");
	}

	private static UnreadableValue assertUnreadable(Collection<?> value) {
		Object element = single(value);
		assertTrue("Expected a marker: " + element, element instanceof UnreadableValue);
		return (UnreadableValue) element;
	}

	private static void assertModification(ChangeSet changeSet, String attribute, Object oldValue, Object newValue) {
		Modification modification = modification(changeSet);
		assertEquals(attribute, modification.getPart().getName());
		assertEquals(oldValue, single(modification.getOldValue()));
		assertEquals(newValue, single(modification.getNewValue()));
	}

	private static String source(Object script) {
		return ((AnnotatedSearchExpression) script).getSource();
	}

	private static Modification modification(ChangeSet changeSet) {
		Change update = single(changeSet.getChanges());
		return single(((Update) update).getModifications());
	}

	private static <T> T single(Collection<? extends T> values) {
		assertEquals("Expected a single element: " + values, 1, values.size());
		return values.iterator().next();
	}

	private static ChangeSet change(long revision) throws Exception {
		return (ChangeSet) single((Collection<?>) execute(search("rev -> changeLog(null, 0, true, $rev, $rev)"),
			Double.valueOf(revision)));
	}

	private static TLObject createItem(String name, String script) throws Exception {
		commit(() -> {
			TLObject item = DynamicModelService.getFactoryFor(MODULE).createObject(itemType());
			item.tUpdateByName(NAME, name);
			item.tUpdateByName(SCRIPT, script);
		});
		return single(items());
	}

	private static long setName(TLObject item, String name) throws Exception {
		return commit(() -> item.tUpdateByName(NAME, name));
	}

	private static long setScript(TLObject item, String script) throws Exception {
		return commit(() -> item.tUpdateByName(SCRIPT, script));
	}

	private static void deleteReferencedType() throws Exception {
		TLType referenced = TLModelUtil.findModule(MODULE).getType(REFERENCED);
		if (referenced != null) {
			commit(() -> TLModelUtil.deleteRecursive(referenced));
		}
	}

	/**
	 * Performs the given change in a transaction of its own.
	 *
	 * @return The commit number of the change.
	 */
	private static long commit(ThrowingRunnable change) throws Exception {
		KnowledgeBase kb = kb();
		try (Transaction tx = kb.beginTransaction(ResKey.text("change"))) {
			change.run();
			tx.commit();
		}
		return lastRevision();
	}

	private static long lastRevision() {
		HistoryManager history = kb().getHistoryManager();
		return history.getLastRevision();
	}

	private static List<TLObject> items() {
		return MetaElementUtil.getAllDirectInstancesOf(itemType(), TLObject.class);
	}

	private static TLClass itemType() {
		return (TLClass) TLModelUtil.findType(MODULE + ":" + ITEM);
	}

	/**
	 * An action of the test that may fail with any exception.
	 */
	private interface ThrowingRunnable {
		void run() throws Exception;
	}

	/**
	 * An access of the test that may fail with any exception.
	 */
	private interface ThrowingConsumer<T> {
		void accept(T value) throws Exception;
	}

	public static Test suite() {
		return suite(TestUnreadableChangeValues.class,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			CommandGroupRegistry.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			BoundHelper.Module.INSTANCE);
	}

}
