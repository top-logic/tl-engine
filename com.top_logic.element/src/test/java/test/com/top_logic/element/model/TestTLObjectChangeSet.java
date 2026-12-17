/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package test.com.top_logic.element.model;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.element.structured.model.PreloadTest;
import test.com.top_logic.element.structured.model.TestTypesFactory;

import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.ModelFactory;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.cs.TLObjectChange;
import com.top_logic.model.cs.TLObjectChangeSet;
import com.top_logic.model.cs.TLObjectCreation;
import com.top_logic.model.cs.TLObjectDeletion;
import com.top_logic.model.cs.TLObjectUpdate;
import com.top_logic.model.impl.generated.TlModelFactory;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests the {@link TLObjectChangeSet}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class TestTLObjectChangeSet extends AbstractTLObjectChangeSetTest {

	private TLModule _testModule;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		extendApplicationModel(TestTLObjectChangeSet.class, "ext.model.xml");
		_testModule = TLModelUtil.findModule("test.com.top_logic.element.model.TestTLObjectChangeSet");
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = beginTX()) {
			TLReference tTypeAttr = TlModelFactory.getTTypeTLObjectAttr();
			_testModule.getClasses().stream().forEach(type -> KBUtils.deleteAll(tTypeAttr.getReferers(type)));
			_testModule.tDelete();
			tx.commit();
		}
		super.tearDown();
	}

	/**
	 * Test creating reference and value.
	 */
	public void testCreatingTLReference() {
		ModelFactory factory = DynamicModelService.getInstance().getFactory(_testModule);
		
		TLClass aType = (TLClass) _testModule.getType("A");
		TLClass bType = (TLClass) _testModule.getType("B");

		TLObject a;
		TLObject b;
		try (Transaction tx = beginTX()) {
			a = factory.createObject(aType);
			a.tUpdateByName("name", "a1");
			b = factory.createObject(bType, a);
			b.tUpdateByName("name", "b1");
			tx.commit();
		}
		
		testNextCommit(change -> {
			Map<TLObject, TLObjectUpdate> updates = toMap(change.updates());
			TLObjectUpdate update = updates.get(a);
			TLStructuredTypePart bRefPart = aType.getPart("otherB");
			assertEquals(b, update.newValues().get(bRefPart));
			assertEmpty(true, update.oldValues().keySet());
		});
		try (Transaction tx = beginTX()) {
			TLModelUtil.addReference(aType, "otherB", bType, "sourceA");
			a.tUpdateByName("otherB", b);
			tx.commit();
		}

	}

	/**
	 * Test deleting references.
	 */
	public void testDeleteTLReference() {
		ModelFactory factory = DynamicModelService.getInstance().getFactory(_testModule);

		TLClass aType = (TLClass) _testModule.getType("A");
		TLClass bType = (TLClass) _testModule.getType("B");

		TLObject a;
		TLObject b;
		try (Transaction tx = beginTX()) {
			a = factory.createObject(aType);
			a.tUpdateByName("name", "a1");
			b = factory.createObject(bType, a);
			b.tUpdateByName("name", "b1");
			a.tUpdateByName("b", b);
			tx.commit();
		}

		TLStructuredTypePart bReference = aType.getPart("b");
		TLAssociation association = ((TLReference) bReference).getEnd().getOwner();
		Set<TLObject> expectedDeletions = new HashSet<>();
		expectedDeletions.add(bReference);
		expectedDeletions.add(association);
		expectedDeletions.addAll(TLModelUtil.getEnds(association));
		testNextCommit(change -> {
			assertEquals(0, change.creations().size());

			Map<TLObject, TLObjectUpdate> updates = toMap(change.updates());
			TLObjectUpdate typeUpdate = updates.get(aType);
			assertNull("Reference to deleted part is just a back reference, therefore not reported!", typeUpdate);
			TLObjectUpdate objectUpdate = updates.get(a);
			assertEquals(b, objectUpdate.oldValues().get(bReference));
			assertNull(objectUpdate.newValues().get(bReference));
			assertFalse("Attribute was deleted.", objectUpdate.newValues().containsKey(bReference));

			Set<TLObject> deleted = new HashSet<>();
			for (TLObjectDeletion deletion : change.deletions()) {
				deleted.add(deletion.object());
			}
			assertEquals("Deleting a forward reference deletes its association.", expectedDeletions, deleted);

		});
		try (Transaction tx = beginTX()) {
			bReference.tDelete();
			tx.commit();
		}
		assertTrue(a.tValid());
		assertTrue(b.tValid());

	}

	/**
	 * Default tests.
	 */
	public void testDefaultChanges() {
		ModelFactory factory = DynamicModelService.getInstance().getFactory(_testModule);

		TLClass aType = (TLClass) _testModule.getType("A");
		TLClass bType = (TLClass) _testModule.getType("B");

		AtomicReference<TLObject> aRef = new AtomicReference<>();
		AtomicReference<TLObject> bRef = new AtomicReference<>();
		testNextCommit(changeSet -> {
			List<TLObjectCreation> creations = changeSet.creations();
			assertEquals(2, creations.size());
			TLObject a = aRef.get();
			TLObject b = bRef.get();
			TLObject o1 = creations.get(0).object();
			TLObject o2 = creations.get(1).object();
			if (a == o1) {
				assertSame(b, o2);
			} else if (b == o1) {
				assertSame(a, o2);
			} else {
				fail("Unexpected creation: " + o1 + " " + a + " " + b);
			}

			assertEquals(0, changeSet.updates().size());
			
			assertEquals(0, changeSet.deletions().size());
		});

		try (Transaction tx = beginTX()) {
			TLObject a = factory.createObject(aType);
			a.tUpdateByName("name", "a1");
			aRef.set(a);
			TLObject b = factory.createObject(bType, a);
			b.tUpdateByName("name", "b1");
			bRef.set(b);
			a.tUpdateByName("b", b);
			tx.commit();
		}

		testNextCommit(changeSet -> {
			assertEquals(0, changeSet.creations().size());
			
			List<TLObjectUpdate> updates = changeSet.updates();
			assertEquals(1, updates.size());
			TLObjectUpdate update = updates.get(0);
			assertEquals(aRef.get(), update.object());
			TLStructuredTypePart changedPart = aType.getPart("b");
			Map<TLStructuredTypePart, Object> newValues = update.newValues();
			assertNull(newValues.get(changedPart));
			assertTrue(newValues.containsKey(changedPart));
			assertEquals(bRef.get(), update.oldValues().get(changedPart));
			
			List<TLObjectDeletion> deletions = changeSet.deletions();
			assertEquals(1, deletions.size());
			assertEquals(bRef.get(), deletions.get(0).object());
		});

		try (Transaction tx = beginTX()) {
			bRef.get().tDelete();
			tx.commit();
		}
		testNextCommit(changeSet -> {
			assertEquals(0, changeSet.creations().size());
			assertEquals(0, changeSet.deletions().size());
			List<TLObjectUpdate> updates = changeSet.updates();

			assertEquals(1, updates.size());
			TLObjectUpdate update = updates.get(0);
			assertEquals(aRef.get(), update.object());
			TLStructuredTypePart namePart = aType.getPart("name");
			TLStructuredTypePart namedef = namePart.getDefinition();
			assertNotEquals("Test that the correct part is contained in the changes.", namedef, namePart);
			assertEquals("a1", update.oldValues().get(namePart));
			assertEquals("a1_new", update.newValues().get(namePart));
		});
		
		try (Transaction tx = beginTX()) {
			aRef.get().tUpdateByName("name", "a1_new");
			tx.commit();
		}

	}

	/**
	 * Tests that changing a row column of a part of an inline set reports only the part.
	 */
	public void testRowColumnUpdateOfInlineSetPart() {
		TestTypesFactory factory = TestTypesFactory.getInstance();
		PreloadTest c;
		PreloadTest p1;
		PreloadTest p2;
		PreloadTest x;
		try (Transaction tx = beginTX()) {
			c = factory.createPreloadTest();
			p1 = factory.createPreloadTest();
			p2 = factory.createPreloadTest();
			x = factory.createPreloadTest();
			c.setCompositeSet(set(p1, p2));
			tx.commit();
		}

		try {
			TLObjectChangeSet changeSet =
				commitWithoutErrorLog("Updating a row column of an inline set part: ", () -> p1.setInline(x));
			assertEquals(0, changeSet.creations().size());
			assertEquals(0, changeSet.deletions().size());
			List<TLObjectUpdate> updates = changeSet.updates();
			assertEquals("Only the part is updated, not its container: " + updates, 1, updates.size());
			TLObjectUpdate update = updates.get(0);
			assertEquals(p1, update.object());
			TLReference inlineAttr = TestTypesFactory.getInlinePreloadTestAttr();
			assertTrue(update.newValues().containsKey(inlineAttr));
			assertEquals(x, update.newValues().get(inlineAttr));
		} finally {
			deleteAll(p1, p2);
			deleteAll(c, x);
		}
	}

	/**
	 * Tests that changing only a flex attribute of a part of an inline set reports only the part.
	 */
	public void testFlexUpdateOfInlineSetPart() {
		TestTypesFactory factory = TestTypesFactory.getInstance();
		TLClass preloadType = TestTypesFactory.getPreloadTestType();
		TLProperty flexProperty;
		PreloadTest c;
		PreloadTest p1;
		PreloadTest p2;
		try (Transaction tx = beginTX()) {
			TLType stringType = TLModelUtil.findType("tl.core:String");
			flexProperty = TLModelUtil.addProperty(preloadType, "flexName", stringType);
			c = factory.createPreloadTest();
			p1 = factory.createPreloadTest();
			p2 = factory.createPreloadTest();
			c.setCompositeSet(set(p1, p2));
			tx.commit();
		}

		try {
			TLObjectChangeSet changeSet = commitWithoutErrorLog("Updating a flex attribute of an inline set part: ",
				() -> p1.tUpdate(flexProperty, "p1"));
			assertEquals(0, changeSet.creations().size());
			assertEquals(0, changeSet.deletions().size());
			List<TLObjectUpdate> updates = changeSet.updates();
			assertEquals("Only the part is updated, not its container: " + updates, 1, updates.size());
			TLObjectUpdate update = updates.get(0);
			assertEquals(p1, update.object());
			assertEquals("p1", update.newValues().get(flexProperty));
		} finally {
			deleteAll(p1, p2);
			deleteAll(c, flexProperty);
		}
	}

	/**
	 * Tests that removing a part from an inline set reports the change of the container.
	 */
	public void testRemoveFromInlineSet() {
		TestTypesFactory factory = TestTypesFactory.getInstance();
		PreloadTest c;
		PreloadTest p1;
		PreloadTest p2;
		try (Transaction tx = beginTX()) {
			c = factory.createPreloadTest();
			p1 = factory.createPreloadTest();
			p2 = factory.createPreloadTest();
			c.setCompositeSet(set(p1, p2));
			tx.commit();
		}

		try {
			TLObjectChangeSet changeSet =
				commitWithoutErrorLog("Removing a part from an inline set: ", () -> c.removeCompositeSet(p2));
			assertEquals(0, changeSet.creations().size());
			Map<TLObject, TLObjectUpdate> updates = toMap(changeSet.updates());
			TLObjectUpdate update = updates.get(c);
			assertNotNull("No update for the container: " + changeSet, update);
			TLReference compositeSetAttr = TestTypesFactory.getCompositeSetPreloadTestAttr();
			assertEquals(set(p1, p2), set(((Collection<?>) update.oldValues().get(compositeSetAttr)).toArray()));
			assertEquals(set(p1), set(((Collection<?>) update.newValues().get(compositeSetAttr)).toArray()));
		} finally {
			deleteAll(p1, p2);
			deleteAll(c);
		}
	}

	/**
	 * Tests that deleting the container of an inline set reports only its deletion.
	 */
	public void testDeleteContainerOfInlineSet() {
		TestTypesFactory factory = TestTypesFactory.getInstance();
		PreloadTest c;
		PreloadTest p1;
		PreloadTest p2;
		PreloadTest x;
		try (Transaction tx = beginTX()) {
			c = factory.createPreloadTest();
			p1 = factory.createPreloadTest();
			p2 = factory.createPreloadTest();
			x = factory.createPreloadTest();
			p1.setInline(x);
			c.setCompositeSet(set(p1, p2));
			tx.commit();
		}

		try {
			TLObjectChangeSet changeSet =
				commitWithoutErrorLog("Deleting the container of an inline set: ", () -> c.tDelete());
			assertEquals(0, changeSet.creations().size());
			List<TLObjectDeletion> deletions = changeSet.deletions();
			assertEquals(1, deletions.size());
			assertEquals(c, deletions.get(0).object());
			assertEquals("The parts are not updated: " + describe(changeSet), 0, changeSet.updates().size());
			assertTrue(p1.tValid());
			assertTrue(p2.tValid());
		} finally {
			deleteAll(p1, p2);
			deleteAll(x);
		}
	}

	/**
	 * Tests that moving a part into a container created in the same commit reports the creation
	 * of the container instead of an update.
	 */
	public void testMoveToCreatedContainerOfInlineSet() {
		TestTypesFactory factory = TestTypesFactory.getInstance();
		PreloadTest c;
		PreloadTest p1;
		PreloadTest p2;
		try (Transaction tx = beginTX()) {
			c = factory.createPreloadTest();
			p1 = factory.createPreloadTest();
			p2 = factory.createPreloadTest();
			c.setCompositeSet(set(p1, p2));
			tx.commit();
		}

		AtomicReference<PreloadTest> c2Ref = new AtomicReference<>();
		try {
			TLObjectChangeSet changeSet =
				commitWithoutErrorLog("Moving a part into a created container of an inline set: ", () -> {
					PreloadTest c2 = factory.createPreloadTest();
					c2Ref.set(c2);
					c2.setCompositeSet(set(p1));
				});
			List<TLObjectCreation> creations = changeSet.creations();
			assertEquals(1, creations.size());
			assertEquals(c2Ref.get(), creations.get(0).object());
			assertEquals(0, changeSet.deletions().size());
			Map<TLObject, TLObjectUpdate> updates = toMap(changeSet.updates());
			assertNull("Creation of the container is no update: " + updates, updates.get(c2Ref.get()));
			TLObjectUpdate update = updates.get(c);
			assertNotNull("No update for the source container: " + updates, update);
			TLReference compositeSetAttr = TestTypesFactory.getCompositeSetPreloadTestAttr();
			assertEquals(set(p1, p2), set(((Collection<?>) update.oldValues().get(compositeSetAttr)).toArray()));
			assertEquals(set(p2), set(((Collection<?>) update.newValues().get(compositeSetAttr)).toArray()));
			assertEquals("Only the source container is updated: " + describe(changeSet), 1, updates.size());
		} finally {
			deleteAll(p1, p2);
			deleteAll(c, c2Ref.get());
		}
	}

	private static String describe(TLObjectChangeSet changeSet) {
		return "creations=" + changeSet.creations().stream().map(c -> c.object()).collect(Collectors.toList())
			+ " deletions=" + changeSet.deletions().stream().map(c -> c.object()).collect(Collectors.toList())
			+ " updates=" + changeSet.updates().stream().map(u -> u.object() + ":" + u.newValues().keySet())
				.collect(Collectors.toList());
	}

	private TLObjectChangeSet commitWithoutErrorLog(String message, Runnable change) {
		AtomicReference<TLObjectChangeSet> result = new AtomicReference<>();
		testNextCommit(result::set);
		AssertNoErrorLogListener listener = new AssertNoErrorLogListener(false);
		listener.activate();
		try {
			try (Transaction tx = beginTX()) {
				change.run();
				tx.commit();
			}
			listener.assertNoErrorLogged(message);
		} finally {
			listener.deactivate();
		}
		return result.get();
	}

	private void deleteAll(TLObject... objects) {
		try (Transaction tx = beginTX()) {
			for (TLObject obj : objects) {
				if (obj != null && obj.tValid()) {
					obj.tDelete();
				}
			}
			tx.commit();
		}
	}

	private static <T extends TLObjectChange> Map<TLObject, T> toMap(Collection<? extends T> changes) {
		return changes.stream().collect(Collectors.toMap(TLObjectChange::object, Function.identity()));
	}

	/**
	 * @return a cumulative {@link Test} for all Tests in {@link TestTLObjectChangeSet}.
	 */
	public static Test suite() {
		return suiteForChangeSet(TestTLObjectChangeSet.class);
	}
}

