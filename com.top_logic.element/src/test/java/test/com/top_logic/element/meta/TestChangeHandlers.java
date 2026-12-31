/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.meta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.KBTestUtils;
import test.com.top_logic.basic.ExpectedFailure;
import test.com.top_logic.basic.ExpectedFailureProtocol;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.changelog.ChangeLogBuilder;
import com.top_logic.element.changelog.ChangeSetReverter;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.ModelFactory;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.event.Modification;
import com.top_logic.knowledge.service.event.ModificationListener;
import com.top_logic.knowledge.service.event.PendingChanges;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.TLChangeHandler;
import com.top_logic.model.annotate.TLChangeHandlers;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.I18NConstants;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link TLChangeHandlers} annotated to attributes with different storages.
 */
@SuppressWarnings("javadoc")
public class TestChangeHandlers extends TestWithModelExtension {

	private static final String MODULE = TestChangeHandlers.class.getName();

	private static final String HOLDER = "Holder";

	private static final String SUB = "Sub";

	private static final String ITEM = "Item";

	private static final String REFERRER = "Referrer";

	private static final String TARGET = "target";

	private static final String NAME = "name";

	private static final String COUNT = "count";

	private static final String SINGLE = "single";

	private static final String OTHERS = "others";

	private static final String ITEMS = "items";

	private static final String OWNED = "owned";

	private static final String SINGLE_HOLDERS = "singleHolders";

	private static final String OTHER_HOLDERS = "otherHolders";

	private static final String PLAIN = "plain";

	private static final String LOG = "log";

	private static final String REQUIRED = "requiredTestChangeHandlers";

	/**
	 * The calls of {@link Recorder} since the last {@link #setUp()}.
	 */
	static final List<Call> CALLS = new ArrayList<>();

	/**
	 * Additional action of the {@link Recorder} for a changed attribute, <code>null</code> for none.
	 */
	static Consumer<Call> ACTION;

	private ModelFactory _factory;

