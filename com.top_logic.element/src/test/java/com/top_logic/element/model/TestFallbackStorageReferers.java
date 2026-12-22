/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of the backwards navigation of a reference with {@link AttributeWithFallbackStorage}.
 *
 * <p>
 * The storage attribute and the fallback attribute are defined on a generalization of the owner of
 * the reference, which another specialization without the reference shares.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestFallbackStorageReferers extends TestWithModelExtension {

	private static final String MODULE = TestFallbackStorageReferers.class.getName();

	private static final String SINGLE = "single";

	private static final String MULTI = "multi";

	private static final String STORAGE_SUFFIX = "Storage";

	private static final String FALLBACK_SUFFIX = "Fallback";

	private final List<TLObject> _created = new ArrayList<>();

	private TLObject _a;

	private TLObject _b;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = beginTX()) {
			_a = create("Target");
			_b = create("Target");
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = beginTX()) {
			for (TLObject obj : _created) {
				obj.tDelete();
			}
			tx.commit();
		}
		_created.clear();
		super.tearDown();
	}

	public void testSingle() {
		checkReferers(SINGLE, _a, _b);
	}

	public void testMulti() {
		checkReferers(MULTI, Set.of(_a), Set.of(_b));
	}

	/**
	 * A value set to the reference with fallback storage is the explicit value in its storage
	 * attribute.
	 */
	public void testSetThroughReference() {
		TLReference single = reference(SINGLE);
		TLReference multi = reference(MULTI);
		TLObject item;
		try (Transaction tx = beginTX()) {
			item = create("Item");
			item.tUpdateByName(SINGLE + FALLBACK_SUFFIX, _b);
			item.tUpdate(single, _a);
			item.tUpdate(multi, Set.of(_a));
			item.tAdd(multi, _b);
			tx.commit();
		}
		assertEquals(_a, item.tValueByName(SINGLE + STORAGE_SUFFIX));
		assertEquals(_a, item.tValue(single));
		assertEquals(Set.of(_a, _b), item.tValueByName(MULTI + STORAGE_SUFFIX));
		assertEquals(Set.of(item), _b.tReferers(multi));

		try (Transaction tx = beginTX()) {
			item.tRemove(multi, _a);
			item.tUpdate(single, null);
			tx.commit();
		}
		assertEquals(Set.of(_b), item.tValueByName(MULTI + STORAGE_SUFFIX));
		assertEquals(Set.of(), _a.tReferers(multi));
		assertNull(item.tValueByName(SINGLE + STORAGE_SUFFIX));
		assertEquals("After the explicit value is cleared, the fallback value applies.", _b, item.tValue(single));
		assertEquals(Set.of(item), _b.tReferers(single));
	}

	/**
	 * Checks the referers of the given reference with fallback storage.
	 *
	 * @param name
	 *        Name of the reference with fallback storage.
	 * @param a
	 *        A value that contains {@link #_a} but not {@link #_b}.
	 * @param b
	 *        A value that contains {@link #_b} but not {@link #_a}.
	 */
	private void checkReferers(String name, Object a, Object b) {
		TLReference reference = reference(name);
		assertTrue(reference.supportsReferers());
		String storage = name + STORAGE_SUFFIX;
		String fallback = name + FALLBACK_SUFFIX;

		TLObject explicit;
		TLObject inherited;
		TLObject hidden;
		try (Transaction tx = beginTX()) {
			TLObject sibling = create("Sibling");
			sibling.tUpdateByName(storage, a);
			sibling.tUpdateByName(fallback, a);

			explicit = create("Item");
			explicit.tUpdateByName(storage, a);

			inherited = create("Item");
			inherited.tUpdateByName(fallback, a);

			hidden = create("Item");
			hidden.tUpdateByName(storage, b);
			hidden.tUpdateByName(fallback, a);
			tx.commit();
		}
		assertEquals(a, inherited.tValue(reference));
		assertEquals(b, hidden.tValue(reference));

		assertEquals("An object is found through its explicit value and through the fallback value it uses,"
			+ " not through a fallback value hidden by its explicit value. An object without the reference is"
			+ " not found through the attributes it shares with the owner of the reference.",
			Set.of(explicit, inherited), _a.tReferers(reference));
		assertEquals(Set.of(hidden), _b.tReferers(reference));

		try (Transaction tx = beginTX()) {
			hidden.tUpdateByName(storage, null);
			tx.commit();
		}
		assertEquals(a, hidden.tValue(reference));
		assertEquals("After the explicit value is cleared, the object is found through its fallback value.",
			Set.of(explicit, inherited, hidden), _a.tReferers(reference));
		assertEquals(Set.of(), _b.tReferers(reference));

		try (Transaction tx = beginTX()) {
			explicit.tUpdateByName(fallback, a);
			tx.commit();
		}
		assertEquals("An object found through its explicit value and its hidden fallback value is found once.",
			Set.of(explicit, inherited, hidden), _a.tReferers(reference));
	}

	private TLReference reference(String name) {
		return (TLReference) type("Item").getPart(name);
	}

	private TLObject create(String typeName) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(typeName));
		_created.add(result);
		return result;
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name);
	}

	public static Test suite() {
		return suite(new ModelExtensionTestSetup(TestFallbackStorageReferers.class));
	}

}
