/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.time.Instant;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntConsumer;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.PermissionDecision;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.cost.RunCosts;
import com.top_logic.ai.core.agent.event.AgentEvent.RunCompleted;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.UsageLedger.AccountSpend;
import com.top_logic.ai.core.execution.UsageLedger.Purpose;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.ai.core.limits.BudgetAllowance;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.ai.core.limits.RunLimitsConfig;
import com.top_logic.ai.core.memory.ByteBasedTokenEstimator;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.memory.SummarizingStrategy;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelCost;
import com.top_logic.ai.core.security.RunAuthorization;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.util.model.ModelService;

/**
 * What the {@link UsageLedger} records of the requests of the agents, and what stays of it when the
 * conversation, its subject or the account is deleted.
 */
public class TestUsageLedger extends BasicTestCase {

	private static final String MODEL = "test-model";

	private static final String SUMMARY_MODEL = "summary-model";

	/** What the summary of {@link #runCompacting} counts against a budget. */
	private static final long SUMMARY_TOKENS = 60;

	private static final String PROVIDER = "test-provider";

	private static final String AGENT = "test-agent";

	private static final long HOUR = 3600_000L;

	private static final long DAY = 24 * HOUR;

	private static final TokenUsage USAGE = new TokenUsage(100, 20, 5, 30, 7);

	/** What {@link #USAGE} counts against a budget: the thinking tokens are part of the output. */
	private static final long TOKENS = 157;

	private static final ToolSchema LOOK = new ToolSchema("look", "Looks.", "{\"type\":\"object\"}");

	/** Makes every account name unique within the suite. */
	private static int _accounts;

	private AgentExecutionStore _store;

	private UsageLedger _ledger;

	/** */
	public static Test suite() {
		Test test = new TestSuite(TestUsageLedger.class);
		test = ServiceTestSetup.createSetup(test,
			ModelService.Module.INSTANCE,
			AgentExecutionStore.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_store = AgentExecutionStore.getInstance();
		_ledger = _store.usageLedger();
	}

	/** The requests of one hour with the same characteristics add up in one record. */
	public void testRequestsOfAnHourShareARecord() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		Date time = new Date(UsageLedger.startOfHour(new Date()).getTime() + 10);

		book(attribution(session), time);
		book(attribution(session), new Date(time.getTime() + HOUR - 20));

		UsageRecord record = onlyRecord(account);
		assertEquals(UsageLedger.startOfHour(time).getTime(), record.getStartOfHour().getTime());
		assertEquals(account.getName(), record.getAccountName());
		assertEquals(session, record.getSession());
		assertEquals(AGENT, record.getAgent());
		assertEquals(PROVIDER, record.getProvider());
		assertEquals(MODEL, record.getModel());
		assertEquals(UsagePurpose.answerClassifier(), record.getPurpose());
		assertEquals(200, record.getInputTokens());
		assertEquals(40, record.getOutputTokens());
		assertEquals(10, record.getThinkingTokens());
		assertEquals(60, record.getCacheReadTokens());
		assertEquals(14, record.getCacheWriteTokens());
		assertEquals(4.0, record.getCost(), 1e-9);
		assertEquals(2 * TOKENS, tokens(account, null));
	}

	/** Another hour, model, agent, provider, purpose or conversation has a record of its own. */
	public void testOtherCharacteristicsHaveTheirOwnRecord() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		String id = ExecutionRecorder.conversationIdOf(session);
		Date now = new Date();

		book(attribution(session), now);
		book(attribution(session), new Date(now.getTime() - HOUR));
		book(new UsageAttribution(account, id, AGENT, PROVIDER, "other-model", Purpose.ANSWER), now);
		book(new UsageAttribution(account, id, "other-agent", PROVIDER, MODEL, Purpose.ANSWER), now);
		book(new UsageAttribution(account, id, AGENT, "other-provider", MODEL, Purpose.ANSWER), now);
		book(new UsageAttribution(account, id, AGENT, PROVIDER, MODEL, Purpose.SUMMARY), now);
		book(attribution(newSession(account)), now);

