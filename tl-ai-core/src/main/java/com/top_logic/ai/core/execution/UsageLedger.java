/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TimeZone;

import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.knowledge.search.BranchParam;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.RangeParam;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.RefetchTimeout;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;

/**
 * What the accounts consumed of the models: tokens and cost, kept independently of the
 * conversations they were spent in.
 *
 * <p>
 * Every answered request to a model is {@link #record(UsageAttribution, TokenUsage, Money) recorded}
 * when its reply arrives, and one whose reply is cut off when it ends. So the usage of a run that is
 * stopped, or whose conversation is deleted while it is going, counts like any other. The requests of one hour with the same
 * {@link UsageAttribution} add up in one {@link UsageRecord}. Such a record survives the deletion of
 * the conversation, of its subject and of the account.
 * </p>
 *
 * <p>
 * Two records may stand for the same attribution and hour: the nodes of a cluster write
 * independently. A reader always sums.
 * </p>
 *
 * <p>
 * The ledger belongs to the {@link AgentExecutionStore}, on whose writer thread it reads and writes.
 * A record that is queued there is written before any later {@link #spentSince(Person, Date) sum} is
 * read, so the usage of a run is part of the budget check of the next one.
 * </p>
 *
 * @see AgentExecutionStore#usageLedger()
 */
public final class UsageLedger {

	/**
	 * What a request to a model was made for. Mirrors the <code>tl.ai.execution:UsagePurpose</code>
	 * enumeration.
	 */
	public enum Purpose {

		/** The answer of an agent to a user, another agent or a schedule. */
		ANSWER,

		/** The revision of a message the user is about to send. */
		DRAFT,

		/** The judgement on the answer of an agent, made to evaluate the agent. */
		EVALUATION,

		/** A run a TL-Script function started. */
		SCRIPT,

		/** The summary of the older part of a long conversation. */
		SUMMARY,

		/** The title of a conversation. */
		TITLE;

		/**
		 * The purpose of the requests an agent makes in a run of the given principal.
		 *
		 * @param principal
		 *        Who the run acts as, and how it was started; <code>null</code> when it is not known.
		 */
		public static Purpose ofRun(RunPrincipal principal) {
			return principal != null && principal.entryPoint() == RunEntryPoint.SCRIPT ? SCRIPT : ANSWER;
		}

		TLClassifier classifier() {
			return UsagePurpose.type().getClassifier(name());
		}
	}

	private static final long HOUR_MILLIS = Duration.ofHours(1).toMillis();

	/** Length of the name columns of {@link UsageRecord}. */
	private static final int MAX_NAME_LENGTH = 255;

	/**
	 * How often a request is booked anew when another change of the same record, or the deletion of
	 * what it refers to, was committed at the same time.
	 */
	private static final int MAX_ATTEMPTS = 5;

	/** How many expired records one transaction deletes, so that the writes of the runs get between. */
	private static final int DELETE_BATCH = 500;

	private final AgentExecutionStore _store;

	private final int _retentionDays;

	/**
	 * Creates a {@link UsageLedger}.
	 *
	 * @param store
	 *        The store whose writer thread reads and writes the records.
	 * @param retentionDays
	 *        See {@link AgentExecutionStore.Config#getUsageRetentionDays()}.
	 */
	UsageLedger(AgentExecutionStore store, int retentionDays) {
		_store = store;
		_retentionDays = retentionDays;
	}

	/**
	 * Records what one answered request to a model consumed.
	 *
	 * <p>
	 * Best effort: it does not wait for the write, and a failure is logged and never reaches the
	 * caller. Nothing is recorded while the {@link AgentExecutionStore} is not running.
	 * </p>
	 *
	 * @param attribution
	 *        Whom and what the request is booked on.
	 * @param usage
	 *        The tokens the provider reported.
	 * @param cost
	 *        What the request cost in {@link Money#USD}; <code>null</code> for nothing.
	 */
	public static void record(UsageAttribution attribution, TokenUsage usage, Money cost) {
		try {
			if (AgentExecutionStore.Module.INSTANCE.isActive()) {
				AgentExecutionStore.getInstance().usageLedger().record(attribution, usage, cost, new Date());
			}
		} catch (RuntimeException ex) {
			logNotRecorded(attribution, ex);
		}
	}

