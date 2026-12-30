/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.cost;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.MoneyBudgetRateCheck;
import com.top_logic.ai.core.agent.ServiceConfigFixture;
import com.top_logic.base.services.CurrencySystem;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.currency.Currency;

/**
 * Converting a cost from US dollars into the engine's system currency, against the engine's own
 * currencies and their dated exchange rates.
 *
 * <p>
 * A real knowledge base and a running {@link CurrencySystem}, because what is pinned here is how
 * the engine's rates are meant: the direction of a rate, which rate a day takes, and that a currency
 * without a dated rate has none. A rate is entered in a transaction that is rolled back, or set back
 * where another thread has to see it, so the tests do not see each other's rates.
 * </p>
 */
public class TestCostConversion extends BasicTestCase {

	private static final long DAY = 24 * 3600_000L;

	/**
	 * A rate of the currency USD says how many units of the system currency one dollar is worth: with
	 * the system currency EUR, 0.92 makes ten dollars 9.20 euros.
	 */
	public void testARateSaysWhatADollarIsWorthInTheSystemCurrency() {
		assertEquals("EUR", CostConversion.systemCurrency());
		Currency usd = usd();
		try (Transaction tx = kb().beginTransaction()) {
			usd.saveExchangeRatio(daysAgo(2), Double.valueOf(0.92));

			assertEquals(0.92, CostConversion.usdRate(null).getAsDouble(), 1e-9);
			Money shown = CostConversion.shown(new Money(10, Money.USD), null);
			assertEquals("EUR", shown.currency());
			assertEquals(9.20, shown.amount(), 1e-9);
			tx.rollback();
		}
	}

	/** Each day takes the newest rate entered for a day up to it, so an old run keeps its amount. */
	public void testEachDayTakesTheRateValidOnIt() {
		Currency usd = usd();
		try (Transaction tx = kb().beginTransaction()) {
			usd.saveExchangeRatio(daysAgo(10), Double.valueOf(0.5));
			usd.saveExchangeRatio(daysAgo(2), Double.valueOf(0.9));

			assertEquals(0.5, CostConversion.usdRate(daysAgo(5)).getAsDouble(), 1e-9);
			assertEquals(0.9, CostConversion.usdRate(daysAgo(1)).getAsDouble(), 1e-9);
			assertEquals(5.0, CostConversion.shown(new Money(10, Money.USD), daysAgo(5)).amount(), 1e-9);
			assertEquals(9.0, CostConversion.shown(new Money(10, Money.USD), daysAgo(1)).amount(), 1e-9);
			tx.rollback();
		}
	}

	/**
	 * A day before the first dated rate has none while the currency's factor is the 1 it was created
	 * with, and the cost stays in US dollars.
	 */
	public void testADayBeforeTheFirstRateHasNone() {
		Currency usd = usd();
		try (Transaction tx = kb().beginTransaction()) {
			usd.saveExchangeRatio(daysAgo(2), Double.valueOf(0.9));

			assertTrue(CostConversion.usdRate(daysAgo(3)).isEmpty());
			assertEquals(new Money(10, Money.USD), CostConversion.shown(new Money(10, Money.USD), daysAgo(3)));
			tx.rollback();
		}
		assertTrue("Without any rate, no day has one.", CostConversion.usdRate(null).isEmpty());
	}

	/**
	 * Without a dated rate the currency's conversion factor counts - the one rate the engine's screens
	 * can enter - and a dated rate wins over it for the days it covers.
	 */
	public void testTheConversionFactorCountsWithoutADatedRate() {
		Currency usd = usd();
		try (Transaction tx = kb().beginTransaction()) {
			usd.setConversionFactor(Double.valueOf(0.8));

			assertEquals(0.8, CostConversion.usdRate(null).getAsDouble(), 1e-9);
			assertEquals(new Money(8, "EUR"), CostConversion.shown(new Money(10, Money.USD), null));

			usd.saveExchangeRatio(daysAgo(2), Double.valueOf(0.9));
			assertEquals("The dated rate wins for its days.", 0.9, CostConversion.usdRate(null).getAsDouble(), 1e-9);
			tx.rollback();
		}
	}