		assertEquals(7, records(account).size());
		assertEquals(7 * TOKENS, tokens(account, null));
	}

	/** Every purpose has its classifier in the model. */
	public void testEveryPurposeIsInTheModel() {
		for (Purpose purpose : Purpose.values()) {
			assertNotNull(purpose.name(), purpose.classifier());
		}
		assertEquals(Purpose.values().length, UsagePurpose.type().getClassifiers().size());
	}

	/** Two records for the same characteristics, as the nodes of a cluster write them, are summed. */
	public void testDuplicatesAreSummed() {
		Person account = freshAccount();
		book(attribution(newSession(account)), new Date());
		UsageRecord record = onlyRecord(account);
		try (Transaction tx = begin()) {
			UsageRecord duplicate = TlAiExecutionFactory.getInstance().createUsageRecord();
			for (com.top_logic.model.TLStructuredTypePart part : record.tType().getAllParts()) {
				if (!part.isDerived()) {
					duplicate.tUpdate(part, record.tValue(part));
				}
			}
			tx.commit();
		}

		assertEquals(2 * TOKENS, tokens(account, null));
	}

	/** A record counts in full when its hour overlaps the window, and not at all otherwise. */
	public void testOnlyTheWindowCounts() {
		Person account = freshAccount();
		Date hour = UsageLedger.startOfHour(new Date(System.currentTimeMillis() - 5 * HOUR));
		book(attribution(newSession(account)), hour);

		assertEquals(TOKENS, tokens(account, new Date(hour.getTime() - 1)));
		assertEquals("The last minute of the hour is in the window.",
			TOKENS, tokens(account, new Date(hour.getTime() + 59 * 60_000L)));
		assertEquals("The hour has passed when the window starts.",
			0, tokens(account, new Date(hour.getTime() + HOUR)));
	}

	/** The usage of one account does not count for another. */
	public void testAnotherAccountIsUnaffected() {
		Person account = freshAccount();
		Person other = freshAccount();
		book(attribution(newSession(account)), new Date());

		assertEquals(TOKENS, tokens(account, null));
		assertEquals(0, tokens(other, null));
	}

	/** A request that consumed nothing leaves no record. */
	public void testNothingConsumedLeavesNoRecord() {
		Person account = freshAccount();
		_ledger.record(attribution(newSession(account)), TokenUsage.EMPTY, Money.zero(Money.USD), new Date());

		assertEquals(0, records(account).size());
	}

	/** Deleting the chat does not lower what its account spent. */
	public void testTheSpendSurvivesDeletingTheChat() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		finishedRun(session, null, "delete-session");
		assertEquals(TOKENS, tokens(account, null));

		_store.deleteSession(session);

		assertSpendWithoutSession(account, TOKENS);
	}

	/** Nor does deleting the session without the store, as the generic UI or a script does it. */
	public void testTheSpendSurvivesDeletingTheSessionObject() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		book(attribution(session), new Date());
		assertEquals(session, onlyRecord(account).getSession());

		try (Transaction tx = begin()) {
			session.tDelete();
			tx.commit();
		}

		assertSpendWithoutSession(account, TOKENS);
	}

	/** Truncating a chat deletes its runs with their sub-agent runs, and none of their usage. */
	public void testTheSpendSurvivesTruncatingTheChat() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		AgentExecution lead = finishedRun(session, null, "truncate-lead");
		finishedRun(session, lead, "truncate-child");
		HistoryUtils.updateSessionRevision();
		_store.writeTurns(lead, List.of(PersistedTurn.create().setId("truncate-turn").setTurnNumber(1)));
		HistoryUtils.updateSessionRevision();
		assertEquals(2, _store.executionsOf(session).size());
		assertEquals(2 * TOKENS, tokens(account, null));

		assertEquals(1, _store.truncateConversation(session, 0));

		HistoryUtils.updateSessionRevision();
		assertEquals("The run is deleted with its sub-agent run.", 0, _store.executionsOf(session).size());
		assertEquals(2 * TOKENS, tokens(account, null));
	}

	/** Deleting the subject of the conversation clears the reference to it alone. */
	public void testTheRecordSurvivesDeletingTheSubject() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		AgentSession subject = newSession(null);
		_store.setSubject(session, subject);
		book(attribution(session), new Date());
		assertEquals(subject, onlyRecord(account).getSubject());

		_store.deleteSession(subject);

		UsageRecord record = onlyRecord(account);
		assertNull(record.getSubject());
		assertEquals(session, record.getSession());
	}

	/** Deleting the account keeps its records with its name. */
	public void testTheRecordSurvivesDeletingTheAccount() {
		Person account = freshAccount();
		String name = account.getName();
		book(attribution(newSession(account)), new Date());
		UsageRecord record = onlyRecord(account);

		TestPerson.deletePersonAndUser(account);
		HistoryUtils.updateSessionRevision();

		assertTrue(record.tValid());
		assertNull(record.getAccount());
		assertEquals(name, record.getAccountName());
		assertEquals(USAGE.inputTokens(), record.getInputTokens());
	}

	/** The usage of a chat that was deleted while its run goes on is recorded without the session. */
	public void testUsageOfADeletedSessionIsRecorded() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		UsageAttribution attribution = attribution(session);
		_store.deleteSession(session);

		book(attribution, new Date());

		assertSpendWithoutSession(account, TOKENS);
	}

	/** Usage nobody is accountable for is recorded, too. */
	public void testUsageWithoutAnAccountIsRecorded() {
		String agent = "agent-without-account";
		UsageAttribution attribution = new UsageAttribution(null, null, agent, null, MODEL, Purpose.TITLE);

		book(attribution, new Date());
		book(attribution, new Date());

		List<UsageRecord> records = allRecords().stream().filter(r -> agent.equals(r.getAgent())).toList();
		assertEquals(2 * TOKENS, records.stream().mapToLong(TestUsageLedger::tokensOf).sum());
		assertNull(records.get(0).getAccount());
		assertNull(records.get(0).getAccountName());
		assertNull(records.get(0).getSession());
	}

	/** Names longer than their columns are cut, and still find their record again. */
	public void testLongNamesAreCut() {
		Person account = freshAccount();
		UsageAttribution attribution =
			new UsageAttribution(account, "no session", "a".repeat(300), PROVIDER, "m".repeat(300), Purpose.ANSWER);
		Date now = new Date();
		book(attribution, now);
		book(attribution, now);

		UsageRecord record = onlyRecord(account);
		assertEquals("a".repeat(255), record.getAgent());
		assertEquals(2 * TOKENS, tokensOf(record));
	}

	/** The cleanup deletes what is older than the retention time, and nothing else. */
	public void testTheCleanupDeletesExpiredRecordsOnly() {
		Person account = freshAccount();
		Date now = new Date();
		AgentSession session = newSession(account);
		book(attribution(session), new Date(now.getTime() - 12 * DAY));
		book(attribution(session), new Date(now.getTime() - 9 * DAY));
		book(attribution(session), now);

		assertEquals("0 keeps the records forever.", 0, new UsageLedger(_store, 0).deleteExpired(now));
		assertEquals(3, records(account).size());

		assertTrue(new UsageLedger(_store, 10).deleteExpired(now) >= 1);

		List<UsageRecord> left = records(account);
		assertEquals(2, left.size());
		assertEquals(UsageLedger.startOfHour(new Date(now.getTime() - 9 * DAY)), left.get(0).getStartOfHour());
		assertEquals("Nothing is left to delete.", 0, new UsageLedger(_store, 10).deleteExpired(now));
	}

	/** A record the budgets still count is kept, however short the retention time is. */
	public void testTheCleanupKeepsTheWindowOfTheBudget() {
		Person account = freshAccount();
		Date now = new Date();
		book(attribution(newSession(account)), new Date(now.getTime() - 3 * DAY));

		RunLimitsConfig window = RunLimitSettings.newConfig();
		window.update(window.descriptor().getProperty(RunLimitsConfig.BUDGET_WINDOW_HOURS), Integer.valueOf(96));
		try (RunLimitSettings.Overridden config = RunLimitSettings.override(window)) {
			new UsageLedger(_store, 1).deleteExpired(now);
			assertEquals(1, records(account).size());
		}

		new UsageLedger(_store, 1).deleteExpired(now);
		assertEquals("The default window is a day.", 0, records(account).size());
	}

	/** Without the environment variable, records are kept for a year. */
	public void testTheRetentionTimeIsConfigured() {
		AgentExecutionStore.Config<?> config = (AgentExecutionStore.Config<?>) _store.getConfig();
		assertEquals(365, config.getUsageRetentionDays());
	}

	/** Each request of a run is recorded once, with its tokens and its price. */
	public void testARunRecordsEachRequestOnce() {
		Person account = freshAccount();
		AgentSession session = newSession(account);

		runLoop(contextOf(account, session, RunEntryPoint.CHAT), 3);

		UsageRecord record = onlyRecord(account);
		assertEquals(3 * TOKENS, tokensOf(record));
		assertEquals("100 input tokens at 10 000 USD per million, three times.", 3.0, record.getCost(), 1e-9);
		assertEquals(MODEL, record.getModel());
		assertEquals(AGENT, record.getAgent());
		assertEquals(session, record.getSession());
		assertEquals(UsagePurpose.answerClassifier(), record.getPurpose());

		try (RunLimitSettings.Overridden rates = CostConversion.override(Money.USD, day -> null)) {
			AccountSpend spent = _ledger.spentSince(account, new Date(System.currentTimeMillis() - DAY));
			assertEquals(3 * TOKENS, spent.tokens());
			assertEquals(3.0, spent.cost(), 1e-9);
			assertTrue(spent.complete());
		}
	}

	/** A run without a session, such as one that works on a draft, counts for its account. */
	public void testARunWithoutASessionIsRecorded() {
		Person account = freshAccount();

		runLoop(contextOf(account, null, RunEntryPoint.INTERNAL), 1);

		UsageRecord record = onlyRecord(account);
		assertEquals(TOKENS, tokensOf(record));
		assertNull(record.getSession());
	}

	/** A run a script started has its own purpose. */
	public void testARunOfAScriptHasItsOwnPurpose() {
		Person account = freshAccount();

		runLoop(contextOf(account, null, RunEntryPoint.SCRIPT), 1);

		assertEquals(UsagePurpose.scriptClassifier(), onlyRecord(account).getPurpose());
	}

	/** A delegated run counts for the account of the run that delegated it, in its session. */
	public void testADelegatedRunCountsForTheAccount() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		ToolContext child =
			contextOf(account, session, RunEntryPoint.CHAT).forDelegation(TransactionScope.NOOP);
		child.executionHandle().setAgentName("sub-agent");

		runLoop(child, 2);

		UsageRecord record = onlyRecord(account);
		assertEquals(2 * TOKENS, tokensOf(record));
		assertEquals("sub-agent", record.getAgent());
		assertEquals(session, record.getSession());
	}

	/** Deleting the chat during a run neither disturbs the run nor loses its usage. */
	public void testDeletingTheChatDuringARunLosesNothing() {
		Person account = freshAccount();
		AgentSession session = newSession(account);

		int requests = runLoop(contextOf(account, session, RunEntryPoint.CHAT), 3, turn -> {
			if (turn == 1) {
				_store.deleteSession(session);
			}
		});

		assertEquals(3, requests);
		assertSpendWithoutSession(account, 3 * TOKENS);
	}

	/** A run whose purpose and conversation are stated is booked on them, without having a session. */
	public void testTheStatedScopeIsBooked() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		UsageScope title = new UsageScope(Purpose.TITLE, ExecutionRecorder.conversationIdOf(session));
		ToolContext context = contextOf(account, null, RunEntryPoint.INTERNAL).withUsageScope(title);

		runLoop(context, 1);
		runLoop(context.forDelegation(TransactionScope.NOOP), 1);

		assertNull("The run itself knows no conversation.", context.runInfo().conversationId());
		for (UsageRecord record : records(account)) {
			assertEquals(UsagePurpose.titleClassifier(), record.getPurpose());
			assertEquals(session, record.getSession());
		}
		assertEquals(2 * TOKENS, tokens(account, null));
	}

	/** The summary a run makes to go on is booked once, on its account and conversation. */
	public void testASummaryIsBookedOnTheRun() {
		assertSummaryBooked("The report was read.");
	}

	/** A summary nobody can use was paid for as well. */
	public void testAnEmptySummaryIsBooked() {
		assertSummaryBooked("");
	}

	private void assertSummaryBooked(String summary) {
		Person account = freshAccount();
		AgentSession session = newSession(account);

		RunCompleted end = runCompacting(contextOf(account, session, RunEntryPoint.CHAT), 1, summary);

		assertEquals("The run reports its own requests.", TOKENS, end.totalUsage().totalTokens());
		List<UsageRecord> records = records(account);
		assertEquals(2, records.size());
		UsageRecord booked = ofPurpose(records, UsagePurpose.summaryClassifier());
		assertEquals(SUMMARY_TOKENS, tokensOf(booked));
		assertEquals("50 input tokens at 20 000 USD per million.", 1.0, booked.getCost(), 1e-9);
		assertEquals(SUMMARY_MODEL, booked.getModel());
		assertEquals(PROVIDER, booked.getProvider());
		assertEquals(AGENT, booked.getAgent());
		assertEquals(session, booked.getSession());
		UsageRecord answer = ofPurpose(records, UsagePurpose.answerClassifier());
		assertEquals(TOKENS, tokensOf(answer));
		assertEquals(MODEL, answer.getModel());
		assertEquals(TOKENS + SUMMARY_TOKENS, tokens(account, null));
	}

	/** The summary takes from the budget of the run that makes it, once. */
	public void testASummaryUsesTheBudgetOfTheRun() {
		Person account = freshAccount();
		BudgetAllowance allowance = BudgetAllowance.of(TOKENS + SUMMARY_TOKENS);

		RunCompleted end = runCompacting(
			contextOf(account, newSession(account), RunEntryPoint.CHAT).withBudgetAllowance(allowance), 5, "Read.");

		assertEquals(StopReason.BUDGET_EXHAUSTED, end.reason());
		assertEquals(1, end.turnNumber());
		assertEquals(TOKENS + SUMMARY_TOKENS, allowance.spentTokens());
	}

	/** A change of the record that is committed meanwhile makes the ledger book in a record of its own. */
	public void testAConflictingChangeLosesNothing() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		Date hour = UsageLedger.startOfHour(new Date());
		book(attribution(session), hour);
		assertEquals(1, records(account).size());

		// This thread goes on reading at the revision before the second request.
		book(attribution(session), hour);
		_store.onWriterThread(() -> null);
		UsageLedger.book(attribution(session), account.getName(), USAGE, 2, hour);

		assertEquals("The conflicting request has its own record.", 2, records(account).size());
		assertEquals(3 * TOKENS, tokens(account, null));
	}

	/** A session deleted while a request is booked on it does not take the usage with it. */
	public void testAConflictingDeletionLosesNothing() {
		Person account = freshAccount();
		AgentSession session = newSession(account);
		UsageAttribution attribution = attribution(session);

		_store.deleteSession(session);
		UsageLedger.book(attribution, account.getName(), USAGE, 2, UsageLedger.startOfHour(new Date()));

		assertSpendWithoutSession(account, TOKENS);
	}

	// ---- helpers ----

	/** Runs a conversation that outgrew its model, so that the run starts with a summary. */
	private static RunCompleted runCompacting(ToolContext context, int turns, String summary) {
		ScriptedModel summarizer = new ScriptedModel(
			(request, turn) -> Reply.text(summary).withUsage(new TokenUsage(50, 10, 0, 0, 0)));
		ConversationMemory memory = new ConversationMemory(new Conversation(), new ByteBasedTokenEstimator(),
			new SummarizingStrategy(summarizer, PROVIDER, SUMMARY_MODEL, 512), 100_000, 50_000);
		memory.add(userMessage("x".repeat(400_000)));
		for (int n = 0; n < 5; n++) {
			memory.add(userMessage("Keep going."));
		}
		AtomicReference<RunCompleted> end = new AtomicReference<>();
		try (RunLimitSettings.Overridden prices = RunCosts.overridePrices(TestUsageLedger::price)) {
			new AgentLoop(params(turns), lookingModel(turn -> {
				// Nothing happens during the run.
			}), catalog(), memory).run(context, event -> {
				if (event instanceof RunCompleted completed) {
					end.set(completed);
				}
			});
		}
		assertEquals("One summary makes room for the whole run.", 1, summarizer.requests().size());
		return end.get();
	}

	private static UsageRecord ofPurpose(List<UsageRecord> records, TLClassifier purpose) {
		List<UsageRecord> result = records.stream().filter(record -> purpose.equals(record.getPurpose())).toList();
		assertEquals(1, result.size());
		return result.get(0);
	}

	/** The summary model costs twice as much as the others. */
	private static ModelCost price(String model) {
		return new ModelCost(SUMMARY_MODEL.equals(model) ? 20_000 : 10_000, 0, 0.0, 0.0, null, null, null, List.of());
	}

	private static AgentParams params(int turns) {
		return new AgentParams(MODEL, "You are a test assistant.", turns, AgentParams.DEFAULT_MAX_OUTPUT_TOKENS);
	}

	/** A model that asks for the same tool every turn. */
	private static ScriptedModel lookingModel(IntConsumer duringTurn) {
		return new ScriptedModel((request, turn) -> {
			duringTurn.accept(turn);
			return Reply.of(new TextContent("Looking."), new ToolCall("call-" + turn, LOOK.name(), "{}"))
				.withUsage(USAGE);
		});
	}

	private static ToolCatalog catalog() {
		ToolCatalog result = new ToolCatalog();
		result.register(ToolStubs.builder(LOOK.name()).description(LOOK.description()).schema(LOOK).build());
		result.freeze();
		return result;
	}

	private static UserMessage userMessage(String text) {
		return new UserMessage(UUID.randomUUID().toString(), Instant.now(), List.of(new TextContent(text)));
	}

	private int runLoop(ToolContext context, int turns) {
		return runLoop(context, turns, turn -> {
			// Nothing happens during the run.
		});
	}

	/** Runs a model that asks for the same tool every turn until the turn limit ends the run. */
	private int runLoop(ToolContext context, int turns, IntConsumer duringTurn) {
		ScriptedModel provider = lookingModel(duringTurn);
		Conversation conversation = new Conversation();
		conversation.add(userMessage("Keep going."));
		try (RunLimitSettings.Overridden prices = RunCosts.overridePrices(TestUsageLedger::price)) {
			new AgentLoop(params(turns), provider, catalog()).run(conversation, context, event -> {
				// Only the ledger is of interest.
			});
		}
		return provider.requests().size();
	}

	private static ToolContext contextOf(Person account, AgentSession session, RunEntryPoint entryPoint) {
		CancellationToken token = new CancellationToken();
		RunAuthorization authorization = new RunAuthorization(null, null, null, account, Set.of());
		RunPrincipal principal = new RunPrincipal(account, entryPoint, false);
		ToolContext result = new ToolContext(new SecurityContext() {

			@Override
			public boolean hasToolPermission(Tool tool) {
				return true;
			}

			@Override
			public ExecutionMode executionMode() {
				return ExecutionMode.DEVELOPMENT;
			}

			@Override
			public PermissionDecision checkApproval(Tool tool, ToolCall toolCall) {
				return new PermissionDecision.Allowed();
			}

			@Override
			public RunAuthorization runAuthorization() {
				return authorization;
			}

			@Override
			public RunPrincipal principal() {
				return principal;
			}
		}, ApprovalCallback.AUTO_APPROVE, new TransactionScope(token), token);
		result.executionHandle().setAgentName(AGENT);
		result.executionHandle().setConversationId(ExecutionRecorder.conversationIdOf(session));
		return result;
	}

	private AgentExecution finishedRun(AgentSession session, AgentExecution parent, String runId) {
		AgentExecution run = _store.beginExecution(session, runId, AGENT, MODEL, PROVIDER, parent);
		book(attribution(session), new Date());
		_store.finishExecutionWithLatestTurns(run, ExecutionStatus.COMPLETE, null, null, USAGE,
			new Money(2, Money.USD), () -> null, null);
		HistoryUtils.updateSessionRevision();
		return run;
	}

	private void book(UsageAttribution attribution, Date answeredAt) {
		_ledger.record(attribution, USAGE, new Money(2, Money.USD), answeredAt);
	}

	private static UsageAttribution attribution(AgentSession session) {
		return new UsageAttribution(session.getOwner(), ExecutionRecorder.conversationIdOf(session), AGENT, PROVIDER,
			MODEL, Purpose.ANSWER);
	}

	private AgentSession newSession(Person owner) {
		AgentSession result = _store.createSession(SessionKind.CHAT, owner, "usage-ledger");
		HistoryUtils.updateSessionRevision();
		return result;
	}

	private static Person freshAccount() {
		return TestPerson.createPerson("usage-ledger-" + (++_accounts));
	}

	private long tokens(Person account, Date since) {
		return _ledger.spentSince(account, since).tokens();
	}

	private void assertSpendWithoutSession(Person account, long tokens) {
		assertEquals(tokens, tokens(account, null));
		for (UsageRecord record : records(account)) {
			assertNull(record.getSession());
		}
	}

	private UsageRecord onlyRecord(Person account) {
		List<UsageRecord> records = records(account);
		assertEquals(1, records.size());
		return records.get(0);
	}

	/** The records of the account, oldest first. */
	private List<UsageRecord> records(Person account) {
		return allRecords().stream().filter(record -> account.equals(record.getAccount())).toList();
	}

	private List<UsageRecord> allRecords() {
		// The ledger does not wait for its writes; this does.
		_store.onWriterThread(() -> null);
		HistoryUtils.updateSessionRevision();
		return MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getUsageRecordType(), TLObject.class).stream()
			.map(UsageRecord.class::cast)
			.sorted(Comparator.comparing(UsageRecord::getStartOfHour))
			.toList();
	}

	private static long tokensOf(UsageRecord record) {
		return record.getInputTokens() + record.getOutputTokens() + record.getCacheReadTokens()
			+ record.getCacheWriteTokens();
	}

	private static Transaction begin() {
		return PersistencyLayer.getKnowledgeBase().beginTransaction();
	}

}