	/**
	 * {@link #record(UsageAttribution, TokenUsage, Money)} for a request answered at the given time.
	 */
	void record(UsageAttribution attribution, TokenUsage usage, Money cost, Date answeredAt) {
		double usd = cost == null ? 0 : AgentExecutionStore.usd(cost, "A request to the model " + attribution.model());
		if (usage.totalTokens() == 0 && usd == 0) {
			return;
		}
		// Read here, where the account of the run is known to be visible.
		String accountName = nameOf(attribution.account());
		boolean queued = _store.enqueue(() -> {
			try {
				book(attribution, accountName, usage, usd, startOfHour(answeredAt));
			} catch (RuntimeException ex) {
				logNotRecorded(attribution, ex);
			}
		});
		if (!queued) {
			Logger.warn("The usage of the model " + attribution.model()
				+ " is not recorded, because the application is shutting down.", UsageLedger.class);
		}
	}

	private static void logNotRecorded(UsageAttribution attribution, RuntimeException ex) {
		Logger.error("The usage of the model " + attribution.model() + " by the agent " + attribution.agent()
			+ " could not be recorded; it is missing in the budget of its account.", ex, UsageLedger.class);
	}

	private static String nameOf(Person account) {
		return account != null && account.tValid() ? name(account.getName()) : null;
	}

	/** Adds the request to the record of its attribution and hour. Runs on the writer thread. */
	static void book(UsageAttribution attribution, String accountName, TokenUsage usage, double usd,
			Date hour) {
		int attempt = 1;
		while (true) {
			try (Transaction tx = AgentExecutionStore.beginTx("Record AI usage")) {
				Key key = Key.resolve(attribution, accountName, hour);
				// A second attempt does not compete for the record another node is writing.
				UsageRecord record = attempt == 1 ? find(key) : null;
				if (record == null) {
					record = create(key);
				}
				record.setInputTokens(record.getInputTokens() + usage.inputTokens());
				record.setOutputTokens(record.getOutputTokens() + usage.outputTokens());
				record.setThinkingTokens(record.getThinkingTokens() + usage.thinkingTokens());
				record.setCacheReadTokens(record.getCacheReadTokens() + usage.cacheReadTokens());
				record.setCacheWriteTokens(record.getCacheWriteTokens() + usage.cacheWriteTokens());
				record.setCost(record.getCost() + usd);
				tx.commit();
				return;
			} catch (KnowledgeBaseException | KnowledgeBaseRuntimeException ex) {
				if (attempt++ >= MAX_ATTEMPTS || !refetch()) {
					throw ex instanceof KnowledgeBaseRuntimeException failure ? failure
						: new KnowledgeBaseRuntimeException(ex);
				}
			}
		}
	}

	private static boolean refetch() {
		try {
			kb().refetch();
			HistoryUtils.updateSessionRevision();
			return true;
		} catch (RefetchTimeout | KnowledgeBaseException ex) {
			Logger.warn("Could not update the knowledge base for recording AI usage.", ex, UsageLedger.class);
			return false;
		}
	}

	/**
	 * What the requests of one {@link UsageRecord} have in common, as far as it still exists: a
	 * deleted account, session or subject is <code>null</code>.
	 */
	private record Key(Date hour, Person account, String accountName, AgentSession session, TLObject subject,
			String agent, String provider, String model, TLClassifier purpose) {

		static Key resolve(UsageAttribution attribution, String accountName, Date hour) {
			AgentSession session = AgentExecutionStore.sessionById(attribution.conversationId());
			return new Key(hour, alive(attribution.account()), accountName, session,
				session == null ? null : alive(session.getSubject()), name(attribution.agent()),
				name(attribution.provider()), name(attribution.model()), attribution.purpose().classifier());
		}

		private static <T extends TLObject> T alive(T object) {
			return object != null && object.tValid() ? object : null;
		}

		boolean matches(UsageRecord record) {
			return Objects.equals(account, record.getAccount())
				&& Objects.equals(accountName, record.getAccountName())
				&& Objects.equals(session, record.getSession())
				&& Objects.equals(subject, record.getSubject())
				&& Objects.equals(agent, record.getAgent())
				&& Objects.equals(provider, record.getProvider())
				&& Objects.equals(model, record.getModel())
				&& Objects.equals(purpose, record.getPurpose());
		}
	}

	private static UsageRecord find(Key key) {
		Expression sameHour = eqBinary(attribute(UsageRecord.TABLE_NAME, UsageRecord.START_OF_HOUR_ATTR),
			literal(key.hour()));
		Expression condition = key.account() == null ? sameHour : and(ofAccount(key.account()), sameHour);
		for (UsageRecord record : search(condition)) {
			if (key.matches(record)) {
				return record;
			}
		}
		return null;
	}

