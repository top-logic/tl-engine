/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;

import com.top_logic.basic.util.StopWatch;
import com.top_logic.dob.DataObjectException;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.builtin.TLCore;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.impl.TransientTLObjectImpl;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test for the multiple references of a {@link TransientTLObjectImpl}: a reference that is not a
 * bag holds each value at most once, and filling a reference element by element with
 * {@link TLObject#tContains(com.top_logic.model.TLStructuredTypePart, Object)} and
 * {@link TLObject#tAdd(com.top_logic.model.TLStructuredTypePart, Object)} takes linear time.
 */
@SuppressWarnings("javadoc")
public class TestTransientReferenceStorage extends AbstractDBKnowledgeBaseTest {

	/**
	 * Upper limit for the CPU time of the test thread for filling a reference in
	 * {@link #testFillSetFast()}, {@link #testFillListFast()} and {@link #testFillBagFast()}.
	 *
	 * <p>
	 * The limit applies to CPU time, not wall-clock time: on a loaded build node, the time the test
	 * thread waits for a free CPU does not count. When the JVM cannot measure thread CPU time, the
	 * limit applies to wall-clock time.
	 * </p>
	 *
	 * @see StopWatch#createThreadCpuWatch()
	 */
	private static final long MAX_ALLOWED_SECONDS = 3;

	/**
	 * Number of elements added in the performance tests.
	 */
	private static final int ELEMENT_COUNT = 20_000;

	private TLClass _type;

	private TLReference _set;

	private TLReference _list;

	private TLReference _bag;

	private TLReference _unorderedBag;

	private TLProperty _stringBag;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		TLModelImpl model = new TLModelImpl();
		model.addCoreModule();
		TLModule module = TLModelUtil.addModule(model, "test");
		_type = TLModelUtil.addClass(module, "Element");
		_set = addReference(module, "set", false, false);
		_list = addReference(module, "list", true, false);
		_bag = addReference(module, "bag", true, true);
		_unorderedBag = addReference(module, "unorderedBag", false, true);

		_stringBag = TLModelUtil.addProperty(_type, "stringBag", TLCore.getPrimitiveType(model, Kind.STRING));
		_stringBag.setMultiple(true);
		_stringBag.setOrdered(false);
		_stringBag.setBag(true);
	}

	private TLReference addReference(TLModule module, String name, boolean ordered, boolean bag) {
		TLAssociationEnd end =
			TLModelUtil.addEnd(TLModelUtil.addAssociation(module, "Element$" + name), name, _type);
		TLReference ref = TLModelUtil.addReference(_type, name, end);
		ref.setMultiple(true);
		ref.setOrdered(ordered);
		ref.setBag(bag);
		return ref;
	}

	@Override
	protected void tearDown() throws Exception {
		_type = null;
		_set = null;
		_list = null;
		_bag = null;
		_unorderedBag = null;
		_stringBag = null;

		super.tearDown();
	}

	public void testFillSetFast() {
		assertFillFast(_set);
	}

	public void testFillListFast() {
		assertFillFast(_list);
	}

	public void testFillBagFast() {
		assertFillFast(_bag);
	}

	private void assertFillFast(TLReference ref) {
		TLObject owner = newTransient(null);
		List<TLObject> elements = new ArrayList<>(ELEMENT_COUNT);
		for (int n = 0; n < ELEMENT_COUNT; n++) {
			elements.add(newTransient(null));
		}

		StopWatch cpuWatch = StopWatch.createStartedThreadCpuWatch();
		StopWatch wallWatch = StopWatch.createStartedWatch();
		for (TLObject element : elements) {
			if (!owner.tContains(ref, element)) {
				owner.tAdd(ref, element);
			}
		}
		wallWatch.stop();
		cpuWatch.stop();

		String limit = cpuWatch.isThreadCpuTime() ? "CPU time" : "wall-clock time (CPU time not available)";
		String cpuTime = cpuWatch.isThreadCpuTime() ? cpuWatch.toString() : "not available";
		assertTrue("Filling reference '" + ref.getName() + "' with " + ELEMENT_COUNT
			+ " elements should take less than " + MAX_ALLOWED_SECONDS + " seconds of " + limit
			+ ", but took: CPU time " + cpuTime + ", wall-clock time " + wallWatch,
			cpuWatch.getElapsedNanos() < TimeUnit.SECONDS.toNanos(MAX_ALLOWED_SECONDS));

		Collection<?> value = (Collection<?>) owner.tValue(ref);
		assertEquals(ELEMENT_COUNT, value.size());
		if (ref.isOrdered()) {
			assertEquals(elements, value);
		}
	}

	/**
	 * Adding a contained value to a set reference changes nothing.
	 */
	public void testDuplicateAddSet() {
		TLObject owner = newTransient(null);
		TLObject a = newTransient(null);
		TLObject b = newTransient(null);

		owner.tAdd(_set, a);
		owner.tAdd(_set, b);
		owner.tAdd(_set, a);

		assertEquals(Set.of(a, b), owner.tValue(_set));
	}

	/**
	 * Adding a contained value to a list reference changes nothing, the value keeps its position.
	 */
	public void testDuplicateAddList() {
		TLObject owner = newTransient(null);
		TLObject a = newTransient(null);
		TLObject b = newTransient(null);

		owner.tAdd(_list, a);
		owner.tAdd(_list, b);
		owner.tAdd(_list, a);

		assertEquals(List.of(a, b), owner.tValue(_list));
		assertTrue(owner.tContains(_list, a));
		assertTrue(owner.tContains(_list, b));
	}

	/**
	 * Adding a contained value to a bag reference adds it again.
	 */
	public void testDuplicateAddBag() {
		TLObject owner = newTransient(null);
		TLObject a = newTransient(null);
		TLObject b = newTransient(null);

		owner.tAdd(_bag, a);
		owner.tAdd(_bag, b);
		owner.tAdd(_bag, a);

		assertEquals(List.of(a, b, a), owner.tValue(_bag));
	}

	/**
	 * Setting a list reference to a value with duplicates keeps the first occurrence of each
	 * value.
	 */
	public void testUpdateListWithDuplicates() {
		TLObject owner = newTransient(null);
		TLObject a = newTransient(null);
		TLObject b = newTransient(null);
		TLObject c = newTransient(null);

		owner.tUpdate(_list, List.of(b, a, b, c, a));

		assertEquals(List.of(b, a, c), owner.tValue(_list));
		assertTrue(owner.tContains(_list, c));

		// The stored list still accepts new values and ignores duplicates.
		owner.tAdd(_list, b);
		TLObject d = newTransient(null);
		owner.tAdd(_list, d);
		assertEquals(List.of(b, a, c, d), owner.tValue(_list));

		// A new value without duplicates replaces the order.
		owner.tUpdate(_list, List.of(d, c, b, a));
		assertEquals(List.of(d, c, b, a), owner.tValue(_list));
	}

	/**
	 * Setting a bag reference to a value with duplicates keeps all of them.
	 */
	public void testUpdateBagWithDuplicates() {
		TLObject owner = newTransient(null);
		TLObject a = newTransient(null);
		TLObject b = newTransient(null);

		owner.tUpdate(_bag, List.of(a, b, a));

		assertEquals(List.of(a, b, a), owner.tValue(_bag));
	}

	/**
	 * A bag that is not ordered keeps duplicates from an update and from an add.
	 */
	public void testUnorderedBagWithDuplicates() {
		TLObject owner = newTransient(null);
		TLObject a = newTransient(null);
		TLObject b = newTransient(null);
		TLObject c = newTransient(null);

		owner.tUpdate(_unorderedBag, List.of(a, b, a));
		assertEquals(2, count(owner.tValue(_unorderedBag), a));
		assertEquals(1, count(owner.tValue(_unorderedBag), b));
		assertEquals(3, ((Collection<?>) owner.tValue(_unorderedBag)).size());

		owner.tAdd(_unorderedBag, a);
		assertEquals(3, count(owner.tValue(_unorderedBag), a));
		assertEquals(4, ((Collection<?>) owner.tValue(_unorderedBag)).size());

		assertTrue(owner.tContains(_unorderedBag, a));
		assertTrue(owner.tContains(_unorderedBag, b));
		assertFalse(owner.tContains(_unorderedBag, c));
		assertFalse(owner.tContains(_unorderedBag, null));

		// Removing a value removes one occurrence.
		owner.tRemove(_unorderedBag, a);
		assertEquals(2, count(owner.tValue(_unorderedBag), a));
		assertTrue(owner.tContains(_unorderedBag, a));

		owner.tRemove(_unorderedBag, b);
		assertEquals(0, count(owner.tValue(_unorderedBag), b));
		assertFalse(owner.tContains(_unorderedBag, b));

		owner.tRemove(_unorderedBag, a);
		owner.tRemove(_unorderedBag, a);
		assertFalse(owner.tContains(_unorderedBag, a));
		assertTrue(((Collection<?>) owner.tValue(_unorderedBag)).isEmpty());
	}

	/**
	 * A primitive bag that is not ordered keeps duplicates from an update.
	 */
	public void testUnorderedPrimitiveBagWithDuplicates() {
		TLObject owner = newTransient(null);

		owner.tUpdate(_stringBag, List.of("a", "b", "a"));

		Collection<?> value = (Collection<?>) owner.tValue(_stringBag);
		assertEquals(3, value.size());
		assertEquals(2, value.stream().filter("a"::equals).count());
		assertEquals(1, value.stream().filter("b"::equals).count());
	}

	private static int count(Object value, Object element) {
		int result = 0;
		for (Object entry : (Collection<?>) value) {
			if (entry == element) {
				result++;
			}
		}
		return result;
	}

	/**
	 * A removed value is no longer contained.
	 */
	public void testContainsAfterRemove() {
		TLObject owner = newTransient(null);
		TLObject a = newTransient(null);
		TLObject b = newTransient(null);

		for (TLReference ref : List.of(_set, _list, _bag)) {
			assertFalse(owner.tContains(ref, a));

			owner.tAdd(ref, a);
			owner.tAdd(ref, b);
			assertTrue(owner.tContains(ref, a));

			owner.tRemove(ref, a);
			assertFalse(owner.tContains(ref, a));
			assertTrue(owner.tContains(ref, b));
		}
	}

	/**
	 * An invalid value and <code>null</code> are never contained.
	 */
	public void testContainsInvalidAndNull() throws DataObjectException {
		TLObject container = newPersistentObject();
		TLObject owner = newTransient(null);
		TLObject valid = newTransient(null);
		TLObject dying = newTransient(container);

		for (TLReference ref : List.of(_set, _list, _bag)) {
			owner.tAdd(ref, valid);
			owner.tAdd(ref, dying);
			assertTrue(owner.tContains(ref, dying));
			assertFalse(owner.tContains(ref, null));
		}

		delete(container);
		assertFalse("The container is deleted.", dying.tValid());

		for (TLReference ref : List.of(_set, _list, _bag)) {
			assertFalse(owner.tContains(ref, dying));
			assertFalse(owner.tContains(ref, null));
			assertTrue(owner.tContains(ref, valid));

			Collection<?> value = (Collection<?>) owner.tValue(ref);
			assertEquals(List.of(valid), new ArrayList<>(value));
		}

		// After the invalid values have been removed while reading, the list still ignores
		// duplicates.
		owner.tAdd(_list, valid);
		assertEquals(List.of(valid), owner.tValue(_list));
	}

	/**
	 * The backwards reference of a target added twice reports the referer once.
	 */
	public void testReferersAfterDuplicateAdd() {
		TLObject target = newTransient(null);

		for (TLReference ref : List.of(_set, _list, _bag)) {
			TLObject owner = newTransient(null);

			owner.tAdd(ref, target);
			owner.tAdd(ref, target);

			assertEquals(Set.of(owner), target.tReferers(ref));
		}
	}

	private TLObject newTransient(TLObject container) {
		return TransientObjectFactory.INSTANCE.createObject(_type, container);
	}

	private TLObject newPersistentObject() throws DataObjectException {
		Transaction tx = begin();
		KnowledgeObject item = newB("b1");
		tx.commit();
		return item.getWrapper();
	}

	private void delete(TLObject object) {
		Transaction tx = begin();
		object.tDelete();
		tx.commit();
	}

	/**
	 * The suite of tests.
	 */
	public static Test suite() {
		return suite(TestTransientReferenceStorage.class);
	}

}
