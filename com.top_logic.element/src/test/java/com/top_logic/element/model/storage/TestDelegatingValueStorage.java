/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TransientObject;

/**
 * Test for {@link DelegatingValueStorage}.
 */
public class TestDelegatingValueStorage extends TestCase {

	private static final String REFERENCE = "end";

	private static final String ATTRIBUTE = "multiple";

	/**
	 * The value is the one of the configured attribute, whatever the name of the computed attribute
	 * is.
	 */
	public void testValueOfConfiguredAttribute() {
		TestObject target = new TestObject().set(ATTRIBUTE, Boolean.TRUE).set("myAttribute", "wrong");
		assertEquals(Boolean.TRUE, value(new TestObject().set(REFERENCE, target)));
	}

	public void testEmptyReference() {
		assertNull(value(new TestObject()));
	}

	public void testMultipleReference() {
		TestObject target1 = new TestObject().set(ATTRIBUTE, "a");
		TestObject target2 = new TestObject().set(ATTRIBUTE, List.of("b", "a"));
		TestObject target3 = new TestObject();

		assertEquals(Set.of("a", "b"),
			value(new TestObject().set(REFERENCE, Arrays.asList(target1, target2, target3))));
		assertEquals(Collections.emptySet(), value(new TestObject().set(REFERENCE, Collections.emptyList())));
	}

	public void testNoObject() {
		assertNull(value(new TestObject().set(REFERENCE, "text")));
	}

	private static Object value(TestObject object) {
		DelegatingValueStorage.Config config = TypedConfiguration.newConfigItem(DelegatingValueStorage.Config.class);
		config.update(config.descriptor().getProperty(DelegatingValueStorage.Config.REFERENCE), REFERENCE);
		config.update(config.descriptor().getProperty(DelegatingValueStorage.Config.ATTRIBUTE), ATTRIBUTE);
		DelegatingValueStorage storage =
			new DelegatingValueStorage(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		return storage.getAttributeValue(object, null);
	}

	/**
	 * Object with values that are not declared by a type.
	 */
	private static class TestObject extends TransientObject {

		private final Map<String, Object> _values = new HashMap<>();

		TestObject set(String attribute, Object value) {
			_values.put(attribute, value);
			return this;
		}

		@Override
		public Object tValueByName(String partName) {
			return _values.get(partName);
		}

		@Override
		public Object tValue(TLStructuredTypePart part) {
			return tValueByName(part.getName());
		}

		@Override
		public TLStructuredType tType() {
			return null;
		}
	}

	/**
	 * The test setup.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestDelegatingValueStorage.class, TypeIndex.Module.INSTANCE));
	}

}