	private TLModule _module;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_module = TLModelUtil.findModule(MODULE);
		_factory = DynamicModelService.getFactoryFor(MODULE);
		CALLS.clear();
		ACTION = null;
	}

	@Override
	protected void tearDown() throws Exception {
		ACTION = null;
		super.tearDown();
	}

	public void testColumnAttribute() {
		TLObject holder = create(HOLDER);
		try {
			update(holder, COUNT, 5);
			assertCalls(new Call(holder, COUNT, null, 5));

			update(holder, COUNT, 7);
			assertCalls(new Call(holder, COUNT, 5, 7));
		} finally {
			delete(holder);
		}
	}

	public void testFlexAttribute() {
		TLObject holder = create(HOLDER);
		try {
			update(holder, NAME, "a");
			assertCalls(new Call(holder, NAME, null, "a"));

			update(holder, NAME, "b");
			assertCalls(new Call(holder, NAME, "a", "b"));
		} finally {
			delete(holder);
		}
	}

	public void testSingleReferenceInColumn() {
		TLObject holder = create(HOLDER);
		TLObject item1 = create(ITEM);
		TLObject item2 = create(ITEM);
		try {
			update(holder, SINGLE, item1);
			assertCalls(
				new Call(holder, SINGLE, null, item1),
				new Call(item1, SINGLE_HOLDERS, Set.of(), Set.of(holder)));

			update(holder, SINGLE, item2);
			assertCalls(
				new Call(holder, SINGLE, item1, item2),
				new Call(item1, SINGLE_HOLDERS, Set.of(holder), Set.of()),
				new Call(item2, SINGLE_HOLDERS, Set.of(), Set.of(holder)));

			update(holder, SINGLE, null);
			assertCalls(
				new Call(holder, SINGLE, item2, null),
				new Call(item2, SINGLE_HOLDERS, Set.of(holder), Set.of()));
		} finally {
			delete(holder, item1, item2);
		}
	}

	public void testReferenceInLinkTable() {
		TLObject holder = create(HOLDER);
		TLObject item1 = create(ITEM);
		TLObject item2 = create(ITEM);
		try {
			update(holder, OTHERS, Set.of(item1));
			assertCalls(
				new Call(holder, OTHERS, Set.of(), Set.of(item1)),
				new Call(item1, OTHER_HOLDERS, Set.of(), Set.of(holder)));

			update(holder, OTHERS, Set.of(item1, item2));
			assertCalls(
				new Call(holder, OTHERS, Set.of(item1), Set.of(item1, item2)),
				new Call(item2, OTHER_HOLDERS, Set.of(), Set.of(holder)));

			update(holder, OTHERS, Set.of());
			assertCalls(
				new Call(holder, OTHERS, Set.of(item1, item2), Set.of()),
				new Call(item1, OTHER_HOLDERS, Set.of(holder), Set.of()),
				new Call(item2, OTHER_HOLDERS, Set.of(holder), Set.of()));
		} finally {
			delete(holder, item1, item2);
		}
	}

	public void testReferenceInTargetTable() {
		TLObject holder = create(HOLDER);
		TLObject item = null;
		try {
			try (Transaction tx = beginTX()) {
				item = newObject(ITEM);
				holder.tUpdateByName(ITEMS, Set.of(item));
				tx.commit();
			}
			assertCalls(new Call(holder, ITEMS, Set.of(), Set.of(item)));

			update(holder, ITEMS, Set.of());
			assertCalls(new Call(holder, ITEMS, Set.of(item), Set.of()));
		} finally {
			delete(holder);
			if (item != null && item.tValid()) {
				delete(item);
			}
		}
	}

	public void testReferenceStoredInTargetRow() {
		TLObject holder = create(HOLDER);
		TLObject item1 = create(ITEM);
		TLObject item2 = create(ITEM);
		try {
			update(holder, OWNED, item1);
			assertCalls(new Call(holder, OWNED, null, item1));

			update(holder, OWNED, item2);
			assertCalls(new Call(holder, OWNED, item1, item2));

			update(holder, OWNED, null);
			assertCalls(new Call(holder, OWNED, item2, null));
		} finally {
			delete(holder, item1, item2);
		}
	}

	public void testReverseReferenceOfCreatedAndDeletedReferrer() {
		TLObject item = create(ITEM);
		try {
			TLObject holder;
			try (Transaction tx = beginTX()) {
				holder = newObject(HOLDER);
				holder.tUpdateByName(SINGLE, item);
				tx.commit();
			}
			assertCalls(new Call(item, SINGLE_HOLDERS, Set.of(), Set.of(holder)));

			delete(holder);
			assertCalls(new Call(item, SINGLE_HOLDERS, Set.of(holder), Set.of()));
		} finally {
			delete(item);
		}
	}

	public void testRejectedForUnobservableAttribute() {
		try (Transaction tx = beginTX()) {
			DynamicModelService.extendModel(new ExpectedFailureProtocol(), ModelService.getApplicationModel(),
				ModelService.getInstance().getFactory(),
				ClassRelativeBinaryContent.withSuffix(TestChangeHandlers.class, "rejected.model.xml"));
			fail("Change handlers on a derived attribute must be rejected.");
		} catch (ExpectedFailure ex) {
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				if (cause.getMessage() != null
					&& cause.getMessage().contains("Rejected#derived is not allowed: Changes of the values of")) {
					return;
				}
			}
			throw ex;
		}
	}

	public void testChangeOfHandlerInSameCommit() {
		TLObject holder = create(HOLDER);
		try {
			update(holder, NAME, "a");
			assertEquals(NAME, holder.tValueByName(LOG));
		} finally {
			delete(holder);
		}
	}

	public void testUnannotatedAttribute() {
		TLObject holder = create(HOLDER);
		try {
			update(holder, PLAIN, "a");
			assertCalls();
		} finally {
			delete(holder);
		}
	}

	public void testValueSetBack() {
		TLObject holder = create(HOLDER);
		TLObject item = create(ITEM);
		try {
			update(holder, NAME, "a");
			update(holder, OTHERS, Set.of(item));
			CALLS.clear();

			try (Transaction tx = beginTX()) {
				holder.tUpdateByName(NAME, "b");
				holder.tUpdateByName(NAME, "a");
				holder.tUpdateByName(OTHERS, Set.of());
				holder.tUpdateByName(OTHERS, Set.of(item));
				tx.commit();
			}
			assertCalls();
		} finally {
			delete(holder, item);
		}
	}

	public void testCreatedObject() {
		TLObject holder;
		try (Transaction tx = beginTX()) {
			holder = newObject(HOLDER);
			holder.tUpdateByName(NAME, "a");
			holder.tUpdateByName(COUNT, 1);
			tx.commit();
		}
		try {
			assertCalls();
		} finally {
			delete(holder);
		}
	}

	public void testDeletedObject() {
		TLObject holder = create(HOLDER);
		TLObject item = create(ITEM);
		update(holder, OTHERS, Set.of(item));
		CALLS.clear();
		try (Transaction tx = beginTX()) {
			holder.tUpdateByName(NAME, "a");
			holder.tDelete();
			tx.commit();
		}
		// No call for the deleted object, but for the reverse reference of the object it referenced.
		assertCalls(new Call(item, OTHER_HOLDERS, Set.of(holder), Set.of()));
		delete(item);
	}

	/**
	 * Deleting many objects must not load each object they reference in a column.
	 */
	public void testReferencedObjectOfDeletedNotLoaded() {
		TLObject referrer = create(REFERRER);
		TLObject item = create(ITEM);
		update(referrer, TARGET, item);
		CALLS.clear();
		ObjectKey itemKey = item.tId();
		KBTestUtils.removeFromCache(_kb, List.of(itemKey));

		boolean[] loaded = { false };
		ModificationListener listener = new ModificationListener() {
			@Override
			public Modification createModification(KnowledgeBase kb, CommitActions commitActions,
					PendingChanges changes) {
				// Called after the listener that calls the change handlers.
				loaded[0] = KBTestUtils.isLoaded(kb, itemKey);
				return Modification.NONE;
			}

			@Override
			public Modification notifyUpcomingDeletion(KnowledgeBase kb, CommitActions commitActions,
					KnowledgeItem deleted) {
				return Modification.NONE;
			}
		};
		_kb.addModificationListener(listener);
		try {
			delete(referrer);
		} finally {
			_kb.removeModificationListener(listener);
			delete(_kb.resolveObjectKey(itemKey).getWrapper());
		}
		assertCalls();
		assertFalse("Deleting an object loads the object it references.", loaded[0]);
	}

	public void testChangeOfOtherTypeInSameTable() {
		TLObject item = create(ITEM);
		try {
			// Item#name is stored in the same table and attribute as Holder#name.
			update(item, NAME, "a");
			assertCalls();
		} finally {
			delete(item);
		}
	}

	public void testSubtype() {
		TLObject sub = create(SUB);
		try {
			// Sub#name ignores the inherited handler of Holder#name, it has one handler of its own.
			update(sub, NAME, "a");
			assertCalls(new Call(sub, NAME, null, "a"));
		} finally {
			delete(sub);
		}
	}

	public void testInheritedAndLocalHandlers() {
		TLObject sub = create(SUB);
		try {
			// Sub#count has a handler of its own besides the inherited one of Holder#count.
			update(sub, COUNT, 1);
			assertCalls(new Call(sub, COUNT, null, 1), new Call(sub, COUNT, null, 1));
		} finally {
			delete(sub);
		}
	}

	public void testHandlerOfOverride() {
		TLObject holder = create(HOLDER);
		TLObject sub = create(SUB);
		try {
			update(holder, PLAIN, "a");
			assertCalls();

			update(sub, PLAIN, "a");
			assertCalls(new Call(sub, PLAIN, null, "a"));
		} finally {
			delete(holder, sub);
		}
	}

	public void testVetoedCommitRollsBackHandlerChanges() {
		TLObject holder = create(HOLDER);
		try {
			withMandatoryAttribute(holder.tType(), () -> {
				try (Transaction tx = beginTX()) {
					holder.tUpdateByName(NAME, "a");
					tx.commit();
					fail("Commit of a change to an invalid object did not fail.");
				} catch (RuntimeException ex) {
					assertConstraintViolation(ex);
				}
				assertCalls(new Call(holder, NAME, null, "a"));
				assertNull(holder.tValueByName(NAME));
				assertNull("Change of the handler must be rolled back.", holder.tValueByName(LOG));
			});
		} finally {
			delete(holder);
		}
	}

	public void testEarlyRun() {
		TLObject holder = create(HOLDER);
		TLObject item = create(ITEM);
		try {
			try (Transaction tx = beginTX()) {
				updateAll(holder, item);
				_kb.runModificationListeners();
				assertCalls(
					new Call(holder, NAME, null, "a"),
					new Call(holder, COUNT, null, 1),
					new Call(holder, SINGLE, null, item),
					new Call(item, SINGLE_HOLDERS, Set.of(), Set.of(holder)),
					new Call(holder, OTHERS, Set.of(), Set.of(item)),
					new Call(item, OTHER_HOLDERS, Set.of(), Set.of(holder)));
				assertNotNull("Handlers have changed the object.", holder.tValueByName(LOG));

				_kb.runModificationListeners();
				// Changing something else calls the listeners again, but no handler.
				holder.tUpdateByName(PLAIN, "x");
				_kb.runModificationListeners();
				holder.tUpdateByName(PLAIN, "y");
				tx.commit();
			}
			assertCalls();
			assertEquals("a", holder.tValueByName(NAME));
			assertNotNull(holder.tValueByName(LOG));
		} finally {
			delete(holder, item);
		}
	}

	public void testChangeAfterEarlyRun() {
		TLObject holder = create(HOLDER);
		TLObject item1 = create(ITEM);
		TLObject item2 = create(ITEM);
		try {
			try (Transaction tx = beginTX()) {
				updateAll(holder, item1);
				_kb.runModificationListeners();
				CALLS.clear();

				holder.tUpdateByName(NAME, "b");
				holder.tUpdateByName(COUNT, 2);
				holder.tUpdateByName(SINGLE, item2);
				holder.tUpdateByName(OTHERS, Set.of(item1, item2));
				// Not changed before.
				holder.tUpdateByName(OWNED, item1);
				tx.commit();
			}
			assertCalls(
				new Call(holder, NAME, "a", "b"),
				new Call(holder, COUNT, 1, 2),
				new Call(holder, SINGLE, item1, item2),
				new Call(item1, SINGLE_HOLDERS, Set.of(holder), Set.of()),
				new Call(item2, SINGLE_HOLDERS, Set.of(), Set.of(holder)),
				new Call(holder, OTHERS, Set.of(item1), Set.of(item1, item2)),
				new Call(item2, OTHER_HOLDERS, Set.of(), Set.of(holder)),
				new Call(holder, OWNED, null, item1));
		} finally {
			delete(holder, item1, item2);
		}
	}

	/**
	 * The commit finds no difference to the committed values, but the handlers have reacted to the
	 * values in between.
	 */
	public void testValueSetBackAfterEarlyRun() {
		TLObject holder = create(HOLDER);
		TLObject item = create(ITEM);
		try {
			update(holder, NAME, "old");
			CALLS.clear();

			try (Transaction tx = beginTX()) {
				holder.tUpdateByName(NAME, "a");
				holder.tUpdateByName(OTHERS, Set.of(item));
				_kb.runModificationListeners();
				CALLS.clear();

				holder.tUpdateByName(NAME, "old");
				holder.tUpdateByName(OTHERS, Set.of());
				tx.commit();
			}
			assertCalls(
				new Call(holder, NAME, "a", "old"),
				new Call(holder, OTHERS, Set.of(item), Set.of()),
				new Call(item, OTHER_HOLDERS, Set.of(holder), Set.of()));
		} finally {
			delete(holder, item);
		}
	}

	public void testValueSetBackBetweenEarlyRuns() {
		TLObject holder = create(HOLDER);
		try {
			try (Transaction tx = beginTX()) {
				holder.tUpdateByName(NAME, "a");
				_kb.runModificationListeners();
				CALLS.clear();

				holder.tUpdateByName(NAME, "b");
				holder.tUpdateByName(NAME, "a");
				tx.commit();
			}
			assertCalls();
		} finally {
			delete(holder);
		}
	}

	/**
	 * A value changed by a handler calls no handler, but a later change of the same attribute does.
	 */
	public void testValueOfHandlerChangedAfterEarlyRun() {
		TLObject holder = create(HOLDER);
		try {
			ACTION = call -> {
				if (NAME.equals(call.attribute().getName())) {
					call.object().tUpdateByName(COUNT, 5);
				}
			};
			try (Transaction tx = beginTX()) {
				holder.tUpdateByName(NAME, "a");
				_kb.runModificationListeners();
				assertCalls(new Call(holder, NAME, null, "a"));
				assertEquals(5, holder.tValueByName(COUNT));

				holder.tUpdateByName(PLAIN, "x");
				_kb.runModificationListeners();
				assertCalls();

				holder.tUpdateByName(COUNT, 6);
				tx.commit();
			}
			assertCalls(new Call(holder, COUNT, 5, 6));
		} finally {
			delete(holder);
		}
	}

	/**
	 * After its creation has been reported, an object created in the transaction is treated like an
	 * existing one.
	 */
	public void testCreatedObjectChangedAfterEarlyRun() {
		TLObject holder;
		try (Transaction tx = beginTX()) {
			holder = newObject(HOLDER);
			holder.tUpdateByName(NAME, "a");
			_kb.runModificationListeners();
			assertCalls();

			holder.tUpdateByName(NAME, "b");
			holder.tUpdateByName(COUNT, 1);
			tx.commit();
		}
		try {
			assertCalls(new Call(holder, NAME, "a", "b"), new Call(holder, COUNT, null, 1));
		} finally {
			delete(holder);
		}
	}

	public void testCreatedObjectDeletedAfterEarlyRun() {
		TLObject item = create(ITEM);
		try {
			TLObject holder;
			try (Transaction tx = beginTX()) {
				holder = newObject(HOLDER);
				holder.tUpdateByName(NAME, "a");
				holder.tUpdateByName(SINGLE, item);
				_kb.runModificationListeners();
				assertCalls(new Call(item, SINGLE_HOLDERS, Set.of(), Set.of(holder)));

				holder.tDelete();
				tx.commit();
			}
			assertEquals(1, CALLS.size());
			Call call = CALLS.get(0);
			assertEquals(item, call.object());
			assertEquals(SINGLE_HOLDERS, call.attribute().getName());
			assertEquals(1, ((Set<?>) call.oldValue()).size());
			assertSame(holder, ((Set<?>) call.oldValue()).iterator().next());
			assertEquals(Set.of(), call.newValue());
		} finally {
			delete(item);
		}
	}

	public void testDeletedAfterEarlyRun() {
		TLObject holder = create(HOLDER);
		try (Transaction tx = beginTX()) {
			holder.tUpdateByName(NAME, "a");
			_kb.runModificationListeners();
			assertCalls(new Call(holder, NAME, null, "a"));
			holder.tDelete();
			tx.commit();
		}
		assertCalls();
	}

	public void testRollbackAfterEarlyRun() {
		TLObject holder = create(HOLDER);
		try {
			try (Transaction tx = beginTX()) {
				holder.tUpdateByName(NAME, "a");
				_kb.runModificationListeners();
				tx.rollback();
			}
			assertNull(holder.tValueByName(NAME));
			assertNull("Change of the handler must be rolled back.", holder.tValueByName(LOG));
			CALLS.clear();

			update(holder, NAME, "b");
			assertCalls(new Call(holder, NAME, null, "b"));
		} finally {
			delete(holder);
		}
	}

	/**
	 * A recorded change is reverted within the transaction in which the handlers have already
	 * reacted to another change of the same value.
	 */
	public void testRevertChangesAfterEarlyRun() {
		TLObject holder = create(HOLDER);
		try {
			update(holder, NAME, "old");
			update(holder, NAME, "recorded");
			long revision = _kb.getHistoryManager().getLastRevision();
			ChangeSet recorded = new ChangeLogBuilder(_kb, ModelService.getApplicationModel()).build().stream()
				.filter(cs -> cs.getRevision().getCommitNumber() == revision).findFirst().get();
			CALLS.clear();

			try (Transaction tx = beginTX()) {
				holder.tUpdateByName(NAME, "a");
				_kb.runModificationListeners();
				assertCalls(new Call(holder, NAME, "recorded", "a"));

				ChangeSetReverter.revertAll(List.of(recorded));
				assertEquals("old", holder.tValueByName(NAME));
				tx.commit();
			}
			assertCalls(new Call(holder, NAME, "a", "old"));
		} finally {
			delete(holder);
		}
	}

	private static void updateAll(TLObject holder, TLObject item) {
		holder.tUpdateByName(NAME, "a");
		holder.tUpdateByName(COUNT, 1);
		holder.tUpdateByName(SINGLE, item);
		holder.tUpdateByName(OTHERS, Set.of(item));
	}

	/**
	 * Checks the {@link #CALLS} made since the last check.
	 */
	static void assertCalls(Call... expected) {
		// The order of calls for different objects is not specified.
		assertEquals(count(List.of(expected)), count(CALLS));
		CALLS.clear();
	}

	private static Map<Call, Integer> count(List<Call> calls) {
		Map<Call, Integer> result = new HashMap<>();
		for (Call call : calls) {
			result.merge(call, 1, Integer::sum);
		}
		return result;
	}

	private TLObject create(String typeName) {
		try (Transaction tx = beginTX()) {
			TLObject result = newObject(typeName);
			tx.commit();
			return result;
		}
	}

	private TLObject newObject(String typeName) {
		return _factory.createObject((TLClass) TLModelUtil.findType(_module, typeName));
	}

	private void update(TLObject object, String attribute, Object value) {
		try (Transaction tx = beginTX()) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	/**
	 * Runs the given test while the given type has an additional mandatory attribute without
	 * value in all existing instances.
	 */
	private void withMandatoryAttribute(TLType type, Runnable test) {
		TLStructuredTypePart required;
		try (Transaction tx = beginTX()) {
			TLType stringType = ModelService.getApplicationModel().getModule("tl.core").getType("String");
			required = TLModelUtil.addProperty((TLClass) type, REQUIRED, stringType);
			required.setMandatory(true);
			tx.commit();
		}
		try {
			test.run();
		} finally {
			delete(required);
		}
	}

	private static void assertConstraintViolation(RuntimeException ex) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			if (cause instanceof TopLogicException tlEx
				&& I18NConstants.CONSTRAINTS_VIOLATED.equals(tlEx.getErrorKey())) {
				return;
			}
		}
		throw new AssertionError("Commit failed without a constraint violation.", ex);
	}

	/**
	 * A call of {@link Recorder}.
	 */
	record Call(TLObject object, TLStructuredTypePart attribute, Object oldValue, Object newValue) {

		Call(TLObject object, String attribute, Object oldValue, Object newValue) {
			this(object, object.tType().getPart(attribute), oldValue, newValue);
		}

	}

	/**
	 * {@link TLChangeHandler} recording its calls in {@link TestChangeHandlers#CALLS} and writing
	 * the name of the changed attribute to the attribute {@link TestChangeHandlers#LOG}.
	 */
	public static class Recorder implements TLChangeHandler {

		@Override
		public void changed(TLObject object, TLStructuredTypePart attribute, Object oldValue, Object newValue,
				CommitActions commitActions) {
			Call call = new Call(object, attribute, oldValue, newValue);
			CALLS.add(call);
			object.tUpdateByName(LOG, attribute.getName());
			if (ACTION != null) {
				ACTION.accept(call);
			}
		}

	}

	/**
	 * Storage of an attribute whose values are not stored in the database.
	 */
	public static class ComputedStorage extends AbstractDerivedStorage<AbstractDerivedStorage.Config<?>> {

		/**
		 * Creates a {@link ComputedStorage} from configuration.
		 */
		@CalledByReflection
		public ComputedStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
			super(context, config);
		}

		@Override
		public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute) {
			return null;
		}

	}

	public static Test suite() {
		return suite(new ModelExtensionTestSetup(TestChangeHandlers.class));
	}

}
