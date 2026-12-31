/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.Country;
import com.top_logic.util.TLContext;

/**
 * Tests {@link RunEnvironment#localeOf(Person)}.
 */
public class TestAccountLocale extends BasicTestCase {

	/** An account without an own language gets the one of the session, with its own country. */
	public void testCountryWithoutLanguage() {
		assertLocale(new Locale("en", "CH"), null, new Country("CH"));
	}

	/** The own language of an account beats the one of the session. */
	public void testOwnLanguage() {
		assertLocale(new Locale("de", "CH"), Locale.GERMAN, new Country("CH"));
	}

	/** An account with neither gets the locale of the session. */
	public void testNeither() {
		assertLocale(Locale.ENGLISH, null, null);
	}

	private static void assertLocale(Locale expected, Locale language, Country country) {
		Person account = PersonManager.getManager().getRoot();
		Locale formerLanguage = account.getLanguage();
		Country formerCountry = account.getCountry();
		TLContext session = TLContext.getContext();
		Locale formerLocale = session.getCurrentLocale();
		try {
			store(account, language, country);
			session.setCurrentLocale(Locale.ENGLISH);
			assertEquals(expected, RunEnvironment.localeOf(account));
		} finally {
			session.setCurrentLocale(formerLocale);
			store(account, formerLanguage, formerCountry);
		}
	}

	private static void store(Person account, Locale language, Country country) {
		KBUtils.inTransaction(() -> {
			account.setLanguage(language);
			account.setCountry(country);
		});
	}

	/** The suite, providing the accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(new TestSuite(TestAccountLocale.class));
	}

}
