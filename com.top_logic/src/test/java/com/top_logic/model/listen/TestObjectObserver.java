/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.listen;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.KBTestUtils;
import test.com.top_logic.LocalTestSetup;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseClusterTest;
import test.com.top_logic.knowledge.service.db2.DBKnowledgeBaseClusterTestSetup;
import test.com.top_logic.knowledge.service.db2.KnowledgeBaseTestScenarioImpl;
import test.com.top_logic.knowledge.wrap.SimpleWrapperFactoryTestScenario.BObj;

import com.top_logic.basic.Protocol;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.db.schema.setup.config.TypeProvider;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.dob.DataObjectException;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.DeferredMetaObject;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.MOKnowledgeItemImpl;
import com.top_logic.mig.html.layout.AssociationEndRelevance;
import com.top_logic.mig.html.layout.MapBasedAssociationEndRelevance;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.listen.ObjectObserver.Changes;
import com.top_logic.model.listen.impl.ModelEventSettings;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test for {@link ObjectObserver}.
 */
public class TestObjectObserver extends AbstractDBKnowledgeBaseClusterTest {

	private static final String TYPED_TABLE = "ObservedTyped";

	private static final String UNVERSIONED_TABLE = "ObservedUnversioned";

	private static final String TICKET = "Ticket";

	private static final String BUG = "Bug";

	private static final String OTHER = "Other";

	private static final Map<String, TLClass> TYPES = createTypes();

	private static Map<String, TLClass> createTypes() {
		TLModelImpl model = new TLModelImpl();
		model.addCoreModule();
		TLModule module = TLModelUtil.addModule(model, "test");
		TLClass ticket = TLModelUtil.addClass(module, TICKET);
		TLClass bug = TLModelUtil.addClass(module, BUG);
		bug.getGeneralizations().add(ticket);
		TLClass other = TLModelUtil.addClass(module, OTHER);
		return Map.of(TICKET, ticket, BUG, bug, OTHER, other);
	}

	/**
	 * Object that stores the name of its type in the attribute {@link #getA2()}.
	 */
	public static class TypedObj extends BObj {

		/** Creates a {@link TypedObj}. */
		public TypedObj(KnowledgeObject ko) {
			super(ko);
		}

		@Override
		public TLStructuredType tType() {
			return TYPES.get(getA2());
		}

	}

	private final AtomicInteger _wakeUps = new AtomicInteger();

	private ObjectObserver _observer;

	@Override
	protected LocalTestSetup createSetup(Test self) {
		DBKnowledgeBaseClusterTestSetup result = new DBKnowledgeBaseClusterTestSetup(self);
		result.addAdditionalTypes(tableProvider(TYPED_TABLE, true));
		result.addAdditionalTypes(tableProvider(UNVERSIONED_TABLE, false));
		return result;
	}

	private static TypeProvider tableProvider(String name, boolean versioned) {
		return (log, typeFactory, typeRepository) -> {
			MOKnowledgeItemImpl table = new MOKnowledgeItemImpl(name);
			table.setSuperclass(new DeferredMetaObject(B_NAME));
			table.setVersioned(versioned);
			KnowledgeBaseTestScenarioImpl.setApplicationType(table, TypedObj.class);
			try {
				typeRepository.addMetaObject(table);
			} catch (DataObjectException ex) {
				throw new UnreachableAssertion(ex);
			}
		};
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_observer = observe(_wakeUps, TICKET);
	}

	@Override
	protected void tearDown() throws Exception {
		_observer.close();
		super.tearDown();
	}

	/** Creations, updates and deletions of an object, also of a specialized type, are reported. */
	public void testLocalChanges() throws Exception {
		TypedObj ticket = create(TICKET);
		assertWakeUps(1);
		TypedObj bug = create(BUG);
		assertWakeUps(1);
		assertChanges(Set.of(ticket, bug), Set.of());
		assertChanges(Set.of(), Set.of());

		update(ticket);
		update(ticket);
		assertWakeUps(2);
		assertChanges(Set.of(ticket), Set.of());

		ObjectKey key = ticket.tId();
		delete(ticket);
		assertWakeUps(1);
		assertChanges(Set.of(), Set.of(key));
	}

