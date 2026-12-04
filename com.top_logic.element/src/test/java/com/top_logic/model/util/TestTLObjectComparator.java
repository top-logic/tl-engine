/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

import junit.framework.Test;

import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.model.typed.AbstractTypedObjectTest;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.col.ComparableComparator;
import com.top_logic.element.structured.StructuredElement;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLObject;
import com.top_logic.util.model.ModelService;

/**
 * Test of the default order {@link TLObjectComparator} for persistent and transient objects.
 */
@SuppressWarnings("javadoc")
public class TestTLObjectComparator extends AbstractTypedObjectTest {

	private static final String SAME_NAME = "a";

	private static final String OTHER_NAME = "b";

	private TLObject _persistent1;

	private TLObject _persistent2;

	private TLObject _persistentOther;

	private TLObject _transient1;

	private TLObject _transient2;

	private TLObject _transientOther;

	private List<TLObject> _all;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_persistent1 = persistent(SAME_NAME);
			_persistent2 = persistent(SAME_NAME);
			_persistentOther = persistent(OTHER_NAME);
			tx.commit();
		}
		_transient1 = transientNode(SAME_NAME);
		_transient2 = transientNode(SAME_NAME);
		_transientOther = transientNode(OTHER_NAME);
		_all = List.of(_transient1, _persistentOther, _persistent2, _transientOther, _persistent1, _transient2);
	}

	private TLObject persistent(String name) {
		TLObject object = newPersistent("NamedItem");
		object.tUpdateByName(TLNamed.NAME_ATTRIBUTE, name);
		return object;
	}

	private TLObject transientNode(String name) {
		StructuredElement result = (StructuredElement) newTransient("Node");
		result.setElementName(name);
		assertTrue(result.tTransient());
		return result;
	}

	/**
	 * A list of persistent and transient objects with partly equal labels is sorted by label, and
	 * the same order results from every initial order.
	 */
	public void testSortStable() {
		List<TLObject> expected = sorted(_all);

		assertEquals(List.of(SAME_NAME, SAME_NAME, SAME_NAME, SAME_NAME, OTHER_NAME, OTHER_NAME),
			expected.stream().map(MetaLabelProvider.INSTANCE::getLabel).toList());

		Random random = new Random(42);
		for (int n = 0; n < 20; n++) {
			List<TLObject> shuffled = new ArrayList<>(_all);
			Collections.shuffle(shuffled, random);
			assertEquals(expected, sorted(shuffled));
		}
	}

	/**
	 * Labels are compared with a collator, not by their character codes.
	 */
	public void testCollator() {
		List<String> names = List.of("zebra", "Äpfel", "Birne", "apfel");
		List<TLObject> objects = new ArrayList<>();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			for (String name : names) {
				objects.add(persistent(name));
			}
			tx.commit();
		}

		assertEquals(List.of("apfel", "Äpfel", "Birne", "zebra"),
			sorted(objects).stream().map(MetaLabelProvider.INSTANCE::getLabel).toList());
	}

	/**
	 * An invalid object is ordered after all valid objects, independent of its label.
	 */
	public void testInvalidLast() {
		TLObject deleted;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			deleted = persistent("0");
			tx.commit();
		}
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			deleted.tDelete();
			tx.commit();
		}
		assertFalse(deleted.tValid());

		assertTrue(compare(deleted, _persistentOther) > 0);
		assertTrue(compare(_persistentOther, deleted) < 0);
		assertTrue(compare(deleted, _transient1) > 0);
		assertEquals(0, compare(deleted, deleted));

		List<TLObject> withDeleted = new ArrayList<>(_all);
		withDeleted.add(0, deleted);
		assertEquals(deleted, sorted(withDeleted).get(withDeleted.size() - 1));
	}

	/**
	 * A persistent object is ordered before a transient object with the same label.
	 */
	public void testPersistentBeforeTransient() {
		assertTrue(compare(_persistent1, _transient1) < 0);
		assertTrue(compare(_transient1, _persistent1) > 0);
		assertTrue(compare(_persistentOther, _transientOther) < 0);
		assertTrue(compare(_transientOther, _persistentOther) > 0);

		List<TLObject> expected = List.of(_persistent1, _persistent2);
		List<TLObject> sameName = sorted(_all).subList(0, 2);
		assertTrue(sameName.containsAll(expected));
	}

	/**
	 * Two persistent objects with the same label are ordered by their object keys.
	 */
	public void testPersistentByObjectKey() {
		int expected = Integer.signum(_persistent1.tId().toString().compareTo(_persistent2.tId().toString()));
		assertTrue(expected != 0);
		assertEquals(expected, Integer.signum(compare(_persistent1, _persistent2)));
	}

	/**
	 * Two transient objects with the same label are ordered by their identity hash codes.
	 */
	public void testTransientByIdentity() {
		int expected =
			Integer.compare(System.identityHashCode(_transient1), System.identityHashCode(_transient2));
		assertEquals(expected, Integer.signum(compare(_transient1, _transient2)));
	}

	/**
	 * Objects of a type without name attribute have a stable order, and distinct objects are never
	 * equal.
	 */
	public void testWithoutName() {
		List<TLObject> plain = new ArrayList<>();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			plain.add(newPersistent("Plain"));
			plain.add(newPersistent("Plain"));
			tx.commit();
		}
		plain.add(newTransient("Plain"));
		plain.add(newTransient("Plain"));

		assertAntisymmetric(plain);
		TreeSet<TLObject> sortedSet = new TreeSet<>(TLObjectComparator.INSTANCE);
		sortedSet.addAll(plain);
		assertEquals(plain.size(), sortedSet.size());
	}

	/**
	 * The order is antisymmetric, and an object is equal to itself only.
	 */
	public void testAntisymmetric() {
		assertAntisymmetric(_all);
	}

	/**
	 * The generic value comparator {@link ComparableComparator} applies the default order to
	 * objects.
	 */
	public void testComparableComparator() {
		for (TLObject left : _all) {
			for (TLObject right : _all) {
				assertEquals(left + " / " + right, Integer.signum(compare(left, right)),
					Integer.signum(ComparableComparator.INSTANCE.compare(left, right)));
			}
		}
	}

	private static void assertAntisymmetric(List<TLObject> objects) {
		for (TLObject left : objects) {
			assertEquals(0, compare(left, left));
			for (TLObject right : objects) {
				assertEquals(left + " / " + right, -Integer.signum(compare(right, left)),
					Integer.signum(compare(left, right)));
				if (left != right) {
					assertTrue(left + " / " + right, compare(left, right) != 0);
				}
			}
		}
	}

	private static int compare(TLObject left, TLObject right) {
		return TLObjectComparator.INSTANCE.compare(left, right);
	}

	private static List<TLObject> sorted(List<TLObject> objects) {
		List<TLObject> result = new ArrayList<>(objects);
		result.sort(TLObjectComparator.INSTANCE);
		return result;
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		Test modelTest = ServiceTestSetup.createSetup(TestTLObjectComparator.class, ModelService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE);
		Test kbTest = KBSetup.getSingleKBTest(modelTest);
		return TestUtils.doNotMerge(kbTest);
	}

}