	/** A factor of exactly 1 is the one every currency is created with: it is no rate. */
	public void testTheFactorACurrencyIsCreatedWithIsNoRate() {
		Currency usd = usd();
		try (Transaction tx = kb().beginTransaction()) {
			usd.setConversionFactor(Double.valueOf(1.0));

			assertTrue(CostConversion.usdRate(null).isEmpty());
			tx.rollback();
		}
	}

	/** An amount in the system currency is written with that currency's own format and its code. */
	public void testTheSystemCurrencyWritesItsOwnFormat() {
		assertEquals("1.234,50 EUR", CostConversion.format(new Money(1234.5, "EUR"), Locale.GERMANY));
		assertEquals("Not the system currency: written as Java writes money.",
			new Money(12.4, Money.USD).format(Locale.US), CostConversion.format(new Money(12.4, Money.USD), Locale.US));
	}

	/**
	 * A thread without an interaction, such as the one that writes the stream of a chat, gets the
	 * converted amount and the format of the system currency as well.
	 */
	public void testAThreadWithoutInteractionReadsTheRates() throws Exception {
		Currency usd = usd();
		commitFactor(usd, 0.8);
		try {
			inPlainThread(() -> {
				assertEquals("EUR", CostConversion.systemCurrency());
				assertEquals(0.8, CostConversion.usdRate(null).getAsDouble(), 1e-9);
				assertEquals(new Money(8, "EUR"), CostConversion.shown(new Money(10, Money.USD), null));
				assertEquals("1.234,50 EUR", CostConversion.format(new Money(1234.5, "EUR"), Locale.GERMANY));
			});

			CostConversion.Rates rates = CostConversion.usdRates();
			inPlainThread(() -> assertEquals("Rates looked up elsewhere are read here.", 0.8,
				rates.usdRate(new Date()).getAsDouble(), 1e-9));
		} finally {
			commitFactor(usd, 1.0);
		}
	}

	/** In an interaction, the conversion runs in it and leaves its identity alone. */
	public void testTheConversionKeepsTheInteraction() {
		Object interaction = ThreadContextManager.getInteraction();
		String identity = ThreadContextManager.getSubSession().getContextId();
		assertNotNull(interaction);

		List<String> seen = new ArrayList<>();
		try (var rates = CostConversion.override("EUR", day -> {
			seen.add(ThreadContextManager.getSubSession().getContextId());
			return OptionalDouble.of(0.5);
		})) {
			CostConversion.shown(new Money(10, Money.USD), null);
		}

		assertEquals(List.of(identity), seen);
		assertSame(interaction, ThreadContextManager.getInteraction());
		assertEquals(identity, ThreadContextManager.getSubSession().getContextId());
	}

	/** Runs the given checks in a thread that has no interaction, and that has none afterwards. */
	private static void inPlainThread(Runnable checks) throws Exception {
		ExecutorService thread = Executors.newSingleThreadExecutor();
		try {
			thread.submit(() -> {
				assertNull(ThreadContextManager.getInteraction());
				checks.run();
				assertNull(ThreadContextManager.getInteraction());
			}).get();
		} finally {
			thread.shutdown();
		}
	}

	private static void commitFactor(Currency currency, double factor) {
		try (Transaction tx = kb().beginTransaction()) {
			currency.setConversionFactor(Double.valueOf(factor));
			tx.commit();
		}
	}

	/** Without a rate the log is told once, and not again within the interval. */
	public void testTheWarningIsRateLimited() {
		try (var rates = CostConversion.override("EUR", day -> OptionalDouble.empty())) {
			assertTrue(CostConversion.warnNoRate("the money budget is not checked"));
			assertFalse(CostConversion.warnNoRate("the money budget is not checked"));
		}
	}

