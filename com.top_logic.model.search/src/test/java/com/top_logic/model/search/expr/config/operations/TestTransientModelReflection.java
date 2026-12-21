/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.TLTypePart;

/**
 * Test of the reflective access ({@link TLModelPart#tValue(TLStructuredTypePart)}) to the elements
 * of a transient model, e.g. one created by {@link TransientModuleFunctions}.
 *
 * <p>
 * Every attribute of the type of a transient model element (an attribute of the model
 * <code>tl.model</code>) must be answered: with the value of the corresponding Java getter, if
 * there is one, otherwise at least with a collection for a multiple attribute.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestTransientModelReflection extends AbstractSearchExpressionTest {

	private static final String MODULE = "<module name=\"test.reflection\">"
		+ "  <enum name=\"Color\">"
		+ "    <classifier name=\"red\"/>"
		+ "    <classifier name=\"green\" default=\"true\"/>"
		+ "  </enum>"
		+ "  <class name=\"Entry\">"
		+ "    <attributes>"
		+ "      <property name=\"name\" type=\"tl.core:String\" mandatory=\"true\"/>"
		+ "      <reference name=\"color\" type=\"Color\"/>"
		+ "      <reference name=\"months\" type=\"Month\" kind=\"backwards\" inverse-reference=\"entries\"/>"
		+ "    </attributes>"
		+ "  </class>"
		+ "  <class name=\"Month\">"
		+ "    <attributes>"
		+ "      <property name=\"name\" type=\"tl.core:String\"/>"
		+ "      <reference name=\"entries\" type=\"Entry\" multiple=\"true\" ordered=\"true\"/>"
		+ "      <reference name=\"details\" type=\"Entry\" multiple=\"true\" composite=\"true\"/>"
		+ "    </attributes>"
		+ "  </class>"
		+ "  <class name=\"Week\">"
		+ "    <generalizations>"
		+ "      <generalization type=\"Month\"/>"
		+ "    </generalizations>"
		+ "  </class>"
		+ "</module>";

	/**
	 * Attributes whose Java getter computes something else than the attribute.
	 */
	private static final Set<String> NO_GETTER_COMPARISON = Set.of(
		// TLStructuredType#getLocalParts() of an enumeration is not the backwards reference.
		"localParts");

	public void testEveryAttributeIsAnswered() throws Exception {
		List<String> problems = new ArrayList<>();
		for (TLModelPart element : elements(TransientModuleFunctions.instantiateModule(MODULE))) {
			TLStructuredType type = element.tType();
			assertNotNull("No type for " + element, type);
			for (TLStructuredTypePart part : type.getAllParts()) {
				check(problems, element, part);
			}
		}
		if (!problems.isEmpty()) {
			fail(problems.size() + " attributes not answered correctly:\n" + String.join("\n", problems));
		}
	}

	public void testTypeAndOwnerOfParts() throws Exception {
		TLModule module = TransientModuleFunctions.instantiateModule(MODULE);
		TLStructuredType month = (TLStructuredType) module.getType("Month");
		TLStructuredTypePart entries = month.getPart("entries");

		assertSame(module.getType("Entry"), entries.tValueByName(TLTypePart.TYPE_ATTR));
		assertSame(month, entries.tValueByName(TLTypePart.OWNER_ATTR));
		assertSame(entries.tType(), entries.tValueByName("tType"));
		assertEquals(Boolean.FALSE, entries.tValueByName("derived"));
	}

	private static void check(List<String> problems, TLModelPart element, TLStructuredTypePart part) {
		String where = element + "." + part.getName();
		Object value;
		try {
			value = element.tValue(part);
		} catch (RuntimeException ex) {
			problems.add(where + ": " + ex);
			return;
		}
		if (part.isMultiple() && !(value instanceof Collection<?>)) {
			problems.add(where + ": no collection for a multiple attribute: " + value);
			return;
		}
		if (NO_GETTER_COMPARISON.contains(part.getName())) {
			return;
		}
		Method getter = getter(element, part.getName());
		if (getter == null) {
			return;
		}
		Object expected;
		try {
			expected = getter.invoke(element);
		} catch (ReflectiveOperationException | RuntimeException ex) {
			return;
		}
		if (!sameValue(expected, value)) {
			problems.add(where + ": " + value + " instead of " + expected + " (" + getter.getName() + "())");
		}
	}

	private static boolean sameValue(Object expected, Object actual) {
		if (expected instanceof Collection<?> expectedValues && actual instanceof Collection<?> actualValues) {
			return new HashSet<>(expectedValues).equals(new HashSet<>(actualValues));
		}
		if (expected == null || actual == null) {
			return expected == actual;
		}
		return expected.equals(actual);
	}

	private static Method getter(Object element, String attribute) {
		String suffix = Character.toUpperCase(attribute.charAt(0)) + attribute.substring(1);
		for (String prefix : List.of("get", "is")) {
			try {
				Method method = element.getClass().getMethod(prefix + suffix);
				method.setAccessible(true);
				return method;
			} catch (NoSuchMethodException ex) {
				// Try next.
			}
		}
		return null;
	}

	/**
	 * The given module, its model, and all types and parts in it.
	 */
	private static Set<TLModelPart> elements(TLModule module) {
		Set<TLModelPart> result = new LinkedHashSet<>();
		result.add(module.getModel());
		result.add(module);
		for (TLType type : module.getTypes()) {
			result.add(type);
			if (type instanceof TLStructuredType structured) {
				result.addAll(structured.getLocalParts());
			}
			if (type instanceof TLAssociation association) {
				result.addAll(association.getAssociationParts());
			}
			if (type instanceof TLEnumeration enumeration) {
				result.addAll(enumeration.getClassifiers());
			}
		}
		return result;
	}

	public static Test suite() {
		return suite(TestTransientModelReflection.class);
	}

}
