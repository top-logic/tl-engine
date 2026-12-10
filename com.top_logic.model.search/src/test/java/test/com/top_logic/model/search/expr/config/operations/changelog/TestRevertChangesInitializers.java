/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations.changelog;

import java.util.Collection;
import java.util.List;

import junit.framework.Test;

import org.junit.Assume;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.util.ResKey;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.initializer.TLObjectInitializer;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test that {@code revertChanges()} restores the recorded state of an object whose deletion it
 * reverts without running its {@link TLObjectInitializer}s, while the initializers of objects the
 * same script creates run.
 *
 * <p>
 * The test uses the model <code>TestRevertChangesInitializers.model.xml</code>: the initializer of
 * an {@code Item} adds a {@code Companion} to its {@code companions} and sets its {@code value} to
 * {@link #INITIAL}.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestRevertChangesInitializers extends AbstractSearchExpressionTest {

	private static final String MODULE = "TestRevertChangesInitializers";

	private static final String ITEM = "Item";

	private static final String COMPANION = "Companion";

	private static final String NAME = "name";

	private static final String VALUE = "value";

	private static final String COMPANIONS = "companions";

	private static final String INITIAL = "initial";

	private static final String CHANGED = "changed";

	/**
	 * Reverts the given change sets and creates a new {@link #ITEM} named <code>b</code> in the same
	 * transaction.
	 */
	private static final String REVERT_AND_CREATE = "changes -> {"
		+ " revertChanges($changes);"
		+ " item = new(`" + MODULE + ":" + ITEM + "`);"
		+ " $item.set(`" + MODULE + ":" + ITEM + "#" + NAME + "`, 'b');"
		+ " $item;"
		+ "}";

	private static final String LATEST_CHANGE = "changeLog(null, 1)";

	private KnowledgeBase _kb;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_kb = PersistencyLayer.getKnowledgeBase();
	}

	@Override
	protected void tearDown() throws Exception {
		deleteAll(ITEM);
		// Companions not reached through the composition of an item.
		deleteAll(COMPANION);
		_kb = null;
		super.tearDown();
	}

	public void testRevertDeletionAndCreate() throws Exception {
		TLObject deleted;
		try (Transaction tx = _kb.beginTransaction(ResKey.text("create"))) {
			deleted = DynamicModelService.getFactoryFor(MODULE).createObject(type(ITEM));
			deleted.tUpdateByName(NAME, "a");
			tx.commit();
		}
		Assume.assumeTrue("The change log needs a versioned knowledge base.", hasHistory(deleted));
		assertEquals(INITIAL, deleted.tValueByName(VALUE));
		assertEquals(1, companions(deleted).size());
		assertEquals(1, allCompanions().size());

		try (Transaction tx = _kb.beginTransaction(ResKey.text("change"))) {
			deleted.tUpdateByName(VALUE, CHANGED);
			tx.commit();
		}
		HistoryManager history = _kb.getHistoryManager();
		TLObject historic = WrapperHistoryUtils.getWrapper(history.getRevision(history.getLastRevision()), deleted);
		delete(deleted);
		assertEquals(0, allCompanions().size());

		Collection<?> deletion = (Collection<?>) execute(search(LATEST_CHANGE));
		assertEquals(1, deletion.size());
		assertTrue(deletion.iterator().next() instanceof ChangeSet);

		TLObject created;
		try (Transaction tx = _kb.beginTransaction(ResKey.text("revert"))) {
			created = (TLObject) execute(search(REVERT_AND_CREATE), deletion);
			tx.commit();
		}

		TLObject restored = WrapperHistoryUtils.getCurrent(historic);
		assertNotNull(restored);
		assertTrue(restored.tValid());
		assertEquals("a", restored.tValueByName(NAME));
		assertEquals(CHANGED, restored.tValueByName(VALUE));
		assertEquals(1, companions(restored).size());

		assertEquals("b", created.tValueByName(NAME));
		assertEquals(INITIAL, created.tValueByName(VALUE));
		assertEquals(1, companions(created).size());

		// The initializer ran once, for the created item.
		assertEquals(2, allCompanions().size());
	}

	private void deleteAll(String typeName) {
		List<TLObject> objects = MetaElementUtil.getAllDirectInstancesOf(type(typeName), TLObject.class);
		if (objects.isEmpty()) {
			return;
		}
		try (Transaction tx = _kb.beginTransaction(ResKey.text("cleanup"))) {
			KBUtils.deleteAll(objects);
			tx.commit();
		}
	}

	private static List<TLObject> allCompanions() {
		return MetaElementUtil.getAllDirectInstancesOf(type(COMPANION), TLObject.class);
	}

	private static Collection<?> companions(TLObject item) {
		return (Collection<?>) item.tValueByName(COMPANIONS);
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(MODULE + ":" + name);
	}

	public static Test suite() {
		return suite(TestRevertChangesInitializers.class);
	}

}