	private static UsageRecord create(Key key) {
		UsageRecord record = TlAiExecutionFactory.getInstance().createUsageRecord();
		record.setStartOfHour(key.hour());
		record.setAccount(key.account());
		record.setAccountName(key.accountName());
		record.setSession(key.session());
		record.setSubject(key.subject());
		record.setAgent(key.agent());
		record.setProvider(key.provider());
		record.setModel(key.model());
		record.setPurpose(key.purpose());
		record.setInputTokens(0);
		record.setOutputTokens(0);
		record.setThinkingTokens(0);
		record.setCacheReadTokens(0);
		record.setCacheWriteTokens(0);
		record.setCost(0);
		return record;
	}

	/** The given name as its column stores it: at most {@value #MAX_NAME_LENGTH} characters. */
	private static String name(String name) {
		if (StringServices.isEmpty(name)) {
			return null;
		}
		return name.length() <= MAX_NAME_LENGTH ? name : name.substring(0, MAX_NAME_LENGTH);
	}

	/**
	 * The start of the hour the given time lies in, by the clock of the application's
	 * {@link TimeZones#systemTimeZone() time zone}, so that no record spans two days.
	 */
	static Date startOfHour(Date time) {
		return startOfHour(time, TimeZones.systemTimeZone());
	}

	/**
	 * The start of the hour the given time lies in, by the clock of the given time zone, the
	 * {@link TimeZones#getSystemTimeZone() one of the application} for a {@link UsageRecord}.
	 */
	public static Date startOfHour(Date time, TimeZone zone) {
		long offset = zone.getOffset(time.getTime());
		return new Date(Math.floorDiv(time.getTime() + offset, HOUR_MILLIS) * HOUR_MILLIS - offset);
	}

	/**
	 * What the given account consumed since the given point in time: tokens, and what they cost in
	 * the engine's system currency.
	 *
	 * <p>
	 * The figures the budgets are enforced against: everything the provider was asked to read and
	 * write - prompt including its cached part, and output including reasoning - and the cost of it,
	 * summed over the records of the account. A record counts in full when its hour overlaps the
	 * window. It states its cost in US dollars; it is converted at the rate that was valid at its
	 * hour ({@link CostConversion#usdRate(Date)}). A record with a cost and no rate for its day adds
	 * its tokens and not its cost, and makes the sum {@link AccountSpend#complete() incomplete}.
	 * </p>
	 *
	 * <p>
	 * The requests of delegated sub-agents are booked on the account of the run that delegated them,
	 * each once, so the sum is the account's true spend.
	 * </p>
	 *
	 * <p>
	 * Only the account's records of the window are read, so the cost does not grow with the history of
	 * the account; and the currencies the cost is converted with are {@link CostConversion#usdRates()
	 * looked up once} for the whole sum.
	 * </p>
	 *
	 * <p>
	 * Read on the writer thread, in a fresh interaction at the current revision: the caller is a run
	 * that is about to start, whose own thread reads at the revision its interaction was opened
	 * with, and the records that matter are the newest ones.
	 * </p>
	 *
	 * @param account
	 *        The account whose usage is counted; <code>null</code> yields nothing spent.
	 * @param since
	 *        The start of the window; <code>null</code> counts every record.
	 * @return What was spent; never <code>null</code>.
	 */
	public AccountSpend spentSince(Person account, Date since) {
		if (account == null) {
			return AccountSpend.NOTHING;
		}
		return spent(UsageSelection.ofAccount(account), since);
	}

	/**
	 * What was consumed of the selected usage since the given point in time, counted like
	 * {@link #spentSince(Person, Date)}.
	 *
	 * <p>
	 * The database sums the records of each hour, so at most one row per hour of the window is read,
	 * however many accounts and conversations there are. The records are found through the index on
	 * account and hour, or the one on the hour for a selection without an account.
	 * </p>
	 *
	 * @param selection
	 *        Which usage is counted.
	 * @param since
	 *        The start of the window; <code>null</code> counts every record.
	 * @return What was spent; never <code>null</code>.
	 */
	public AccountSpend spent(UsageSelection selection, Date since) {
		UsageSelection stored = new UsageSelection(selection.account(), name(selection.agent()),
			name(selection.provider()), name(selection.model()));
		return _store.onWriterThread(() -> {
			long tokens = 0;
			double cost = 0;
			boolean complete = true;
			CostConversion.Rates rates = CostConversion.usdRates();
			// An hour that starts up to one hour before the window overlaps it.
			Date from = since == null ? null : new Date(since.getTime() - HOUR_MILLIS + 1);
			for (UsageSum hour : UsageSum.read(stored, from, null, Set.of())) {
				tokens += hour.tokens();
				if (hour.usd() > 0) {
					OptionalDouble rate = rates.usdRate(hour.startOfHour());
					if (rate.isPresent()) {
						cost += hour.usd() * rate.getAsDouble();
					} else {
						complete = false;
					}
				}
			}
			return new AccountSpend(tokens, cost, complete);
		});
	}

