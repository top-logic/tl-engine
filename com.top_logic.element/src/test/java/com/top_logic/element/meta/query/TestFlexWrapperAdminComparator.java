/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.query;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;

/**
 * Test for {@link FlexWrapperAdminComparator}.
 */
public class TestFlexWrapperAdminComparator extends BasicTestCase {

	/** The objects are grouped by the names of their creators, in the language of the user. */
	public void testCreatorsInLanguage() throws Exception {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			// Not committed, the accounts exist for this test only.
			Wrapper zoo = createdBy("Zoo");
			Wrapper doctors = createdBy("Ärzte");
			Wrapper apple = createdBy("apfel");

			executeInLocale(Locale.GERMAN, () -> assertEquals(List.of(apple, doctors, zoo), sorted(zoo, doctors, apple)));
			executeInLocale(Locale.forLanguageTag("sv"),
				() -> assertEquals(List.of(apple, zoo, doctors), sorted(zoo, doctors, apple)));
		}
	}

	@SuppressWarnings("unchecked")
	private static List<Wrapper> sorted(Wrapper... objects) {
		List<Wrapper> result = new ArrayList<>(List.of(objects));
		result.sort(FlexWrapperAdminComparator.INSTANCE);
		return result;
	}

	private static Wrapper createdBy(String name) {
		Person creator = Person.create(PersistencyLayer.getKnowledgeBase(), name,
			TLSecurityDeviceManager.getInstance().getAuthenticationDevice("dbSecurity"));
		return (Wrapper) Proxy.newProxyInstance(Wrapper.class.getClassLoader(), new Class<?>[] { Wrapper.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "tCreator" -> creator;
				case "equals" -> proxy == args[0];
				case "hashCode" -> System.identityHashCode(proxy);
				case "toString" -> name;
				default -> throw new UnsupportedOperationException(method.toString());
			});
	}

	/** Test suite requiring the accounts. */
	public static Test suite() {
		return ElementWebTestSetup.createElementWebTestSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestFlexWrapperAdminComparator.class),
				TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE));
	}

}