	/** Changes of objects of other types neither wake up the owner, nor are they reported. */
	public void testOtherType() throws Exception {
		TypedObj other = create(OTHER);
		update(other);
		delete(other);
		assertWakeUps(0);
		assertChanges(Set.of(), Set.of());

		_observer.setTypes(List.of(TYPES.get(OTHER)));
		TypedObj observed = create(OTHER);
		create(TICKET);
		assertWakeUps(1);
		assertChanges(Set.of(observed), Set.of());
	}

	/** Setting and removing a reference changes the objects at its ends. */
	public void testReference() throws Exception {
		TypedObj ticket = create(TICKET);
		TypedObj other = create(OTHER);
		assertWakeUps(1);
		assertChanges(Set.of(ticket), Set.of());

		commit(() -> other.addAB(ticket));
		assertWakeUps(1);
		assertChanges(Set.of(ticket), Set.of());

		commit(() -> other.removeAB(ticket));
		assertWakeUps(1);
		assertChanges(Set.of(ticket), Set.of());
	}

	/** Changes of another cluster node are reported, also those of objects that are not loaded. */
	public void testOtherNode() throws Exception {
		TypedObj[] onNode2 = new TypedObj[2];
		commitNode2(() -> {
			onNode2[0] = newObject(kbNode2(), TYPED_TABLE, TICKET);
			onNode2[1] = newObject(kbNode2(), TYPED_TABLE, OTHER);
		});
		assertWakeUps(0);
		assertNoChanges();

		refetchNode1();
		assertWakeUps(1);
		assertChanges(Set.of(node1Obj(onNode2[0])), Set.of());

		KBTestUtils.clearCache(kb());
		commitNode2(() -> onNode2[1].addAB(onNode2[0]));
		refetchNode1();
		ObjectKey key = node1Key(onNode2[0].tHandle());
		assertNull("Nothing is loaded by the observer.", kb().resolveCachedObjectKey(key));
		assertWakeUps(1);
		assertChanges(Set.of(node1Obj(onNode2[0])), Set.of());

		KBTestUtils.clearCache(kb());
		commitNode2(() -> onNode2[0].tDelete());
		refetchNode1();
		assertWakeUps(1);
		assertChanges(Set.of(), Set.of(key));

		KBTestUtils.clearCache(kb());
		commitNode2(() -> onNode2[1].tDelete());
		refetchNode1();
		assertChanges(Set.of(), Set.of());
	}

	/** A change is kept, until it is visible in the session. */
	public void testChangeNotYetVisible() throws Exception {
		TypedObj ticket = create(TICKET);
		_observer.takeChanges();

		Thread committer = new Thread(() -> ThreadContext
			.inSystemContext(TestObjectObserver.class, () -> {
				try (Transaction tx = kb().beginTransaction()) {
					ticket.setA1("changed");
					tx.commit();
				}
			}));
		_wakeUps.set(0);
		committer.start();
		committer.join();
		assertWakeUps(1);
		assertNoChanges();

		updateSessionRevision();
		assertChanges(Set.of(ticket), Set.of());
	}

	/** Changes can be forgotten without loading the objects. */
	public void testDiscardChanges() throws Exception {
		assertFalse(_observer.discardChanges());

		TypedObj ticket = create(TICKET);
		assertWakeUps(1);
		assertTrue(_observer.discardChanges());
		assertFalse(_observer.discardChanges());
		assertNoChanges();

		update(ticket);
		assertWakeUps(1);
		assertChanges(Set.of(ticket), Set.of());
	}