	/**
	 * What was consumed in a window, by an account or in another {@link UsageSelection selection}.
	 *
	 * @param tokens
	 *        The tokens, never negative.
	 * @param cost
	 *        What they cost, in the system currency; never negative.
	 * @param complete
	 *        Whether {@code cost} counts everything: {@code false} when something that cost money had
	 *        no exchange rate for its day.
	 *
	 * @see UsageLedger#spentSince(Person, Date)
	 * @see UsageLedger#spent(UsageSelection, Date)
	 */
	public record AccountSpend(long tokens, double cost, boolean complete) {

		/** The spend where nothing was consumed. */
		public static final AccountSpend NOTHING = new AccountSpend(0, 0, true);
	}

	/**
	 * Deletes the records that are older than the retention time.
	 *
	 * <p>
	 * A record the budgets or a limit still count is kept, however short the configured time is.
	 * </p>
	 *
	 * @param now
	 *        The time the age of a record is measured at.
	 * @return How many records were deleted.
	 *
	 * @see AgentExecutionStore.Config#getUsageRetentionDays()
	 */
	int deleteExpired(Date now) {
		if (_retentionDays <= 0) {
			return 0;
		}
		Date counted = RunLimitSettings.countedSince(now);
		if (counted == null) {
			return 0;
		}
		long kept = Math.min(now.getTime() - Duration.ofDays(_retentionDays).toMillis(), counted.getTime());
		// The hour of a record has passed entirely one hour after its start.
		Date limit = new Date(kept - HOUR_MILLIS);
		int deleted = 0;
		while (true) {
			int batch = _store.onWriterThread(() -> deleteUpTo(limit)).intValue();
			deleted += batch;
			if (batch < DELETE_BATCH) {
				return deleted;
			}
		}
	}

	private static Integer deleteUpTo(Date limit) {
		try (Transaction tx = AgentExecutionStore.beginTx("Delete expired AI usage records")) {
			List<UsageRecord> expired = kb().search(
				queryResolved(BranchParam.single, RangeParam.head, NO_QUERY_PARAMETERS,
					filter(allOf(UsageRecord.TABLE_NAME),
						le(attribute(UsageRecord.TABLE_NAME, UsageRecord.START_OF_HOUR_ATTR), literal(limit))),
					order(attribute(UsageRecord.TABLE_NAME, UsageRecord.START_OF_HOUR_ATTR)),
					UsageRecord.class),
				revisionArgs().setStopRow(DELETE_BATCH));
			if (!expired.isEmpty()) {
				KBUtils.deleteAll(expired);
				tx.commit();
			}
			return Integer.valueOf(expired.size());
		}
	}

	/**
	 * {@link #deleteExpired(Date)} as a periodic task: a failure is logged.
	 *
	 * <p>
	 * Nothing is deleted while the service that configures the limits is down or restarting, because
	 * what they count is not known then. The next period deletes it.
	 * </p>
	 */
	void deleteExpiredQuietly() {
		if (!AgentPolicyService.isRunning()) {
			return;
		}
		try {
			int deleted = deleteExpired(new Date());
			if (deleted > 0) {
				Logger.info("Deleted " + deleted + " AI usage records older than the retention time.",
					UsageLedger.class);
			}
		} catch (RuntimeException ex) {
			Logger.warn("Could not delete the expired AI usage records: " + ex.getMessage(), ex, UsageLedger.class);
		}
	}

	private static Expression ofAccount(Person account) {
		return eqBinary(reference(UsageRecord.TABLE_NAME, UsageRecord.ACCOUNT_ATTR), literal(account.tHandle()));
	}

	private static List<UsageRecord> search(Expression condition) {
		return kb().search(queryResolved(filter(allOf(UsageRecord.TABLE_NAME), condition), UsageRecord.class));
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

}
