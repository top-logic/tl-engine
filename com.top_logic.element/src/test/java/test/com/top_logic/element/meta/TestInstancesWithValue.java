/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.meta;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

import junit.framework.Test;

import test.com.top_logic.KBTestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.model.util.TLModelTest;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link AttributeOperations#instancesWithValue(TLClass, String, Object, Class)}: the
 * instances of a type with a value of a primitive attribute stored in a column of the table or as
 * flex attribute, including the instances of subtypes; and of
 * {@link AttributeOperations#instancesInRange(TLClass, String, Date, Date, Class)} and
 * {@link AttributeOperations#firstInstance(TLClass, String, boolean, UnaryOperator, Class)}.
 */
@SuppressWarnings("javadoc")
public class TestInstancesWithValue extends TLModelTest {

	private static final String MODULE = "TestXMLInstanceImporter";

	private static final String TABLE = "StructuredElement";

	/** The mandatory column of {@link #TABLE}. */
	private static final String NAME_COLUMN = "name";

	/** Type in the table {@code StructuredElement} with the column {@code name}. */
	private TLClass _typeA;

	private TLClass _uniqueBase;

	private TLClass _uniqueSub;

	private final List<TLObject> _created = new ArrayList<>();

	/** The transaction creating the objects of a test, {@code null} before the first. */
	private Transaction _tx;

	@Override
	protected TLModel setUpModel() {
		return ModelService.getApplicationModel();
	}

	@Override
	protected TLFactory setUpFactory() {
		return ModelService.getInstance().getFactory();
	}

	@Override
	protected void tearDownModel() {
		// Application model is not modified.
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_typeA = testType("A");
		_uniqueBase = testType("UniqueBase");
		_uniqueSub = testType("UniqueSub");
	}

	@Override
	protected void tearDown() throws Exception {
		if (_tx != null) {
			_tx.rollback();
			_tx = null;
			_created.clear();
		}
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			Collections.reverse(_created);
			for (TLObject object : _created) {
				object.tDelete();
			}
			tx.commit();
		}
		_created.clear();
		super.tearDown();
	}

	/**
	 * The attribute {@code name} of the table {@code StructuredElement} is a column, {@code str} a
	 * flex attribute: both find exactly the objects with the value.
	 */
	public void testColumnAndFlex() throws Exception {
		MOClass table = (MOClass) PersistencyLayer.getKnowledgeBase().getMORepository().getMetaObject(TABLE);
		assertNotNull("The value of 'name' is stored in a column.",
			table.getAttributeOrNull(storageAttribute(_typeA, "name")));
		assertNull("The value of 'str' is a flex attribute.", table.getAttributeOrNull(storageAttribute(_typeA, "str")));

		TLObject first = newA("TIWV-first", "TIWV-flex-1");
		TLObject second = newA("TIWV-second", "TIWV-flex-2");
		TLObject sameFlex = newA("TIWV-third", "TIWV-flex-1");
		commit();

		assertEquals(List.of(first), find(_typeA, "name", "TIWV-first"));
		assertEquals(List.of(second), find(_typeA, "name", "TIWV-second"));
		assertEquals(Set.of(first, sameFlex), Set.copyOf(find(_typeA, "str", "TIWV-flex-1")));
		assertEquals(List.of(second), find(_typeA, "str", "TIWV-flex-2"));
	}

	/**
	 * Searching the supertype finds the instances of a subtype, which overrides the attribute;
	 * searching the subtype finds no instance of the supertype. The values are unique, the
	 * attribute has a uniqueness constraint.
	 */
	public void testSubtypeFound() throws Exception {
		TLObject base = newObject(_uniqueBase, "code", "TIWV-code-base");
		TLObject sub = newObject(_uniqueSub, "code", "TIWV-code-sub");
		commit();

		assertEquals(List.of(base), find(_uniqueBase, "code", "TIWV-code-base"));
		assertEquals("An instance of the subtype found by the supertype.", List.of(sub),
			find(_uniqueBase, "code", "TIWV-code-sub"));
		assertEquals(List.of(sub), find(_uniqueSub, "code", "TIWV-code-sub"));
		assertEquals("No instance of the supertype found by the subtype.", List.of(),
			find(_uniqueSub, "code", "TIWV-code-base"));
	}

	public void testNoMatch() throws Exception {
		newA("TIWV-present", "TIWV-flex-present");
		commit();

		assertEquals(List.of(), find(_typeA, "name", "TIWV-absent"));
		assertEquals(List.of(), find(_typeA, "str", "TIWV-absent"));
	}

	/**
	 * Only committed objects are found.
	 */
	public void testUncommittedNotFound() {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			TLObject a = getFactory().createObject(_typeA, null, null);
			a.tUpdateByName("name", "TIWV-uncommitted");
			assertEquals(List.of(), find(_typeA, "name", "TIWV-uncommitted"));
		}
	}

	public void testReferenceRejected() {
		try {
			find(_typeA, "other", "TIWV-any");
			fail("A reference is no primitive attribute.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
	}

	public void testNullRejected() {
		try {
			find(_typeA, "name", null);
			fail("No value to search for.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
	}

	/**
	 * The start of a range is inclusive, its end exclusive, and each of them may be missing. An
	 * object without a value is in no range with a limit.
	 */
	public void testRange() throws Exception {
		Date start = new Date(1_000_000_000_000L);
		Date end = new Date(start.getTime() + 1000);
		TLObject before = newDated(new Date(start.getTime() - 1));
		TLObject atStart = newDated(start);
		TLObject inside = newDated(new Date(end.getTime() - 1));
		TLObject atEnd = newDated(end);
		TLObject without = newDated(null);
		commit();

		assertEquals(Set.of(atStart, inside), inRange(start, end));
		assertEquals(Set.of(atStart, inside, atEnd), inRange(start, null));
		assertEquals(Set.of(before, atStart, inside), inRange(null, end));
		assertTrue("Without limits, every instance is found.",
			inRange(null, null).containsAll(List.of(before, atStart, inside, atEnd, without)));
		assertEquals(Set.of(), inRange(end, start));
	}

	/**
	 * A query combines conditions on several attributes, one in a column, others flex attributes, and
	 * tests for a missing value. Only the objects it finds are loaded.
	 */
	public void testCombinedConditions() throws Exception {
		Date limit = new Date(1_000_000_000_000L);
		Date before = new Date(limit.getTime() - 1);
		TLObject old = newDated(before);
		TLObject withoutDate = newDated(null);
		TLObject atLimit = newDated(limit);
		TLObject otherName = newA("TIWV-other", null);
		otherName.tUpdateByName("date", before);
		commit();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		Set<ObjectKey> expected = Set.of(old.tId(), withoutDate.tId());
		List<ObjectKey> others = List.of(atLimit.tId(), otherName.tId());
		KBTestUtils.removeFromCache(kb, List.of(old.tId(), withoutDate.tId(), atLimit.tId(), otherName.tId()));

		TLStructuredTypePart name = _typeA.getPartOrFail("name");
		TLStructuredTypePart date = _typeA.getPartOrFail("date");
		Set<ObjectKey> found = new HashSet<>();
		AttributeOperations.typesByTableName(_typeA).forEach((tableName, types) -> {
			MOClass table = (MOClass) kb.getMORepository().getType(tableName);
			List<TLObject> result = kb.search(queryResolved(filter(
				AttributeOperations.tableQuery(table, types),
				and(
					AttributeOperations.compareStored(table, name, ExpressionFactory::eqBinary, "TIWV-dated"),
					or(
						isNull(AttributeOperations.storedValue(table, date, MOPrimitive.LONG)),
						AttributeOperations.compareStored(table, date, ExpressionFactory::lt, limit)))),
				TLObject.class));
			result.forEach(object -> found.add(object.tId()));
		});

		assertEquals(expected, found);
		assertEquals("Only the matching objects are loaded.", List.of(), loaded(kb, others));
		// The objects loaded before must not be used any longer.
		List<TLObject> reloaded = _created.stream().map(TLObject::tId)
			.map(key -> (TLObject) kb.resolveObjectKey(key).getWrapper()).toList();
		_created.clear();
		_created.addAll(reloaded);
	}

	/**
	 * The oldest and the newest instance a filter accepts are found, and no other one than those the
	 * filter had to look at is loaded.
	 */
	public void testFirstInstance() throws Exception {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		// Before and after everything another test may have left.
		long early = -1_000_000_000_000L;
		long late = 100_000_000_000_000L;
		List<TLObject> objects = new ArrayList<>();
		for (int n = 0; n < 10; n++) {
			objects.add(newDated(new Date(early + n)));
			objects.add(newDated(new Date(late - n)));
		}
		// Instances with the same value.
		for (int n = 0; n < 10; n++) {
			objects.add(newDated(new Date(0)));
		}
		TLObject without = newDated(null);
		commit();
		List<ObjectKey> keys = objects.stream().map(TLObject::tId).toList();
		ObjectKey withoutKey = without.tId();
		List<ObjectKey> all = new ArrayList<>(keys);
		all.add(withoutKey);

		KBTestUtils.removeFromCache(kb, all);
		assertEquals(keys.get(0), first(false, page -> page).tId());
		assertEquals("Only the oldest one is loaded.", List.of(keys.get(0)), loaded(kb, keys));

		KBTestUtils.removeFromCache(kb, all);
		assertEquals(keys.get(1), first(true, page -> page).tId());
		assertEquals("Only the newest one is loaded.", List.of(keys.get(1)), loaded(kb, keys));

		KBTestUtils.removeFromCache(kb, all);
		assertEquals("The fourth one is on the second page.", keys.get(6), first(false,
			page -> page.stream().filter(object -> date(object).getTime() >= early + 3).toList()).tId());
		assertEquals("The four oldest ones are loaded.",
			keys.stream().filter(key -> keys.indexOf(key) % 2 == 0 && keys.indexOf(key) < 8).toList(),
			loaded(kb, keys));
		assertFalse("An instance without a value is not considered.", KBTestUtils.isLoaded(kb, withoutKey));

		List<TLObject> seen = new ArrayList<>();
		assertNull(first(true, page -> {
			seen.addAll(page);
			return List.of();
		}));
		assertEquals("Each instance is looked at once.", seen.size(), Set.copyOf(seen).size());
		assertTrue(seen.stream().map(TLObject::tId).toList().containsAll(keys));
		assertFalse(seen.stream().map(TLObject::tId).toList().contains(withoutKey));
	}

	private TLObject first(boolean newest, UnaryOperator<List<TLObject>> filter) {
		return AttributeOperations.firstInstance(_typeA, "date", newest, filter, TLObject.class);
	}

	private static Date date(TLObject object) {
		return (Date) object.tValueByName("date");
	}

	private static List<ObjectKey> loaded(KnowledgeBase kb, List<ObjectKey> keys) {
		return keys.stream().filter(key -> KBTestUtils.isLoaded(kb, key)).toList();
	}

	private TLObject newDated(Date date) {
		TLObject result = newA("TIWV-dated", null);
		result.tUpdateByName("date", date);
		return result;
	}

	private Set<TLObject> inRange(Date from, Date to) {
		return Set.copyOf(AttributeOperations.instancesInRange(_typeA, "date", from, to, TLObject.class));
	}

	private TLObject newA(String name, String str) {
		TLObject result = newObject(_typeA, "name", name);
		result.tUpdateByName("str", str);
		return result;
	}

	private TLObject newObject(TLClass type, String attribute, Object value) {
		if (_tx == null) {
			_tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
		}
		TLObject result = getFactory().createObject(type, null, null);
		result.tUpdateByName(attribute, value);
		if (type != _typeA) {
			// The mandatory column of the table, not an attribute of the type.
			result.tHandle().setAttributeValue(NAME_COLUMN, value);
		}
		_created.add(result);
		return result;
	}

	private void commit() throws Exception {
		_tx.commit();
		_tx = null;
	}

	private static List<TLObject> find(TLClass type, String attribute, Object value) {
		return AttributeOperations.instancesWithValue(type, attribute, value, TLObject.class);
	}

	private static String storageAttribute(TLClass type, String attribute) {
		return ((ColumnStorage) type.getPartOrFail(attribute).getStorageImplementation()).getStorageAttribute();
	}

	private TLClass testType(String name) {
		return (TLClass) TLModelUtil.findType(getModel(), MODULE + ":" + name);
	}

	public static Test suite() {
		return suiteTransient(
			KBSetup.getSingleKBTest(
				ServiceTestSetup.createSetup(TestInstancesWithValue.class, ModelService.Module.INSTANCE)));
	}

}
