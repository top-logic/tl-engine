/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * {@link ModelAccessSearchSecurity} asks the {@link ModelAccessRights} for the read right of its
 * account, on the object and on the attribute.
 */
public class TestModelAccessSearchSecurity extends BasicTestCase {

	private static Person reader;

	private static final TLObject VISIBLE = named(TLObject.class, "visible");

	private static final TLObject HIDDEN = named(TLObject.class, "hidden");

	private static final TLStructuredTypePart NAME = named(TLStructuredTypePart.class, "name");

	private static final TLStructuredTypePart SALARY = named(TLStructuredTypePart.class, "salary");

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (reader == null) {
			reader = TestPerson.createPerson("search-security-reader");
		}
	}

	/** An object is readable when the rights grant the account to read it. */
	public void testObjectRead() {
		SearchSecurity security = new ModelAccessSearchSecurity(reader, rights(grant(reader, VISIBLE)));

		assertTrue(security.canRead(VISIBLE));
		assertFalse(security.canRead(HIDDEN));
		assertEquals(List.of(VISIBLE), security.filterReadable(List.of(HIDDEN, VISIBLE)));
	}

	/** An attribute is readable when the rights grant the account to read it on the object. */
	public void testAttributeRead() {
		SearchSecurity security =
			new ModelAccessSearchSecurity(reader, rights(grant(reader, VISIBLE), grant(reader, VISIBLE, NAME)));

		assertTrue(security.canRead(VISIBLE, NAME));
		assertFalse(security.canRead(VISIBLE, SALARY));
		assertFalse(security.canRead(HIDDEN, NAME));
	}

	/** Without an account nothing is readable, whatever the rights grant. */
	public void testNoAccountReadsNothing() {
		SearchSecurity security =
			new ModelAccessSearchSecurity(null, rights(grant(null, VISIBLE), grant(null, VISIBLE, NAME)));

		assertFalse(security.canRead(VISIBLE));
		assertFalse(security.canRead(VISIBLE, NAME));
	}

	private static List<Object> grant(Object... key) {
		return Arrays.asList(key);
	}

	/** Rights that grant reading exactly the given (account, object[, attribute]) combinations. */
	@SafeVarargs
	private static ModelAccessRights rights(List<Object>... grants) {
		Set<List<Object>> granted = new HashSet<>(Arrays.asList(grants));
		InvocationHandler handler = (proxy, method, args) -> {
			if (method.isDefault()) {
				return InvocationHandler.invokeDefault(proxy, method, args);
			}
			if (method.getName().equals("isAllowed")) {
				assertSame(SimpleBoundCommandGroup.READ, args[args.length - 1]);
				return granted.contains(Arrays.asList(args).subList(0, args.length - 1));
			}
			throw new UnsupportedOperationException(method.getName());
		};
		return (ModelAccessRights) Proxy.newProxyInstance(ModelAccessRights.class.getClassLoader(),
			new Class<?>[] { ModelAccessRights.class }, handler);
	}

	/** The knowledge base with accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(new TestSuite(TestModelAccessSearchSecurity.class));
	}

	private static <T> T named(Class<T> type, String name) {
		InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
			case "toString" -> name;
			case "hashCode" -> name.hashCode();
			case "equals" -> proxy == args[0];
			default -> throw new UnsupportedOperationException(method.getName());
		};
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler));
	}

}