	/**
	 * The start of the application warns about a money budget while the currency USD has the factor it
	 * is created with, naming the page to set it on, and no longer once the factor is set.
	 */
	public void testTheConversionFactorEndsTheWarningOfTheStart() throws Exception {
		Currency usd = usd();
		Policy policy = new Policy(new DefaultInstantiationContext(TestCostConversion.class),
			ServiceConfigFixture.read(AgentPolicyService.class,
				ServiceConfigFixture.file(AgentPolicyService.class.getName(),
					"<instance class='" + AgentPolicyService.class.getName() + "'><budget money-budget='15'/></instance>")));
		policy.startUp();
		try {
			List<LogEntry> withoutFactor = warningsOfTheStart();
			assertEquals(1, withoutFactor.size());
			String message = withoutFactor.get(0).getMessage();
			assertTrue(message, message.contains("No exchange rate from USD to EUR"));
			assertTrue(message, message.contains("Administration > System > Currencies"));

			commitFactor(usd, 0.92);
			assertEquals(List.of(), warningsOfTheStart());
		} finally {
			commitFactor(usd, 1.0);
			policy.shutDown();
		}
	}

	/** The {@link AgentPolicyService}, which a test starts and stops itself. */
	private static class Policy extends AgentPolicyService {

		Policy(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		protected void startUp() {
			super.startUp();
		}

		@Override
		protected void shutDown() {
			super.shutDown();
		}
	}

	/** The warnings {@link MoneyBudgetRateCheck} logs, whatever was logged within the interval before. */
	private static List<LogEntry> warningsOfTheStart() {
		// Closing a substitute forgets when the log was last told.
		CostConversion.override("EUR", day -> OptionalDouble.empty()).close();
		return logged(Set.of(Level.WARN, Level.ERROR, Level.FATAL), () -> new MoneyBudgetRateCheck().perform());
	}

	/**
	 * A rate that cannot be read is no rate: nothing that needs a cost fails over it, and the log
	 * gets the failure as an error with its exception.
	 */
	public void testARateThatCannotBeReadIsNone() {
		IllegalStateException failure = new IllegalStateException("The rates cannot be read now.");
		try (var rates = CostConversion.override("EUR", day -> {
			throw failure;
		})) {
			List<LogEntry> errors = errorsOf(() -> assertTrue(CostConversion.usdRate(null).isEmpty()));
			assertEquals(1, errors.size());
			assertSame(failure, errors.get(0).getException().get());

			assertEquals(new Money(10, Money.USD), CostConversion.shown(new Money(10, Money.USD), null));
		}
	}

	/** A day without any rate is no failure: the log gets no error. */
	public void testADayWithoutARateIsNoError() {
		usd();
		assertEquals(List.of(), errorsOf(() -> {
			assertTrue(CostConversion.usdRate(null).isEmpty());
			assertEquals(new Money(10, Money.USD), CostConversion.shown(new Money(10, Money.USD), null));
		}));
	}

	/** The errors the log gets while the given job runs. */
	private static List<LogEntry> errorsOf(Runnable job) {
		return logged(Set.of(Level.ERROR, Level.FATAL), job);
	}

	private static List<LogEntry> logged(Set<Level> levels, Runnable job) {
		CollectingLogListener log = new CollectingLogListener(levels, true);
		try {
			job.run();
		} finally {
			log.deactivate();
		}
		return log.getLogEntries();
	}

	/** A substituted rate wins over the engine's, for the tests of the budget. */
	public void testASubstituteWinsOverTheEngine() {
		try (var rates = CostConversion.override("CHF", day -> OptionalDouble.of(0.8))) {
			assertEquals("CHF", CostConversion.systemCurrency());
			assertEquals(new Money(8, "CHF"), CostConversion.shown(new Money(10, Money.USD), null));
		}
		assertEquals("EUR", CostConversion.systemCurrency());
	}

	private static Currency usd() {
		Currency usd = Currency.getCurrencyInstance(Money.USD);
		if (usd != null) {
			return usd;
		}
		try (Transaction tx = kb().beginTransaction()) {
			Currency created = Currency.createCurrency(Money.USD, 2000);
			created.setBaseUnit(Currency.getSystemCurrency());
			tx.commit();
			return created;
		}
	}

	private static Date daysAgo(int days) {
		return new Date(System.currentTimeMillis() - days * DAY);
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/** A knowledge base and the currency system. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestCostConversion.class), CurrencySystem.Module.INSTANCE));
	}
}
