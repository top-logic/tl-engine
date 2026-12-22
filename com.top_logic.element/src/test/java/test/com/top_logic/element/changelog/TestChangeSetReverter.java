/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.changelog;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.changelog.ChangeLogBuilder;
import com.top_logic.element.changelog.ChangeSetReverter;
import com.top_logic.element.changelog.I18NConstants;
import com.top_logic.element.changelog.SubtreeFilter;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.ModelFactory;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Tests for {@link ChangeSetReverter}.
 */
@SuppressWarnings("javadoc")
public class TestChangeSetReverter extends TestWithModelExtension {

	private static final String MODULE = "test.com.top_logic.element.changelog.TestSubtreeChangeLog";

	private static final String OWNER = "Owner";

	private static final String PART = "Part";

	private static final String PARTS = "parts";

	private static final String OWNER_REF = "owner";

	private TLModule _testModule;

	private TLClass _nodeType;

	private ModelFactory _factory;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		// Reuses the Node/children composition model defined for TestSubtreeChangeLog.
		extendApplicationModel(TestSubtreeChangeLog.class, "ext.model.xml");
		_testModule = TLModelUtil.findModule(MODULE);
		_nodeType = (TLClass) _testModule.getType("Node");
		_factory = DynamicModelService.getInstance().getFactory(_testModule);
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = beginTX()) {
			List<TLObject> instances = new ArrayList<>();
			for (TLClass clazz : _testModule.getClasses()) {
				instances.addAll(MetaElementUtil.getAllDirectInstancesOf(clazz, TLObject.class));
			}
			KBUtils.deleteAll(instances);
			_testModule.tDelete();
			tx.commit();
		}
		super.tearDown();
	}

	/**
	 * A rename inside the subtree is undone; the old name reappears.
	 */
	public void testRevertRenameInSubtree() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");

		Revision snapshot = currentRevision();

		rename(child, "child-modified");
		assertEquals("child-modified", child.tValueByName("name"));

		List<ResKey> problems = ChangeSetReverter.revertSubtreeTo(root, snapshot,
			com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);

		assertEquals("No problems expected for a clean revert.", List.of(), problems);
		assertEquals("child", child.tValueByName("name"));
	}

	/**
	 * A file that got another name is a change that is undone, even if its content is the same.
	 */
	public void testRevertRenamedFile() {
		TLObject root = createNode(null, "root");
		setFile(root, "one.txt");

		Revision snapshot = currentRevision();

		setFile(root, "renamed.txt");
		assertEquals("renamed.txt", ((BinaryData) root.tValueByName("file")).getName());

		List<ResKey> problems = ChangeSetReverter.revertSubtreeTo(root, snapshot,
			com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);

		assertEquals(List.of(), problems);
		assertEquals("one.txt", ((BinaryData) root.tValueByName("file")).getName());
	}

	private void setFile(TLObject node, String name) {
		try (Transaction tx = beginTX()) {
			node.tUpdateByName("file", BinaryDataFactory.createBinaryData(new byte[] { 1, 2, 3 }, "text/plain", name));
			tx.commit();
		}
	}

	/**
	 * A creation inside the subtree is undone; the created object no longer exists in head.
	 */
	public void testRevertCreationInSubtree() {
		TLObject root = createNode(null, "root");

		Revision snapshot = currentRevision();

		TLObject extra = createNode(root, "extra");
		assertTrue(extra.tValid());

		ChangeSetReverter.revertSubtreeTo(root, snapshot,
			com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);

		assertFalse("Created child must be gone after the subtree revert.", extra.tValid());
		Collection<?> remainingChildren = (Collection<?>) root.tValueByName("children");
		assertTrue("Root's children collection must be empty after revert.", remainingChildren.isEmpty());
	}

	/**
	 * Changes outside the subtree are not touched by the revert.
	 */
	public void testRevertLeavesSiblingTreeAlone() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");

		TLObject otherRoot = createNode(null, "other");
		TLObject otherChild = createNode(otherRoot, "otherChild");

		Revision snapshot = currentRevision();

		rename(child, "child-2");
		rename(otherChild, "otherChild-2");

		ChangeSetReverter.revertSubtreeTo(root, snapshot,
			com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);

		assertEquals("child", child.tValueByName("name"));
		assertEquals("Sibling tree must keep its post-snapshot modification.",
			"otherChild-2", otherChild.tValueByName("name"));
	}

	/**
	 * Reverting the subtree restores a node referenced through the opt-in reference {@code peers}
	 * and keeps the changes of a part of the opt-out composition {@code noise} and of an unrelated
	 * node.
	 */
	public void testRevertAnnotatedPeer() {
		TLObject root = createNode(null, "root");
		TLObject peer = createNode(null, "peer");
		TLObject noiseChild = createNoiseChild(root, "noise-child");
		TLObject unrelated = createNode(null, "unrelated");
		try (Transaction tx = beginTX()) {
			root.tUpdateByName("peers", List.of(peer));
			tx.commit();
		}

		Revision snapshot = currentRevision();

		rename(peer, "peer-2");
		rename(noiseChild, "noise-child-2");
		rename(unrelated, "unrelated-2");

		List<ResKey> problems = ChangeSetReverter.revertSubtreeTo(root, snapshot,
			com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);

		assertEquals(List.of(), problems);
		assertEquals("peer", peer.tValueByName("name"));
		assertEquals("noise-child-2", noiseChild.tValueByName("name"));
		assertEquals("unrelated-2", unrelated.tValueByName("name"));
	}

	/**
	 * Reverting the subtree of a member restores its {@code home} node (opt-in backward reference,
	 * the member is the root) and keeps the changes of a part of the opt-out composition
	 * {@code noise} and of an unrelated node.
	 */
	public void testRevertAnnotatedHome() {
		TLObject member = createNode(null, "member");
		TLObject home = createNode(null, "home");
		TLObject noiseChild = createNoiseChild(member, "noise-child");
		TLObject unrelated = createNode(null, "unrelated");
		try (Transaction tx = beginTX()) {
			home.tUpdateByName("homeMembers", List.of(member));
			tx.commit();
		}
		assertEquals(home, member.tValueByName("home"));

		Revision snapshot = currentRevision();

		rename(home, "home-2");
		rename(noiseChild, "noise-child-2");
		rename(unrelated, "unrelated-2");

		List<ResKey> problems = ChangeSetReverter.revertSubtreeTo(member, snapshot,
			com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);

		assertEquals(List.of(), problems);
		assertEquals("home", home.tValueByName("name"));
		assertEquals("noise-child-2", noiseChild.tValueByName("name"));
		assertEquals("unrelated-2", unrelated.tValueByName("name"));
	}

	/**
	 * Reverting the subtree of a container restores a part that was moved out of its composition
	 * stored in the rows of the parts ({@code inline-set-storage}) into another container.
	 */
	public void testRevertMoveOutOfInlineComposition() {
		TLClass ownerType = (TLClass) _testModule.getType(OWNER);
		TLClass partType = (TLClass) _testModule.getType(PART);
		TLObject a;
		TLObject b;
		TLObject x;
		try (Transaction tx = beginTX()) {
			a = _factory.createObject(ownerType, null);
			a.tUpdateByName("name", "a");
			b = _factory.createObject(ownerType, null);
			b.tUpdateByName("name", "b");
			x = _factory.createObject(partType, a);
			x.tUpdateByName("name", "x");
			a.tUpdateByName(PARTS, List.of(x));
			tx.commit();
		}

		Revision snapshot = currentRevision();

		try (Transaction tx = beginTX()) {
			a.tUpdateByName(PARTS, List.of());
			b.tUpdateByName(PARTS, List.of(x));
			tx.commit();
		}

		List<ResKey> problems = ChangeSetReverter.revertSubtreeTo(a, snapshot,
			com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);

		assertEquals("No problems (e.g. a value changed in between) expected when restoring the moved part.",
			List.of(), problems);
		assertEquals(Set.of(x), Set.copyOf((Collection<?>) a.tValueByName(PARTS)));
		assertEquals(Set.of(), Set.copyOf((Collection<?>) b.tValueByName(PARTS)));
		assertEquals(a, x.tValueByName(OWNER_REF));
	}

	private TLObject createNoiseChild(TLObject parent, String name) {
		try (Transaction tx = beginTX()) {
			TLObject node = _factory.createObject(_nodeType, parent);
			node.tUpdateByName("name", name);
			List<Object> current = new ArrayList<>((Collection<?>) parent.tValueByName("noise"));
			current.add(node);
			parent.tUpdateByName("noise", current);
			tx.commit();
			return node;
		}
	}

	/**
	 * No changes in the configured window yields no-op revert with no problems.
	 */
	public void testRevertWithNoChanges() {
		TLObject root = createNode(null, "root");

		Revision snapshot = currentRevision();

		List<ResKey> problems = ChangeSetReverter.revertSubtreeTo(root, snapshot,
			com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);

		assertEquals(List.of(), problems);
		assertEquals("root", root.tValueByName("name"));
	}

	/**
	 * {@link ChangeSetReverter#undoLast(TLObject, int, boolean)} reverts the newest real change.
	 */
	public void testUndoLast() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		rename(child, "child-1");
		rename(child, "child-2");

		List<ResKey> problems = ChangeSetReverter.undoLast(root, 0, true);
		assertEquals(List.of(), problems);

		// Most recent rename was "child-2", so undoLast brings us back to "child-1".
		assertEquals("child-1", child.tValueByName("name"));
	}

	/**
	 * A change committed with a literal (non-keyed) commit message - as produced by an
	 * application-specific undo button - must be revertible without failing while the change log is
	 * scanned for revert/redo markers (Ticket #29314).
	 */
	public void testUndoChangeWithLiteralCommitMessage() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");

		try (Transaction tx = _kb.beginTransaction(ResKey.text("Application specific change."))) {
			child.tUpdateByName("name", "child-renamed");
			tx.commit();
		}
		assertEquals("child-renamed", child.tValueByName("name"));

		List<ResKey> problems = ChangeSetReverter.undoLast(root, 0, true);
		assertEquals(List.of(), problems);
		assertEquals("child", child.tValueByName("name"));
	}

	/**
	 * Two calls to {@link ChangeSetReverter#undoLast(TLObject, int, boolean)} undo two
	 * consecutive real changes.
	 */
	public void testUndoLastTwice() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		rename(child, "child-1");
		rename(child, "child-2");

		ChangeSetReverter.undoLast(root, 0, true);
		assertEquals("child-1", child.tValueByName("name"));

		ChangeSetReverter.undoLast(root, 0, true);
		assertEquals("child", child.tValueByName("name"));
	}

	/**
	 * {@link ChangeSetReverter#redoLast(TLObject, int, boolean)} re-applies the most recent undo.
	 */
	public void testRedoLastRestoresUndoneChange() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		rename(child, "child-1");

		ChangeSetReverter.undoLast(root, 0, true);
		assertEquals("child", child.tValueByName("name"));

		List<ResKey> problems = ChangeSetReverter.redoLast(root, 0, true);
		assertEquals(List.of(), problems);
		assertEquals("child-1", child.tValueByName("name"));
	}

	/**
	 * {@link ChangeSetReverter#redoLast(TLObject, int, boolean)} is a no-op when there is no undo
	 * to re-apply.
	 */
	public void testRedoLastNoop() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		rename(child, "child-1");

		List<ResKey> problems = ChangeSetReverter.redoLast(root, 0, true);
		assertEquals(List.of(), problems);
		assertEquals("child-1", child.tValueByName("name"));
	}

	/**
	 * Sequence {@code ch1, ch2, undo, ch3, ch4, undo, redo, redo}: the first redo restores ch4;
	 * the second redo must fail because a regular change (ch3, ch4) intervened between the
	 * older pending undo (of ch2) and the freshly redone state.
	 */
	public void testRedoLastFailsWhenRedoStackBroken() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");

		rename(child, "v1");                           // ch1
		rename(child, "v2");                           // ch2
		ChangeSetReverter.undoLast(root, 0, true);     // undo(ch2) → "v1"
		assertEquals("v1", child.tValueByName("name"));

		rename(child, "v3");                           // ch3
		rename(child, "v4");                           // ch4
		ChangeSetReverter.undoLast(root, 0, true);     // undo(ch4) → "v3"
		assertEquals("v3", child.tValueByName("name"));

		ChangeSetReverter.redoLast(root, 0, true);     // redo → "v4"
		assertEquals("v4", child.tValueByName("name"));

		try {
			ChangeSetReverter.redoLast(root, 0, true);
			fail("Second redo must fail because ch3/ch4 broke the redo stack above ch2.");
		} catch (TopLogicException expected) {
			assertEquals(I18NConstants.ERROR_CANNOT_REDO_CHAIN_BROKEN, expected.getErrorKey());
		}
		assertEquals("State must be unchanged after the failed redo.",
			"v4", child.tValueByName("name"));
	}

	/**
	 * Changes outside the subtree are ignored by {@link ChangeSetReverter#undoLast(TLObject, int, boolean)}.
	 */
	public void testUndoLastIgnoresOtherSubtree() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		rename(child, "child-1");

		TLObject other = createNode(null, "other");
		rename(other, "other-2");

		// The newest real change in the application is "other-2", but for root's subtree the
		// newest is the rename of child. undoLast(root) must undo that, not touch "other".
		ChangeSetReverter.undoLast(root, 0, true);

		assertEquals("child", child.tValueByName("name"));
		assertEquals("Sibling subtree must be untouched.", "other-2", other.tValueByName("name"));
	}

	/**
	 * {@link ChangeSetReverter#revert(KnowledgeBase, ChangeSet, boolean)} undoes the change of a
	 * commit.
	 */
	public void testRevertCommit() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		Revision rename = rename(child, "child-1");

		ChangeSet change = changeAt(root, rename);
		assertSame(change, ChangeSetReverter.revertTarget(change));

		List<ResKey> problems = ChangeSetReverter.revert(_kb, change, false);
		assertEquals(List.of(), problems);
		assertEquals("child", child.tValueByName("name"));
	}

	/**
	 * Reverting the {@link ChangeSetReverter#revertTarget(ChangeSet) revert target} of an already
	 * reverted commit re-applies its change.
	 */
	public void testRevertRevertedCommitRedoes() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		Revision rename = rename(child, "child-1");

		ChangeSetReverter.revert(_kb, ChangeSetReverter.revertTarget(changeAt(root, rename)), false);
		assertEquals("child", child.tValueByName("name"));

		ChangeSet reverted = changeAt(root, rename);
		assertNotNull("Commit must be marked as reverted.", reverted.getRevertedBy());
		ChangeSet target = ChangeSetReverter.revertTarget(reverted);
		assertTrue("Target must be the revert.", target.isRevert());

		List<ResKey> problems = ChangeSetReverter.revert(_kb, target, false);
		assertEquals(List.of(), problems);
		assertEquals("child-1", child.tValueByName("name"));
	}

	/**
	 * Reverting a commit whose attribute was modified by a later commit reports a conflict: without
	 * force nothing is committed, with force the revert is applied.
	 */
	public void testRevertConflict() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		Revision first = rename(child, "child-1");
		rename(child, "child-2");

		ChangeSet change = changeAt(root, first);
		Revision before = currentRevision();

		List<ResKey> problems = ChangeSetReverter.revert(_kb, change, false);
		assertFalse("Conflict must be reported.", problems.isEmpty());
		assertEquals("Nothing must be committed without force.", before.getCommitNumber(),
			currentRevision().getCommitNumber());
		assertEquals("child-2", child.tValueByName("name"));

		List<ResKey> forcedProblems = ChangeSetReverter.revert(_kb, change, true);
		assertFalse("Conflict is reported also when forced.", forcedProblems.isEmpty());
		assertTrue("Forced revert must be committed.",
			currentRevision().getCommitNumber() > before.getCommitNumber());
		assertEquals("child", child.tValueByName("name"));
	}

	/**
	 * The change log links an undo as {@link ChangeSet#getRevertedBy()} of the undone commit and a
	 * redo as {@link ChangeSet#getRevertedBy()} of the undo; the undone commit, the undo and the
	 * redo are all listed.
	 */
	public void testChangeLogLinksRedoToUndo() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		Revision rename = rename(child, "child-1");

		ChangeSetReverter.undoLast(root, 0, true);
		ChangeSetReverter.redoLast(root, 0, true);
		assertEquals("child-1", child.tValueByName("name"));

		Collection<ChangeSet> log = readLog(root);
		ChangeSet original = changeAt(root, rename);
		ChangeSet undo = original.getRevertedBy();
		assertNotNull("Undone commit must be linked to its undo.", undo);
		assertTrue(undo.isRevert());
		ChangeSet redo = undo.getRevertedBy();
		assertNotNull("Undo must be linked to its redo.", redo);
		assertTrue(redo.isRedo());
		assertNull(redo.getRevertedBy());

		assertTrue("Undone commit must be listed.", containsRevision(log, original));
		assertTrue("Undo must be listed.", containsRevision(log, undo));
		assertTrue("Redo must be listed.", containsRevision(log, redo));
	}

	/**
	 * An undone commit stays listed with its own message next to its undo, marked as reverted by
	 * its link {@link ChangeSet#getRevertedBy()} to the undo.
	 */
	public void testChangeLogListsUndoneCommit() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		Revision rename = rename(child, "child-1");

		ChangeSetReverter.undoLast(root, 0, true);
		assertEquals("child", child.tValueByName("name"));

		Collection<ChangeSet> log = readLog(root);
		ChangeSet original = findRevision(log, rename);
		assertInEffectMessage(original);
		ChangeSet undo = original.getRevertedBy();
		assertNotNull("Undone commit must be marked as reverted.", undo);
		assertTrue("Undo must be listed.", containsRevision(log, undo));
		assertTrue("Undo keeps its message.", undo.isRevert());
		assertEquals(rename.getCommitNumber(), undo.origRevision());
		assertNull("Undo in effect is not reverted.", undo.getRevertedBy());
		assertTrue(ChangeSetReverter.isUndone(original));
		assertFalse("Undo in effect is not undone itself.", ChangeSetReverter.isUndone(undo));

		// Undoing the listed undo re-applies the original change.
		assertEquals(List.of(), ChangeSetReverter.revert(_kb, ChangeSetReverter.revertTarget(undo), false));
		assertEquals("child-1", child.tValueByName("name"));
		ChangeSet redone = changeAt(root, rename);
		assertFalse(ChangeSetReverter.isUndone(redone));
		assertTrue("Redone undo is undone itself.", ChangeSetReverter.isUndone(redone.getRevertedBy()));
	}

	/**
	 * {@link ChangeSetReverter#revertTarget(ChangeSet)} of a redone commit is its redo: toggling
	 * the commit undoes it again instead of reverting its undo a second time.
	 */
	public void testRevertRedoneCommitUndoesAgain() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		Revision rename = rename(child, "child-1");

		ChangeSetReverter.undoLast(root, 0, true);
		ChangeSetReverter.redoLast(root, 0, true);

		ChangeSet target = ChangeSetReverter.revertTarget(changeAt(root, rename));
		assertTrue("Target must be the redo.", target.isRedo());

		List<ResKey> problems = ChangeSetReverter.revert(_kb, target, false);
		assertEquals(List.of(), problems);
		assertEquals("child", child.tValueByName("name"));
	}

	/**
	 * {@link ChangeSetReverter#isUndone(ChangeSet)} follows the chain undo, redo, undo, redo of a
	 * commit read from the change log.
	 */
	public void testIsUndoneOverChain() {
		TLObject root = createNode(null, "root");
		TLObject child = createNode(root, "child");
		Revision rename = rename(child, "child-1");

		assertFalse(ChangeSetReverter.isUndone(changeAt(root, rename)));
		assertFalse(ChangeSetReverter.isUndone(null));
		assertInEffectMessage(changeAt(root, rename));

		toggle(root, rename);
		assertEquals("child", child.tValueByName("name"));
		ChangeSet undone = changeAt(root, rename);
		assertTrue("Undone.", ChangeSetReverter.isUndone(undone));
		assertInEffectMessage(undone);

		toggle(root, rename);
		assertEquals("child-1", child.tValueByName("name"));
		ChangeSet redone = changeAt(root, rename);
		assertFalse("Redone.", ChangeSetReverter.isUndone(redone));
		assertInEffectMessage(redone);
		assertTrue("Redo in effect keeps its message.", redone.getRevertedBy().getRevertedBy().isRedo());

		toggle(root, rename);
		assertEquals("child", child.tValueByName("name"));
		ChangeSet undoneAgain = changeAt(root, rename);
		assertTrue("Undone again.", ChangeSetReverter.isUndone(undoneAgain));
		assertInEffectMessage(undoneAgain);
		ChangeSet undoneRedo = undoneAgain.getRevertedBy().getRevertedBy();
		assertTrue("Undone redo is undone.", ChangeSetReverter.isUndone(undoneRedo));
		assertTrue("Undone redo keeps its message.", undoneRedo.isRedo());

		toggle(root, rename);
		assertEquals("child-1", child.tValueByName("name"));
		ChangeSet redoneAgain = changeAt(root, rename);
		assertFalse("Redone again.", ChangeSetReverter.isUndone(redoneAgain));
		assertInEffectMessage(redoneAgain);
		ChangeSet firstRedo = redoneAgain.getRevertedBy().getRevertedBy();
		assertFalse("Redone redo is in effect.", ChangeSetReverter.isUndone(firstRedo));
		assertTrue("Redo in effect keeps its message.", firstRedo.isRedo());
	}

	private static void assertInEffectMessage(ChangeSet cs) {
		assertEquals("Listed change must keep its message.",
			com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE.getKey(), cs.getMessage().getKey());
	}

	private void toggle(TLObject root, Revision revision) {
		ChangeSet target = ChangeSetReverter.revertTarget(changeAt(root, revision));
		assertEquals(List.of(), ChangeSetReverter.revert(_kb, target, false));
	}

	private Collection<ChangeSet> readLog(TLObject root) {
		ChangeLogBuilder builder = new ChangeLogBuilder(_kb, ModelService.getApplicationModel());
		builder.setFilter(new SubtreeFilter(root, true));
		return builder.build();
	}

	private static boolean containsRevision(Collection<ChangeSet> log, ChangeSet cs) {
		long rev = cs.getRevision().getCommitNumber();
		return log.stream().anyMatch(x -> x.getRevision().getCommitNumber() == rev);
	}

	private ChangeSet changeAt(TLObject root, Revision revision) {
		return findRevision(readLog(root), revision);
	}

	private static ChangeSet findRevision(Collection<ChangeSet> log, Revision revision) {
		for (ChangeSet cs : log) {
			if (cs.getRevision().getCommitNumber() == revision.getCommitNumber()) {
				return cs;
			}
		}
		fail("No change set for revision " + revision + ".");
		return null;
	}

	private TLObject createNode(TLObject parent, String name) {
		try (Transaction tx = beginTX()) {
			TLObject node = _factory.createObject(_nodeType, parent);
			node.tUpdateByName("name", name);
			if (parent != null) {
				List<Object> current = new ArrayList<>((Collection<?>) parent.tValueByName("children"));
				current.add(node);
				parent.tUpdateByName("children", current);
			}
			tx.commit();
			return node;
		}
	}

	private Revision rename(TLObject node, String newName) {
		try (Transaction tx = beginTX()) {
			node.tUpdateByName("name", newName);
			tx.commit();
			return tx.getCommitRevision();
		}
	}

	private Revision currentRevision() {
		HistoryManager hm = _kb.getHistoryManager();
		return hm.getRevision(hm.getLastRevision());
	}

	public static Test suite() {
		return suite(TestChangeSetReverter.class);
	}

}
