/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.meta.kbbased;

import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.services.CurrencySystem;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.kbbased.AttributedCurrency;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.currency.Currency;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests what the commit refuses for an {@link AttributedCurrency}: deleting and renaming the system
 * currency, deleting a currency other currencies refer to, and values a currency must not have.
 */
public class TestAttributedCurrency extends BasicTestCase {

	/** Code of a currency the {@link CurrencySystem} does not create. */
	private static final String CODE = "XTS";

	@Override
	protected void tearDown() throws Exception {
		Currency created = Currency.getCurrencyInstance(CODE);
		if (created != null) {
			inTransaction(created::tDelete);
		}
		super.tearDown();
	}

	/** The system currency is not deleted, for the reason given by its veto. */
	public void testDeleteSystemCurrency() {
		Currency system = Currency.getSystemCurrency();
		assertInstanceof(system, AttributedCurrency.class);

		assertEquals(system.tDeleteVeto().get(), refusal(system::tDelete));
		assertTrue(system.tValid());
	}

	/** The system currency is not renamed. */
	public void testRenameSystemCurrency() {
		Currency system = Currency.getSystemCurrency();
		String code = system.getName();

		assertEquals(
			com.top_logic.base.services.I18NConstants.ERROR_SYSTEM_CURRENCY_CANNOT_BE_RENAMED__CODE.fill(code),
			refusal(() -> system.tUpdateByName(Currency.NAME_ATTRIBUTE, CODE)));
		assertEquals(code, system.getName());
	}

	/** The factor of the system currency is not restricted. */
	public void testChangeFactorOfSystemCurrency() {
		Currency system = Currency.getSystemCurrency();
		Object factor = system.tValueByName(Currency.FACTOR);
		inTransaction(() -> system.tUpdateByName(Currency.FACTOR, Double.valueOf(2)));
		assertEquals(Double.valueOf(2), system.tValueByName(Currency.FACTOR));
		inTransaction(() -> system.tUpdateByName(Currency.FACTOR, factor));
	}

	/** The refused deletion of a base currency names the currencies by their labels. */
	public void testDeleteBaseCurrency() {
		Currency base = Currency.getCurrencyInstance("USD");
		inTransaction(() -> Currency.createCurrency(CODE, 1).setBaseUnit(base));

		String text = Resources.getInstance(Locale.ENGLISH).getString(refusal(base::tDelete));
		assertEquals("\"USD\" cannot be deleted, because it is used by \"" + CODE + "\".", text);
	}

	/** The name of a currency is unique, on creation as well as on renaming. */
	public void testUniqueName() {
		inTransaction(() -> Currency.createCurrency(CODE, 1));
		Currency created = Currency.getCurrencyInstance(CODE);

		assertRefused(created, Currency.NAME_ATTRIBUTE, "USD", "already used by \"USD\"");
		assertEquals(CODE, created.getName());

		TLClass type = (TLClass) TLModelUtil.findType("tl.units:Currency");
		String text = message(() -> {
			TLObject duplicate = ModelService.getInstance().getFactory().createObject(type);
			duplicate.tUpdateByName(Currency.NAME_ATTRIBUTE, CODE);
			duplicate.tUpdateByName(Currency.FACTOR, Double.valueOf(1));
			duplicate.tUpdateByName(Currency.FORMAT, "0.00");
			duplicate.tUpdateByName(Currency.SORT_ORDER, Integer.valueOf(1));
		});
		assertTrue(text, text.contains("already used by \"" + CODE + "\""));
	}

	/** The factor is given and greater than zero, the format is a number pattern. */
	public void testValues() {
		inTransaction(() -> Currency.createCurrency(CODE, 1));
		Currency created = Currency.getCurrencyInstance(CODE);

		assertRefused(created, Currency.FACTOR, Double.valueOf(0), "must be greater than");
		assertRefused(created, Currency.FACTOR, Double.valueOf(-1), "must be greater than");
		assertRefused(created, Currency.FACTOR, null, "");
		assertRefused(created, Currency.FORMAT, "abc;;0.0.0", "not a valid number format");

		inTransaction(() -> created.tUpdateByName(Currency.FACTOR, Double.valueOf(0.0062)));
		inTransaction(() -> created.tUpdateByName(Currency.FORMAT, "#,##0.000"));
		assertEquals(Double.valueOf(0.0062), created.tValueByName(Currency.FACTOR));
	}

	private static void assertRefused(Currency currency, String attribute, Object value, String expected) {
		Object before = currency.tValueByName(attribute);
		String text = message(() -> currency.tUpdateByName(attribute, value));
		assertTrue(text, text.contains(expected));
		assertEquals(before, currency.tValueByName(attribute));
	}

	/** The English messages of a refused transaction with the given change. */
	private static String message(Runnable change) {
		try {
			inTransaction(change);
		} catch (RuntimeException ex) {
			StringBuilder result = new StringBuilder();
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				if (cause instanceof I18NFailure failure) {
					result.append(Resources.getInstance(Locale.ENGLISH).getString(failure.getErrorKey())).append('\n');
				}
			}
			return result.toString();
		}
		throw new AssertionError("The change must be refused.");
	}

	/** The reason a transaction with the given change is refused for. */
	private static ResKey refusal(Runnable change) {
		try {
			inTransaction(change);
		} catch (RuntimeException ex) {
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				if (cause instanceof TopLogicException refusal) {
					return refusal.getErrorKey();
				}
			}
			throw ex;
		}
		throw new AssertionError("The change must be refused.");
	}

	private static void inTransaction(Runnable change) {
		ThreadContext.withoutSecurityChecks(() -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase()
				.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				change.run();
				tx.commit();
			}
		});
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		return ElementWebTestSetup.createElementWebTestSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestAttributedCurrency.class),
				CurrencySystem.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
