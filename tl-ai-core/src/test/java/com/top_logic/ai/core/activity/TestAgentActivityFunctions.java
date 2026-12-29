/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.KBTestUtils;
import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.ExecutionStatus;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.Turn;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Test of the functions of the agent activity monitor, {@link AgentActivityFunctions} and
 * {@link ActivityPeriodFunctions}, and of the derived attributes of runs, sessions, questions and
 * turns the monitor shows.
 */
@SuppressWarnings("javadoc")
public class TestAgentActivityFunctions extends BasicTestCase {

	private static final String EUR = "EUR";

	private static final double USD_RATE = 0.5;

	private static final int DAYS = 30;

	private static final List<String> CHARTS = List.of("aiActivityRunsPerDayChart", "aiActivityTopAgentsChart",
		"aiActivityTokensPerDayChart", "aiActivityTokensByModelChart", "aiActivityTokensByAgentChart",
		"aiActivityCostByAccountChart", "aiActivityCostPerDayChart", "aiActivityCostByModelChart",
		"aiActivityCostByAgentChart");

	private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

	private static Person owner;

	private AgentExecutionStore _store;

	private AgentSession _session;

	private RunLimitSettings.Overridden _rates;

	private Locale _locale;

	private TimeZone _zone;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_store = AgentExecutionStore.getInstance();
		if (owner == null) {
			owner = TestPerson.createPerson("agent-activity-owner");
		}
		// The functions evaluate the runs of everybody, also those another test left behind.
		deleteSessions();
		_session = _store.createSession(SessionKind.CHAT, owner, "Activity");
		HistoryUtils.updateSessionRevision();
		_rates = CostConversion.override(EUR, day -> OptionalDouble.of(USD_RATE));