	/** An unversioned object can be observed, too. */
	public void testWithoutHistory() throws Exception {
		TypedObj[] ticket = new TypedObj[1];
		commit(() -> ticket[0] = newObject(kb(), UNVERSIONED_TABLE, TICKET));
		assertWakeUps(1);
		assertChanges(Set.of(ticket[0]), Set.of());

		ObjectKey key = ticket[0].tId();
		delete(ticket[0]);
		assertWakeUps(1);
		assertChanges(Set.of(), Set.of(key));
	}

	/** After closing, the owner is no longer woken up; other observers are not affected. */
	public void testClose() throws Exception {
		AtomicInteger otherWakeUps = new AtomicInteger();
		try (ObjectObserver other = observe(otherWakeUps, BUG)) {
			TypedObj bug = create(BUG);
			assertWakeUps(1);
			assertEquals(1, otherWakeUps.get());

			_observer.close();
			update(bug);
			assertWakeUps(0);
			assertChanges(Set.of(), Set.of());
			assertEquals(2, otherWakeUps.get());
			assertEquals(List.of(bug), List.copyOf(other.takeChanges().objects()));
		}
	}

	/** A failing owner does not keep the others from being notified, in whatever order they are called. */
	public void testFailingWaker() throws Exception {
		AtomicInteger laterWakeUps = new AtomicInteger();
		try (ObjectObserver failing = ObjectObserver.observe(settings(), List.of(TYPES.get(TICKET)), () -> {
			throw new IllegalStateException("Expected in test.");
		}); ObjectObserver later = observe(laterWakeUps, TICKET)) {
			TypedObj ticket = create(TICKET);
			assertWakeUps(1);
			assertEquals(1, laterWakeUps.get());
			assertEquals(List.of(ticket), List.copyOf(failing.takeChanges().objects()));
		}
	}

	private ObjectObserver observe(AtomicInteger wakeUps, String type) {
		return ObjectObserver.observe(settings(), List.of(TYPES.get(type)), wakeUps::incrementAndGet);
	}

	private ModelEventSettings settings() {
		Protocol log = new AssertProtocol(getName());
		AssociationEndRelevance relevance = MapBasedAssociationEndRelevance.newAssociationEndRelevance(log,
			Collections.emptyMap(), kb().getMORepository());
		log.checkErrors();
		return ModelEventSettings.forKnowledgeBase(kb(), relevance);
	}

	/** Checks the number of wake-ups since the last check. */
	private void assertWakeUps(int expected) {
		assertEquals(expected, _wakeUps.getAndSet(0));
	}

	private void assertNoChanges() {
		assertTrue(_observer.takeChanges().isEmpty());
	}

	private void assertChanges(Set<? extends TLObject> objects, Set<ObjectKey> deleted) {
		Changes changes = _observer.takeChanges();
		assertEquals(objects, changes.objects().stream().collect(Collectors.toSet()));
		assertEquals(deleted, changes.deleted());
	}

	private TypedObj create(String type) {
		TypedObj[] result = new TypedObj[1];
		commit(() -> result[0] = newObject(kb(), TYPED_TABLE, type));
		return result[0];
	}

	private static TypedObj newObject(KnowledgeBase kb, String table, String type) {
		TypedObj result = kb.createKnowledgeObject(table).getWrapper();
		result.setA1("new");
		result.setA2(type);
		return result;
	}

	private void update(TypedObj object) {
		commit(() -> object.setA1(object.getA1() + "+"));
	}

	private void delete(TypedObj object) {
		commit(() -> object.tDelete());
	}

	private void commit(Runnable change) {
		commit(kb(), change);
	}

	private void commitNode2(Runnable change) throws Exception {
		kbNode2().refetch();
		commit(kbNode2(), change);
	}

	private static void commit(KnowledgeBase kb, Runnable change) {
		try (Transaction tx = kb.beginTransaction()) {
			change.run();
			tx.commit();
		}
	}

	private void refetchNode1() throws Exception {
		kb().refetch();
	}

	/**
	 * Suite of tests.
	 */
	public static Test suite() {
		return suiteDefaultDB(TestObjectObserver.class);
	}

}