		SubSessionContext context = ThreadContext.getThreadContext();
		_locale = context.getCurrentLocale();
		_zone = context.getCurrentTimeZone();
		context.setCurrentLocale(Locale.ENGLISH);
		context.setCurrentTimeZone(TimeZone.getTimeZone(ZONE));
	}

	@Override
	protected void tearDown() throws Exception {
		SubSessionContext context = ThreadContext.getThreadContext();
		context.setCurrentLocale(_locale);
		context.setCurrentTimeZone(_zone);
		_rates.close();

		HistoryUtils.updateSessionRevision();
		deleteSessions();
		HistoryUtils.updateSessionRevision();
		super.tearDown();
	}

	private void deleteSessions() {
		for (AgentSession session : MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getAgentSessionType(),
			AgentSession.class)) {
			_store.deleteSession(session);
		}
		HistoryUtils.updateSessionRevision();
		inTransaction(() -> {
			KBUtils.deleteAll(
				MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getUsageRecordType(), UsageRecord.class));
			return null;
		});
		HistoryUtils.updateSessionRevision();
	}

	/** The period of some days consists of that many days before today, plus today. */
	public void testPeriodOfDays() {
		LocalDate today = LocalDate.now(ZONE);
		ActivityPeriod period = ActivityPeriod.of(AgentActivityFunctions.period(7, null, false));
		assertEquals(today.minusDays(7), period.first());
		assertEquals(today, period.last());
		assertEquals(at(today.minusDays(7), LocalTime.MIDNIGHT), period.start());
		assertEquals(at(today.plusDays(1), LocalTime.MIDNIGHT), period.end());

		ActivityPeriod initial = ActivityPeriod.of(AgentActivityFunctions.period(null, null, false));
		assertEquals(today.minusDays(DAYS), initial.first());
		assertEquals("Without a period, the same days are counted.", initial, ActivityPeriod.of(null));
	}

	/** "All" spans the usage as well, which outlives the runs. */
	public void testPeriodOfAllUsage() {
		LocalDate today = LocalDate.now(ZONE);
		run("run", at(today.minusDays(3), LocalTime.NOON));
		consumed("agent", at(today.minusDays(90), LocalTime.NOON), usage -> usage.setInputTokens(1));

		assertEquals(today.minusDays(90),
			ActivityPeriod.of(AgentActivityFunctions.period(ActivityPeriod.ALL, null, false)).first());
	}

	/** "All" spans the runs there are, at least until today, and today only without a run. */
	public void testPeriodOfAllRuns() {
		LocalDate today = LocalDate.now(ZONE);
		ActivityPeriod empty = ActivityPeriod.of(AgentActivityFunctions.period(ActivityPeriod.ALL, null, false));
		assertEquals(today, empty.first());
		assertEquals(today, empty.last());

		run("middle", at(today.minusDays(3), LocalTime.NOON));
		run("oldest", at(today.minusDays(400), LocalTime.NOON));
		ActivityPeriod past = ActivityPeriod.of(AgentActivityFunctions.period(ActivityPeriod.ALL, null, false));
		assertEquals(today.minusDays(400), past.first());
		assertEquals(today, past.last());

		run("future", at(today.plusDays(2), LocalTime.NOON));
		assertEquals(today.plusDays(2),
			ActivityPeriod.of(AgentActivityFunctions.period(ActivityPeriod.ALL, null, false)).last());
	}

	/** The period of all runs loads the oldest and the newest run, not those between them. */
	public void testPeriodOfAllRunsLoadsNoOtherRun() {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		LocalDate today = LocalDate.now(ZONE);
		List<ObjectKey> runs = new ArrayList<>();
		for (int days = 1; days <= 10; days++) {
			runs.add(run("run-" + days, at(today.minusDays(days), LocalTime.NOON)).tId());
		}
		KBTestUtils.removeFromCache(kb, runs);

		assertEquals(today.minusDays(10),
			ActivityPeriod.of(AgentActivityFunctions.period(ActivityPeriod.ALL, null, false)).first());

		assertEquals(List.of(runs.get(0), runs.get(9)),
			runs.stream().filter(run -> KBTestUtils.isLoaded(kb, run)).toList());
	}

	/** "All" starts at the oldest run the user may read, not at one of somebody else. */
	public void testPeriodOfAllReadableRuns() {
		LocalDate today = LocalDate.now(ZONE);
		for (int days = 20; days < 30; days++) {
			run("foreign", at(today.minusDays(days), LocalTime.NOON));
		}
		Person reader = TestPerson.createPerson("agent-activity-reader");
		AgentSession own = _store.createSession(SessionKind.CHAT, reader, "Own");
		HistoryUtils.updateSessionRevision();
		run(own, "own", at(today.minusDays(5), LocalTime.NOON), run -> {
			// No further values.
		});
		run("foreign", at(today.minusDays(1), LocalTime.NOON));

		as(reader, () -> assertEquals(today.minusDays(5),
			ActivityPeriod.of(AgentActivityFunctions.period(ActivityPeriod.ALL, null, true)).first()));
	}

	/** Days entered by hand are kept, in a new object, and the period is called by them. */
	public void testCustomPeriod() {
		int year = LocalDate.now(ZONE).getYear();
		TLObject edited = period(LocalDate.of(year, 2, 3), LocalDate.of(year, 2, 5));
		edited.tUpdateByName(ActivityPeriod.PRESET_ATTR, 30);
		assertEquals("30 days", ActivityPeriodFunctions.periodLabel(edited));

		TLObject custom = AgentActivityFunctions.period(ActivityPeriod.CUSTOM, edited, false);
		assertNotSame("A channel only reports another object.", edited, custom);
		assertEquals(30, edited.tValueByName(ActivityPeriod.PRESET_ATTR));
		assertEquals(edited.tValueByName(ActivityPeriod.FROM_DAY_ATTR),
			custom.tValueByName(ActivityPeriod.FROM_DAY_ATTR));
		assertEquals(edited.tValueByName(ActivityPeriod.TO_DAY_ATTR),
			custom.tValueByName(ActivityPeriod.TO_DAY_ATTR));
		assertEquals("03.02. - 05.02.", ActivityPeriodFunctions.periodLabel(custom));

		assertEquals("31.12.19 - 01.01.20",
			ActivityPeriodFunctions.periodLabel(period(LocalDate.of(2019, 12, 31), LocalDate.of(2020, 1, 1))));

		ActivityPeriod initial = ActivityPeriod.of(AgentActivityFunctions.period(ActivityPeriod.CUSTOM, null, false));
		assertEquals(LocalDate.now(ZONE).minusDays(DAYS), initial.first());
	}

	/** A day entered by hand replaces one end of the period, and moves the other one if it is passed. */
	public void testPeriodOfEnteredDay() {
		LocalDate first = LocalDate.of(2026, 2, 3);
		LocalDate last = LocalDate.of(2026, 2, 5);
		TLObject period = period(first, last);

		LocalDate between = LocalDate.of(2026, 2, 4);
		assertDays(between, last, ActivityPeriodFunctions.periodFrom(period, day(between)));
		assertDays(first, between, ActivityPeriodFunctions.periodUntil(period, day(between)));

		LocalDate before = LocalDate.of(2026, 1, 1);
		LocalDate after = LocalDate.of(2026, 3, 1);
		assertDays(after, after, ActivityPeriodFunctions.periodFrom(period, day(after)));
		assertDays(before, before, ActivityPeriodFunctions.periodUntil(period, day(before)));

		// An emptied field keeps the day.
		assertDays(first, last, ActivityPeriodFunctions.periodFrom(period, null));
		assertDays(first, last, ActivityPeriodFunctions.periodUntil(period, null));
		assertDays(first, last, period);

		LocalDate today = LocalDate.now(ZONE);
		assertDays(today, today, ActivityPeriodFunctions.periodFrom(null, day(today)));
	}

	private static void assertDays(LocalDate first, LocalDate last, TLObject period) {
		ActivityPeriod actual = ActivityPeriod.of(period);
		assertEquals(ActivityPeriod.CUSTOM, actual.preset());
		assertEquals(first, actual.first());
		assertEquals(last, actual.last());
	}

	/** The value a date field holds for the given day. */
	private static Date day(LocalDate day) {
		return Date.from(day.atStartOfDay(TimeZones.systemTimeZone().toZoneId()).toInstant());
	}

	public void testPresetLabels() {
		assertEquals(List.of("1 day", "7 days", "30 days", "90 days", "All", "Custom"),
			ActivityPeriodFunctions.periodPresets().stream().map(ActivityPeriodFunctions::periodPresetLabel).toList());
		ThreadContext.getThreadContext().setCurrentLocale(Locale.GERMAN);
		assertEquals("The label has the language of the reader.", "Alle",
			ActivityPeriodFunctions.periodPresetLabel(ActivityPeriod.ALL));
	}

	/** Both days of a period count in full, also where a day has only 23 hours. */
	public void testDayBoundaries() {
		LocalDate first = LocalDate.of(2025, 3, 29);
		// The day summer time starts.
		LocalDate last = LocalDate.of(2025, 3, 30);
		run("before", new Date(at(first, LocalTime.MIDNIGHT).getTime() - 1));
		AgentExecution start = run("start", at(first, LocalTime.MIDNIGHT));
		AgentExecution end = run("end", new Date(at(last.plusDays(1), LocalTime.MIDNIGHT).getTime() - 1));
		run("after", at(last.plusDays(1), LocalTime.MIDNIGHT));

		TLObject period = period(first, last);
		assertEquals(23 + 24,
			ChronoUnit.HOURS.between(ActivityPeriod.of(period).start().toInstant(),
				ActivityPeriod.of(period).end().toInstant()));
		assertEquals(List.of(start, end), AgentActivityFunctions.runs(period, false));
		assertEquals(List.of(1L, 1L), sums(AgentActivityFunctions.runsPerDayChart(period, false, false)));
	}

	/** A day is the one of the reader's time zone, for the selection as well as for the bars. */
	public void testTimeZoneOfUser() {
		LocalDate day = LocalDate.of(2025, 1, 10);
		AgentExecution evening = run("evening", at(day, LocalTime.of(20, 0)));
		TLObject period = period(day, day);
		TLObject nextDay = period(day.plusDays(1), day.plusDays(1));
		assertEquals(List.of(evening), AgentActivityFunctions.runs(period, false));
		assertEquals(List.of(), AgentActivityFunctions.runs(nextDay, false));

		ThreadContext.getThreadContext().setCurrentTimeZone(TimeZone.getTimeZone("Pacific/Auckland"));
		assertEquals("In Auckland, the run started on the next day.", List.of(),
			AgentActivityFunctions.runs(period, false));
		assertEquals(List.of(evening), AgentActivityFunctions.runs(nextDay, false));
		Map<String, Object> chart =
			AgentActivityFunctions.runsPerDayChart(period(day, day.plusDays(1)), false, false);
		assertEquals(List.of("10.01.", "11.01."), labels(chart));
		assertEquals(List.of(0L, 1L), sums(chart));
	}

	/** The figures count the runs of the period, sub-agents included, and what the ledger recorded for it. */
	public void testPeriodFigures() {
		Date now = new Date();
		Date longAgo = at(LocalDate.now(ZONE).minusDays(DAYS + 1), LocalTime.NOON);
		AgentExecution main = run("main", now, run -> {
			run.setStatus(TlAiExecutionFactory.getCOMPLETEExecutionStatusClassifier());
			// What a run states itself is not summed.
			run.setInputTokens(77L);
			run.setCost(77.0);
		});
		AgentExecution child = run("child", now, run -> {
			run.setParentExecution(main);
			run.setStatus(TlAiExecutionFactory.getERRORExecutionStatusClassifier());
		});
		AgentExecution grandChild = run("grandChild", now, run -> run.setParentExecution(child));
		run("long ago", longAgo,
			run -> run.setStatus(TlAiExecutionFactory.getERRORExecutionStatusClassifier()));
		consumed("main", now, usage -> {
			usage.setInputTokens(1_200_000);
			usage.setOutputTokens(300_000);
			usage.setCacheReadTokens(5_000);
			usage.setCost(2.5);
		});
		consumed("deleted", now, usage -> {
			usage.setInputTokens(10);
			usage.setCost(0.25);
		});
		consumed("long ago", longAgo, usage -> {
			usage.setInputTokens(99);
			usage.setCost(99);
		});

		Map<String, Object> figures = AgentActivityFunctions.periodFigures(null, false);
		assertEquals(3L, figures.get(ActivityFigures.RUNS));
		assertEquals(2L, figures.get(ActivityFigures.SUB_AGENTS));
		assertEquals(1L, figures.get(ActivityFigures.FAILURES));
		assertEquals(1_500_010L, figures.get(ActivityFigures.TOKENS));
		assertEquals("1.5 M", figures.get(ActivityFigures.TOKENS_TEXT));
		assertEquals(5_000L, figures.get(ActivityFigures.CACHED_TOKENS));
		assertEquals("5,000", figures.get(ActivityFigures.CACHED_TOKENS_TEXT));
		assertEquals("1.375 EUR", figures.get(ActivityFigures.COST));

		assertEquals(List.of(child), AgentActivityFunctions.failedRuns(null, false));
		assertEquals(List.of(_session), AgentActivityFunctions.sessions(null, false));
		assertEquals("The oldest comes first.", 4,
			AgentActivityFunctions.runs(AgentActivityFunctions.period(ActivityPeriod.ALL, null, false), false).size());
		assertEquals(1, main.getChildCount().intValue());
		assertEquals(1, child.getChildCount().intValue());
		assertEquals(0, grandChild.getChildCount().intValue());
	}

	public void testFiguresWithoutRuns() {
		Map<String, Object> figures = AgentActivityFunctions.periodFigures(null, false);
		assertEquals(0L, figures.get(ActivityFigures.RUNS));
		assertEquals("0", figures.get(ActivityFigures.TOKENS_TEXT));
		assertNull("No cost is not the same as a cost of 0.", figures.get(ActivityFigures.COST));
		assertNull(_session.getCostTotal());
		assertEquals(0, _session.getRunCount().intValue());
		assertEquals(0, _session.getPendingCount().intValue());
		assertEquals(0L, _session.getTokenCount().longValue());
	}

	public void testCurrentFigures() {
		assertEquals(0L, AgentActivityFunctions.currentFigures(false).get(ActivityFigures.RUNNING));
		assertNull(AgentActivityFunctions.currentFigures(false).get(ActivityFigures.OLDEST_RUN));

		Date early = new Date(System.currentTimeMillis() - 600_000);
		AgentExecution younger = run("younger", new Date());
		AgentExecution older = run("older", early);
		run("over", early, run -> run.setStatus(TlAiExecutionFactory.getCOMPLETEExecutionStatusClassifier()));
		InteractionRequest assigned = ask(younger, "r-1", owner);
		InteractionRequest unassigned = ask(older, "r-2", null);
		ask(older, "r-3", owner);
		_store.resolveInteraction("r-3", InteractionState.RESOLVED, null);
		HistoryUtils.updateSessionRevision();

		assertEquals(List.of(older, younger), AgentActivityFunctions.runningRuns(false));
		assertEquals(List.of(assigned, unassigned), AgentActivityFunctions.waitingRequests(false));
		assertEquals(3, AgentActivityFunctions.requests(null, false).size());

		Map<String, Object> figures = AgentActivityFunctions.currentFigures(false);
		assertEquals(2L, figures.get(ActivityFigures.RUNNING));
		assertEquals(early, figures.get(ActivityFigures.OLDEST_RUN));
		assertEquals(2L, figures.get(ActivityFigures.WAITING));
		assertEquals(1L, figures.get(ActivityFigures.UNASSIGNED));
		assertEquals(assigned.getCreatedAt(), figures.get(ActivityFigures.OLDEST_REQUEST));

		assertEquals(1, older.getPendingCount().intValue());
		assertEquals(2, _session.getPendingCount().intValue());
		assertEquals(_session, assigned.getSession());
		assertEquals(0L, assigned.getWaitingMinutes().longValue());
	}

	/** A waiting question is listed whatever the period is, an answered one only in its period. */
	public void testWaitingRequestsOutsideOfThePeriod() {
		AgentExecution run = run("asking", new Date());
		InteractionRequest waiting = ask(run, "r-waiting", null);
		InteractionRequest answered = ask(run, "r-answered", null);
		InteractionRequest recent = ask(run, "r-recent", owner);
		_store.resolveInteraction("r-answered", InteractionState.RESOLVED, null);
		HistoryUtils.updateSessionRevision();
		Date old = at(LocalDate.now(ZONE).minusDays(200), LocalTime.NOON);
		inTransaction(() -> {
			waiting.setCreatedAt(old);
			answered.setCreatedAt(old);
			return null;
		});
		HistoryUtils.updateSessionRevision();

		assertEquals(List.of(recent), AgentActivityFunctions.requests(null, false));
		assertEquals(List.of(waiting, recent), AgentActivityFunctions.requestsAndWaiting(null, false));
		LocalDate day = LocalDate.now(ZONE).minusDays(200);
		assertEquals("The answered one is listed in its period.", Set.of(waiting, answered, recent),
			Set.copyOf(AgentActivityFunctions.requestsAndWaiting(period(day, day), false)));
	}

	/** The values of a single object, also where what they are computed from is missing. */
	public void testDerivedAttributes() {
		Date start = new Date(System.currentTimeMillis() - 90_500);
		AgentExecution running = run("running", start);
		assertTrue("A running run is measured against now.", running.getDurationSeconds() >= 90);
		assertEquals("Nothing is counted yet.", 0L, running.getTokenCount().longValue());

		AgentExecution done = run("done", start, run -> {
			run.setStatus(TlAiExecutionFactory.getERRORExecutionStatusClassifier());
			run.setEndedAt(new Date(start.getTime() + 12_000));
			run.setOutputTokens(7L);
			run.setCacheReadTokens(1000L);
			run.setCost(1.0);
		});
		assertEquals(12L, done.getDurationSeconds().longValue());
		assertEquals(7L, done.getTokenCount().longValue());

		assertEquals(2, _session.getRunCount().intValue());
		assertEquals(1, _session.getErrorCount().intValue());
		assertEquals(7L, _session.getTokenCount().longValue());
		assertEquals("0.50 EUR", _session.getCostTotal());

		InteractionRequest request = ask(running, "r-done", null);
		Turn turn = inTransaction(() -> {
			request.setCreatedAt(start);
			request.setResolvedAt(new Date(start.getTime() + 5 * 60_000));
			Turn result = TlAiExecutionFactory.getInstance().createTurn();
			done.addTurn(result);
			result.setTurnId("t-1");
			result.setInputTokens(3L);
			return result;
		});
		assertEquals(5L, request.getWaitingMinutes().longValue());
		assertEquals(3L, turn.getTokenCount().longValue());
	}

	/** Every day has its bar, also one without runs. */
	public void testRunsPerDay() {
		LocalDate day = LocalDate.of(2025, 5, 1);
		run("first", at(day, LocalTime.NOON));
		run("failed", at(day, LocalTime.NOON),
			run -> run.setStatus(TlAiExecutionFactory.getERRORExecutionStatusClassifier()));
		run("third day", at(day.plusDays(2), LocalTime.NOON));

		Map<String, Object> chart =
			AgentActivityFunctions.runsPerDayChart(period(day, day.plusDays(3)), true, false);
		assertEquals("bar", chart.get(ActivityCharts.TYPE));
		assertEquals(List.of("01.05.", "02.05.", "03.05.", "04.05."), labels(chart));
		assertEquals(List.of(2L, 0L, 1L, 0L), sums(chart));
		assertEquals("The second series counts the failures.", List.of(1L, 0L, 0L, 0L),
			datasets(chart).get(1).get(ActivityCharts.DATA));
		assertEquals(6, datasets(chart).size());
		assertFalse(isEmptyTitleShown(chart));
	}

	/** A run that waits for a worker is a series of its own, and does not count as a run at work. */
	public void testWaitingRunIsNotAtWork() {
		LocalDate day = LocalDate.of(2025, 5, 1);
		int running = AgentActivity.runningRuns().size();
		AgentExecution waiting = run("waiting", at(day, LocalTime.NOON),
			run -> run.setStatus(ExecutionStatus.waitingClassifier()));

		Map<String, Object> chart = AgentActivityFunctions.runsPerDayChart(period(day, day), true, false);
		assertEquals(List.of(1L), sums(chart));
		assertEquals("The last series counts the waiting runs.", List.of(1L),
			datasets(chart).get(5).get(ActivityCharts.DATA));
		assertEquals(running, AgentActivity.runningRuns().size());
		assertFalse(AgentActivity.runningRuns().contains(waiting));
		assertNull(waiting.tValueByName(AgentExecution.DURATION_SECONDS_ATTR));
	}

	/** A long period has a bar for each month, the first of which starts with the period. */
	public void testRunsPerMonth() {
		LocalDate first = LocalDate.of(2025, 1, 15);
		run("too early", at(first.minusDays(1), LocalTime.NOON));
		run("january", at(first, LocalTime.NOON));
		run("june", at(LocalDate.of(2025, 6, 1), LocalTime.NOON));

		Map<String, Object> chart =
			AgentActivityFunctions.runsPerDayChart(period(first, LocalDate.of(2025, 6, 2)), true, false);
		assertEquals(List.of("01.2025", "02.2025", "03.2025", "04.2025", "05.2025", "06.2025"), labels(chart));
		assertEquals(List.of(1L, 0L, 0L, 0L, 0L, 1L), sums(chart));

		assertEquals("A period of 120 days is still shown by day.", 121,
			labels(AgentActivityFunctions.runsPerDayChart(period(first, first.plusDays(120)), true, false)).size());
	}

	/** Thinking tokens are part of the output tokens and must not count twice. */
	public void testTokensPerDay() {
		LocalDate today = LocalDate.now(ZONE);
		consumed("thinking", at(today, LocalTime.MIDNIGHT), usage -> {
			usage.setInputTokens(100);
			usage.setOutputTokens(50);
			usage.setThinkingTokens(20);
			usage.setCacheReadTokens(5);
		});
		consumed("yesterday", new Date(at(today, LocalTime.MIDNIGHT).getTime() - 1), usage -> usage.setInputTokens(7));

		Map<String, Object> chart = AgentActivityFunctions.tokensPerDayChart(period(today, today), true, false);
		assertEquals(List.of(100L, 30L, 20L, 5L, 0L),
			datasets(chart).stream().map(dataset -> ((List<?>) dataset.get(ActivityCharts.DATA)).get(0)).toList());
	}

	/** The ten highest, the highest first. */
	public void testRankings() {
		for (int n = 1; n <= 12; n++) {
			String agent = String.format("agent-%02d", n);
			int billable = n * (100 - n);
			for (int i = 0; i < n; i++) {
				run(agent, new Date());
			}
			consumed(agent, new Date(), usage -> {
				usage.setModel(agent.endsWith("12") ? null : "model-" + agent);
				usage.setInputTokens(billable - 10);
				usage.setOutputTokens(10);
				usage.setCacheReadTokens(1_000_000);
			});
		}
		Map<String, Object> topAgents = AgentActivityFunctions.topAgentsChart(null, true, false);
		assertEquals(IntStream.range(0, 10).mapToObj(n -> String.format("agent-%02d", 12 - n)).toList(),
			labels(topAgents));
		assertEquals(List.of(12L, 11L, 10L, 9L, 8L, 7L, 6L, 5L, 4L, 3L), sums(topAgents));

		Map<String, Object> byAgent = AgentActivityFunctions.tokensByAgentChart(null, true, false);
		assertEquals("agent-12", labels(byAgent).get(0));
		assertEquals(12 * 88L, sums(byAgent).get(0).longValue());

		Map<String, Object> byModel = AgentActivityFunctions.tokensByModelChart(null, true, false);
		assertEquals("Usage without a model has an empty name.", "", labels(byModel).get(0));
		assertEquals("model-agent-11", labels(byModel).get(1));
	}

	/** One series per currency: an amount no rate converts is never added to a converted one. */
	public void testCostByAccount() {
		LocalDate today = LocalDate.now(ZONE);
		Date converted = at(today.minusDays(1), LocalTime.NOON);
		_rates.close();
		_rates = CostConversion.override(EUR,
			day -> day.before(converted) ? OptionalDouble.empty() : OptionalDouble.of(USD_RATE));

		consumed("converted", converted, usage -> usage.setCost(4));
		consumed("in dollars", at(today.minusDays(5), LocalTime.NOON), usage -> usage.setCost(1));
		consumed("without cost", converted, usage -> usage.setInputTokens(5));

		Map<String, Object> chart = AgentActivityFunctions.costByAccountChart(null, true, false);
		assertEquals(1, labels(chart).size());
		assertEquals(List.of(EUR, Money.USD),
			datasets(chart).stream().map(dataset -> dataset.get(ActivityCharts.LABEL)).toList());
		assertEquals(List.of(2.0), datasets(chart).get(0).get(ActivityCharts.DATA));
		assertEquals(List.of(1.0), datasets(chart).get(1).get(ActivityCharts.DATA));
		Map<?, ?> scales = (Map<?, ?>) ((Map<?, ?>) chart.get(ActivityCharts.OPTIONS)).get(ActivityCharts.SCALES);
		assertEquals("Small amounts are not rounded away.", ActivityCharts.amounts(),
			((Map<?, ?>) scales.get(ActivityCharts.X)).get(ActivityCharts.TICKS));
		assertEquals("2.00 EUR + 1.00 USD",
			AgentActivityFunctions.periodFigures(null, false).get(ActivityFigures.COST));

		assertEquals(List.of("converted", "in dollars"),
			labels(AgentActivityFunctions.costByAgentChart(null, true, false)));
		TLObject week = period(today.minusDays(6), today);
		Map<String, Object> perDay = AgentActivityFunctions.costPerDayChart(week, true, false);
		assertEquals(7, labels(perDay).size());
		assertEquals(List.of(EUR, Money.USD),
			datasets(perDay).stream().map(dataset -> dataset.get(ActivityCharts.LABEL)).toList());
		assertEquals(List.of(0.0, 0.0, 0.0, 0.0, 0.0, 2.0, 0.0), datasets(perDay).get(0).get(ActivityCharts.DATA));
		assertEquals(List.of(0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0), datasets(perDay).get(1).get(ActivityCharts.DATA));

		List<Map<String, Object>> rows = AgentActivityFunctions.usage(week, false);
		assertEquals(Set.of("converted 2.0 EUR", "in dollars 1.0 USD", "without cost null null"),
			rows.stream().map(row -> row.get(UsageRows.AGENT) + " " + row.get(UsageRows.COST) + " "
				+ row.get(UsageRows.CURRENCY)).collect(Collectors.toSet()));
	}

	/** The models with their cost, the most expensive first. */
	public void testCostByModel() {
		consumed("agent", new Date(), usage -> {
			usage.setModel("cheap");
			usage.setCost(1);
		});
		consumed("agent", new Date(), usage -> {
			usage.setModel("expensive");
			usage.setCost(3);
		});

		Map<String, Object> chart = AgentActivityFunctions.costByModelChart(null, false, false);
		assertEquals(List.of("expensive", "cheap"), labels(chart));
		assertEquals(List.of(1.5, 0.5), datasets(chart).get(0).get(ActivityCharts.DATA));
	}

	/** The usage of a deleted account and of a deleted conversation stays, under the name of the account. */
	public void testUsageOfADeletedAccount() {
		Person account = TestPerson.createPerson("agent-activity-deleted");
		AgentSession session = _store.createSession(SessionKind.CHAT, account, "Deleted");
		HistoryUtils.updateSessionRevision();
		consumed("agent", new Date(), usage -> {
			usage.setAccount(account);
			usage.setAccountName(account.getName());
			usage.setSession(session);
			usage.setInputTokens(5);
			usage.setCost(1);
		});
		_store.deleteSession(session);
		HistoryUtils.updateSessionRevision();
		TestPerson.deletePersonAndUser(account);
		HistoryUtils.updateSessionRevision();

		assertEquals(List.of("agent-activity-deleted"),
			labels(AgentActivityFunctions.costByAccountChart(null, true, false)));
		assertEquals("agent-activity-deleted",
			AgentActivityFunctions.usage(null, false).get(0).get(UsageRows.ACCOUNT));
		assertEquals(5L, AgentActivityFunctions.periodFigures(null, false).get(ActivityFigures.TOKENS));
	}

	/** One row for each month and combination of what the ledger tells apart, conversations summed. */
	public void testUsageRows() {
		LocalDate day = LocalDate.of(2025, 5, 31);
		Consumer<UsageRecord> values = usage -> {
			usage.setProvider("provider");
			usage.setModel("model");
			usage.setInputTokens(100);
			usage.setOutputTokens(50);
			usage.setThinkingTokens(20);
			usage.setCacheReadTokens(5);
			usage.setCacheWriteTokens(2);
			usage.setCost(1);
		};
		consumed("agent", at(day.minusDays(1), LocalTime.NOON), values);
		consumed("agent", at(day, LocalTime.of(23, 0)), values.andThen(usage -> usage.setSession(_session)));
		consumed("agent", at(day.plusDays(1), LocalTime.MIDNIGHT), values);
		consumed("agent", at(day, LocalTime.NOON),
			values.andThen(usage -> usage.setPurpose(UsagePurpose.titleClassifier())));
		consumed("agent", at(day, LocalTime.NOON), values.andThen(usage -> {
			usage.setAccount(null);
			usage.setAccountName(null);
		}));
		consumed("outside", at(day.minusDays(10), LocalTime.NOON), values);

		List<Map<String, Object>> rows =
			AgentActivityFunctions.usage(period(day.minusDays(1), day.plusDays(1)), false);
		assertEquals(4, rows.size());
		Map<String, Object> answers = rows.stream()
			.filter(row -> "2025-05".equals(row.get(UsageRows.MONTH))
				&& UsagePurpose.answerClassifier().equals(row.get(UsageRows.PURPOSE))
				&& !"No account".equals(row.get(UsageRows.ACCOUNT)))
			.findFirst().get();
		assertEquals("agent", answers.get(UsageRows.AGENT));
		assertEquals("provider", answers.get(UsageRows.PROVIDER));
		assertEquals("model", answers.get(UsageRows.MODEL));
		assertEquals(200L, answers.get(UsageRows.INPUT_TOKENS));
		assertEquals(100L, answers.get(UsageRows.OUTPUT_TOKENS));
		assertEquals(40L, answers.get(UsageRows.THINKING_TOKENS));
		assertEquals(10L, answers.get(UsageRows.CACHE_READ_TOKENS));
		assertEquals(4L, answers.get(UsageRows.CACHE_WRITE_TOKENS));
		assertEquals("The thinking tokens are part of the output.", 314L, answers.get(UsageRows.TOKENS));
		assertEquals(1.0, answers.get(UsageRows.COST));
		assertEquals(EUR, answers.get(UsageRows.CURRENCY));
		assertEquals(1, rows.stream().filter(row -> "2025-06".equals(row.get(UsageRows.MONTH))).count());
		assertEquals(1, rows.stream()
			.filter(row -> UsagePurpose.titleClassifier().equals(row.get(UsageRows.PURPOSE))).count());
	}

	/** The script of the table evaluates the period the view passes as variable. */
	public void testUsageOfAPeriodVariable() throws Exception {
		consumed("agent", new Date(), usage -> usage.setCost(1));
		consumed("agent", at(LocalDate.now().minusDays(60), LocalTime.NOON), usage -> usage.setCost(1));

		assertEquals(1, ((Collection<?>) evalAs(PersonManager.getManager().getRoot(),
			"{period = aiActivityPeriod(30); aiActivityUsage($period)}")).size());
	}

	/** The sums of the group headers of the table are computed for the rows it shows. */
	public void testAggregatesOfTheTable() throws Exception {
		consumed("a", new Date(), usage -> {
			usage.setInputTokens(1);
			usage.setCost(1);
		});
		consumed("b", new Date(), usage -> usage.setInputTokens(2));
		Document view = DOMUtil.parse(new String(FileManager.getInstance()
			.getStream("/WEB-INF/views/tl-ai-core/admin/activity/usage-table.view.xml").readAllBytes(),
			StandardCharsets.UTF_8));
		NodeList columns = view.getElementsByTagName("computed-column");
		Map<String, Object> aggregates = new HashMap<>();
		for (int n = 0; n < columns.getLength(); n++) {
			Element column = (Element) columns.item(n);
			NodeList aggregate = column.getElementsByTagName("aggregate");
			if (aggregate.getLength() > 0) {
				aggregates.put(column.getAttribute("name"),
					script("members -> " + aggregate.item(0).getTextContent())
						.execute(AgentActivityFunctions.usage(null, false)));
			}
		}
		assertEquals(3, ((Number) aggregates.get(UsageRows.INPUT_TOKENS)).intValue());
		assertEquals(3, ((Number) aggregates.get(UsageRows.TOKENS)).intValue());
		assertEquals(0.5, ((Number) aggregates.get(UsageRows.COST)).doubleValue(), 0);
		assertEquals(EUR, aggregates.get(UsageRows.CURRENCY));
	}

	/** Usage without an account is named as such instead of leaving its bar unlabeled. */
	public void testCostWithoutAccount() {
		consumed("scheduled", new Date(), usage -> {
			usage.setAccount(null);
			usage.setAccountName(null);
			usage.setCost(1);
		});
		assertEquals(List.of("No account"), labels(AgentActivityFunctions.costByAccountChart(null, true, false)));
	}

	/** A chart without bars says why, in the language of the reader. */
	public void testEmptyCharts() {
		Map<String, Object> chart = AgentActivityFunctions.topAgentsChart(null, true, false);
		assertTrue(isEmptyTitleShown(chart));
		assertEquals("No runs in the selected period.", title(chart).get(ActivityCharts.TEXT));
		assertEquals("No recorded cost in the selected period.",
			title(AgentActivityFunctions.costByAccountChart(null, true, false)).get(ActivityCharts.TEXT));
		assertEquals("No recorded cost in the selected period.",
			title(AgentActivityFunctions.costPerDayChart(null, true, false)).get(ActivityCharts.TEXT));
		assertEquals("No consumption in the selected period.",
			title(AgentActivityFunctions.tokensPerDayChart(null, true, false)).get(ActivityCharts.TEXT));

		LocalDate tomorrow = LocalDate.now(ZONE).plusDays(1);
		assertEquals("The selected period lies in the future.",
			title(AgentActivityFunctions.runsPerDayChart(period(tomorrow, tomorrow), true, false))
				.get(ActivityCharts.TEXT));

		ThreadContext.getThreadContext().setCurrentLocale(Locale.GERMAN);
		assertEquals("Keine Läufe im gewählten Zeitraum.",
			title(AgentActivityFunctions.topAgentsChart(null, true, false)).get(ActivityCharts.TEXT));
	}

	/** Only a renderer without colors of its own needs them in the configuration. */
	public void testColors() {
		run("colored", new Date());
		for (Map<String, Object> dataset : datasets(AgentActivityFunctions.runsPerDayChart(null, true, false))) {
			assertNotNull(dataset.get(ActivityCharts.BACKGROUND_COLOR));
		}
		for (Map<String, Object> dataset : datasets(AgentActivityFunctions.runsPerDayChart(null, false, false))) {
			assertFalse(dataset.containsKey(ActivityCharts.BACKGROUND_COLOR));
		}
		assertEquals("The theme knows what the color of an outcome means.",
			List.of("success", "error", "warning", "neutral", "brand", "info"),
			datasets(AgentActivityFunctions.runsPerDayChart(null, false, false)).stream()
				.map(dataset -> dataset.get(ActivityCharts.COLOR_ROLE)).toList());
	}

	public void testCancel() {
		AgentExecution running = run("running", new Date());
		AgentExecution done = run("done", new Date(),
			run -> run.setStatus(TlAiExecutionFactory.getCOMPLETEExecutionStatusClassifier()));
		AgentExecution waiting = run("waiting", new Date(),
			run -> run.setStatus(ExecutionStatus.waitingClassifier()));
		Person admin = PersonManager.getManager().getRoot();

		as(admin, () -> {
			assertNull(AgentActivityFunctions.cancelObstacle(waiting));
			assertEquals(I18NConstants.REQUEST_CANCEL_SENT, AgentActivityFunctions.requestCancel(waiting));
			assertEquals(I18NConstants.REQUEST_CANCEL_DISABLED_NO_RUN, AgentActivityFunctions.cancelObstacle(null));
			assertEquals(I18NConstants.REQUEST_CANCEL_DISABLED_TERMINAL,
				AgentActivityFunctions.cancelObstacle(done));
			assertEquals(I18NConstants.REQUEST_CANCEL_DISABLED_TERMINAL, AgentActivityFunctions.requestCancel(done));
			assertNull(AgentActivityFunctions.cancelObstacle(running));
		});
		Person other = TestPerson.createPerson("agent-activity-other");
		as(other, () -> {
			assertEquals(I18NConstants.REQUEST_CANCEL_DISABLED_DENIED, RunCancellation.obstacle(running));
			assertEquals(I18NConstants.REQUEST_CANCEL_DISABLED_DENIED, RunCancellation.request(running));
		});
		assertFalse(_store.isCancelRequested(running));

		as(admin, () -> assertEquals(I18NConstants.REQUEST_CANCEL_SENT,
			AgentActivityFunctions.requestCancel(running)));
		HistoryUtils.updateSessionRevision();
		assertTrue(_store.isCancelRequested(running));
		as(admin, () -> assertEquals(I18NConstants.REQUEST_CANCEL_DISABLED_PENDING,
			AgentActivityFunctions.cancelObstacle(running)));
	}

	/** An account that may read none of the runs learns nothing about them, not even when they were. */
	public void testNoRights() throws Exception {
		LocalDate today = LocalDate.now(ZONE);
		AgentExecution failed = run("failed", new Date(), run -> {
			run.setStatus(TlAiExecutionFactory.getERRORExecutionStatusClassifier());
			run.setInputTokens(100L);
			run.setCost(1.0);
		});
		AgentExecution running = run("running", at(today.minusDays(400), LocalTime.NOON));
		ask(running, "r-1", null);
		consumed("failed", at(today.minusDays(500), LocalTime.NOON), usage -> usage.setInputTokens(1));
		consumed("failed", new Date(), usage -> {
			usage.setInputTokens(100);
			usage.setCost(1);
		});
		Person stranger = TestPerson.createPerson("agent-activity-stranger");

		for (String call : List.of("aiActivityRuns()", "aiActivityFailedRuns()", "aiActivitySessions()",
			"aiActivityRequests()", "aiActivityRequestsAndWaiting()", "aiActivityRunningRuns()", "aiActivityWaitingRequests()",
			"aiActivityUsage()")) {
			assertEquals(call, 0, ((Collection<?>) evalAs(stranger, call)).size());
			assertFalse(call, ((Collection<?>) evalAs(PersonManager.getManager().getRoot(), call)).isEmpty());
		}
		for (Map<?, ?> figures : List.of((Map<?, ?>) evalAs(stranger, "aiActivityPeriodFigures()"),
			(Map<?, ?>) evalAs(stranger, "aiActivityCurrentFigures()"))) {
			figures.forEach((name, value) -> assertTrue(name + ": " + value,
				value == null || "0".equals(value) || value instanceof Number number && number.longValue() == 0));
		}
		for (String chart : CHARTS) {
			Map<String, Object> config = chartAs(stranger, chart);
			assertTrue(chart, isEmptyTitleShown(config));
			assertEquals(chart, 0L, sums(config).stream().mapToLong(Long::longValue).sum());
			assertFalse(chart, isEmptyTitleShown(chartAs(PersonManager.getManager().getRoot(), chart)));
		}
		assertEquals("The start of an invisible run is not disclosed.", today,
			ActivityPeriod.of((TLObject) evalAs(stranger, "aiActivityPeriod(0)")).first());
		assertEquals(today.minusDays(500),
			ActivityPeriod.of((TLObject) evalAs(PersonManager.getManager().getRoot(), "aiActivityPeriod(0)")).first());
		as(stranger, () -> assertEquals("Not even that the run has ended.",
			I18NConstants.REQUEST_CANCEL_DISABLED_DENIED, AgentActivityFunctions.cancelObstacle(failed)));
	}

	/**
	 * An account that may read one of the runs gets exactly that one in lists, and in what counts runs.
	 * The usage records are for administrators, also those of the account itself.
	 */
	public void testRightsOnOneRun() throws Exception {
		LocalDate today = LocalDate.now(ZONE);
		AgentExecution own = run("own", at(today.minusDays(2), LocalTime.NOON), run -> {
			run.setModel("own-model");
			run.setInputTokens(100L);
			run.setCost(1.0);
		});
		consumed("own", new Date(), usage -> {
			usage.setInputTokens(100);
			usage.setCost(1);
		});
		Person other = TestPerson.createPerson("agent-activity-foreign");
		AgentSession foreignSession = _store.createSession(SessionKind.CHAT, other, "Foreign");
		HistoryUtils.updateSessionRevision();
		for (int days : List.of(0, 50)) {
			run(foreignSession, "foreign-" + days, at(today.minusDays(days), LocalTime.NOON), run -> {
				run.setModel("foreign-model");
				run.setInputTokens(7_000L);
				run.setCost(70.0);
			});
		}

		assertEquals(List.of(own), List.copyOf((Collection<?>) evalAs(owner, "aiActivityRuns()")));
		assertEquals(List.of(own), List.copyOf((Collection<?>) evalAs(owner, "aiActivityRunningRuns()")));
		assertEquals(List.of(_session), List.copyOf((Collection<?>) evalAs(owner, "aiActivitySessions()")));
		Map<?, ?> figures = (Map<?, ?>) evalAs(owner, "aiActivityPeriodFigures()");
		assertEquals(1, ((Number) figures.get(ActivityFigures.RUNS)).intValue());
		assertEquals("0", figures.get(ActivityFigures.TOKENS_TEXT));
		assertNull(figures.get(ActivityFigures.COST));
		Map<?, ?> allFigures =
			(Map<?, ?>) evalAs(PersonManager.getManager().getRoot(), "aiActivityPeriodFigures()");
		assertEquals("100", allFigures.get(ActivityFigures.TOKENS_TEXT));
		assertEquals("0.50 EUR", allFigures.get(ActivityFigures.COST));
		assertEquals(1,
			((Number) ((Map<?, ?>) evalAs(owner, "aiActivityCurrentFigures()")).get(ActivityFigures.RUNNING)).intValue());
		assertEquals(today.minusDays(2),
			ActivityPeriod.of((TLObject) evalAs(owner, "aiActivityPeriod(0)")).first());

		assertEquals(List.of("own"), labels(chartAs(owner, "aiActivityTopAgentsChart")));
		assertEquals(List.of(), labels(chartAs(owner, "aiActivityTokensByAgentChart")));
		assertEquals(List.of(), labels(chartAs(owner, "aiActivityCostByAccountChart")));
		assertEquals(1L,
			sums(chartAs(owner, "aiActivityRunsPerDayChart")).stream().mapToLong(Long::longValue).sum());

		assertEquals("An administrator sees the runs of all accounts.", 2,
			((Collection<?>) evalAs(PersonManager.getManager().getRoot(), "aiActivityRuns()")).size());
		assertEquals("A script without access checks sees all.", 2, AgentActivityFunctions.runs(null, false).size());
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> chartAs(Person person, String chart) throws ConfigurationException {
		return (Map<String, Object>) evalAs(person, chart + "()");
	}

	/** The result of the given script evaluated with the access rights of the given account. */
	private static Object evalAs(Person person, String script) throws ConfigurationException {
		QueryExecutor executor = script(script);
		Object[] result = { null };
		as(person, () -> result[0] = executor.execute());
		return result[0];
	}

	private static QueryExecutor script(String script) throws ConfigurationException {
		return QueryExecutor.compile(ExprFormat.INSTANCE.getValue("script", script));
	}

	/** Runs the given code for the given account, with access checks. */
	private static void as(Person person, Runnable job) {
		ThreadContext.<Void, RuntimeException, RuntimeException> withSecurityChecks(true, () -> {
			TLContextManager.inPersonContext(person, () -> {
				// Independent of the language of the account.
				ThreadContext.getThreadContext().setCurrentLocale(Locale.ENGLISH);
				job.run();
			});
			return null;
		});
	}

	private AgentExecution run(String agentName, Date startedAt) {
		return run(agentName, startedAt, run -> {
			// Nothing but the mandatory values.
		});
	}

	/** Creates a run in progress and applies the given changes. */
	private AgentExecution run(String agentName, Date startedAt, Consumer<AgentExecution> changes) {
		return run(_session, agentName, startedAt, changes);
	}

	private static AgentExecution run(AgentSession session, String agentName, Date startedAt,
			Consumer<AgentExecution> changes) {
		TLClassifier running = TlAiExecutionFactory.getRUNNINGExecutionStatusClassifier();
		return inTransaction(() -> {
			AgentExecution result = TlAiExecutionFactory.getInstance().createAgentExecution();
			session.addExecution(result);
			result.setRunId("run-" + agentName);
			result.setAgentName(agentName);
			result.setStatus(running);
			result.setStartedAt(startedAt);
			changes.accept(result);
			return result;
		});
	}

	/** Records usage of the {@link #owner} without tokens and cost, and applies the given changes. */
	private static UsageRecord consumed(String agentName, Date hour, Consumer<UsageRecord> changes) {
		UsageRecord record = inTransaction(() -> {
			UsageRecord result = TlAiExecutionFactory.getInstance().createUsageRecord();
			result.setStartOfHour(hour);
			result.setAccount(owner);
			result.setAccountName(owner.getName());
			result.setAgent(agentName);
			result.setPurpose(UsagePurpose.answerClassifier());
			result.setInputTokens(0);
			result.setOutputTokens(0);
			result.setThinkingTokens(0);
			result.setCacheReadTokens(0);
			result.setCacheWriteTokens(0);
			result.setCost(0);
			changes.accept(result);
			return result;
		});
		HistoryUtils.updateSessionRevision();
		return record;
	}

	/** Asks the given person, or everybody if there is none. */
	private InteractionRequest ask(AgentExecution run, String requestId, Person responder) {
		InteractionRequest result =
			_store.createInteraction(run, InteractionType.QUESTION, requestId, null, "Really?", null);
		HistoryUtils.updateSessionRevision();
		return inTransaction(() -> {
			result.setResponder(responder);
			return result;
		});
	}

	private static <T> T inTransaction(java.util.function.Supplier<T> job) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			T result = job.get();
			tx.commit();
			return result;
		}
	}

	/** A point in time given in {@link #ZONE}. */
	private static Date at(LocalDate day, LocalTime time) {
		return Date.from(day.atTime(time).atZone(ZONE).toInstant());
	}

	/** A period as the two date fields of a view fill it. */
	private static TLObject period(LocalDate first, LocalDate last) {
		return new ActivityPeriod(ActivityPeriod.CUSTOM, first, last, TimeZones.systemTimeZone().toZoneId()).toObject();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> child(Map<String, Object> map, String key) {
		return (Map<String, Object>) map.get(key);
	}

	private static List<?> labels(Map<String, Object> chart) {
		return (List<?>) child(chart, ActivityCharts.DATA).get(ActivityCharts.LABELS);
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> datasets(Map<String, Object> chart) {
		return (List<Map<String, Object>>) child(chart, ActivityCharts.DATA).get(ActivityCharts.DATASETS);
	}

	/** For each label, the sum over all series. */
	private static List<Long> sums(Map<String, Object> chart) {
		return IntStream.range(0, labels(chart).size())
			.mapToObj(n -> datasets(chart).stream()
				.mapToLong(dataset -> ((Number) ((List<?>) dataset.get(ActivityCharts.DATA)).get(n)).longValue())
				.sum())
			.toList();
	}

	private static Map<String, Object> title(Map<String, Object> chart) {
		return child(child(child(chart, ActivityCharts.OPTIONS), ActivityCharts.PLUGINS), ActivityCharts.TITLE);
	}

	private static boolean isEmptyTitleShown(Map<String, Object> chart) {
		return ((Boolean) title(chart).get(ActivityCharts.DISPLAY)).booleanValue();
	}

	/** Creates the test suite: KB + PersonManager (for real owners) around the store. */
	public static Test suite() {
		Test test = new TestSuite(TestAgentActivityFunctions.class);
		test = ServiceTestSetup.createSetup(test,
			ModelService.Module.INSTANCE,
			AccessManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			AgentExecutionStore.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}
}
