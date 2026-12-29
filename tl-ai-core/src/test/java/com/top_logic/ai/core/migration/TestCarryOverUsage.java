/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.UsageLedger;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.ExecutionStatus;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.util.model.ModelService;

/**
 * Tests that the migrations carry the usage of the stored runs over to the {@link UsageLedger}.
 */
public class TestCarryOverUsage extends BasicTestCase {

	private static final String DELETE_SESSIONS = "Ticket_30801_turn_objects";

	private static final String CREATE_USAGE = "Ticket_30871_create_usage_record";

	private static final long HOUR = 3600_000L;

	private static int _accounts;

	private AgentExecutionStore _store;

	private Person _owner;

	private Date _hour;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_store = AgentExecutionStore.getInstance();
		_owner = TestPerson.createPerson("migration-30871-owner-" + (++_accounts));
		_hour = UsageLedger.startOfHour(new Date(), TimeZones.systemTimeZone());
		deleteAll();
	}

	@Override
	protected void tearDown() throws Exception {
		deleteAll();
		super.tearDown();
	}

	/** Runs with the same characteristics in the same hour share a record, others have their own. */
	public void testStoredRunsAreBooked() throws Exception {
		AgentSession session = session(SessionKind.CHAT, _owner, _owner);
		run(session, "agent", at(1), 2.0);
		run(session, "agent", at(HOUR - 1), 3.0);
		run(session, "other", at(1), 1.0);
		run(session, "agent", at(-1), 1.0);

		migrate(CREATE_USAGE);

		List<UsageRecord> records = records();
		assertEquals(3, records.size());
		UsageRecord shared = records.stream().filter(record -> record.getCost() == 5.0).findFirst().get();
		assertEquals(TlAiExecutionFactory.getUsageRecordType(), shared.tType());
		assertEquals(_hour.getTime(), shared.getStartOfHour().getTime());
		assertEquals(_owner, shared.getAccount());
		assertEquals(_owner.getName(), shared.getAccountName());
		assertEquals(session, shared.getSession());
		assertEquals(_owner, shared.getSubject());
		assertEquals("agent", shared.getAgent());
		assertEquals("provider", shared.getProvider());
		assertEquals("model", shared.getModel());
		assertEquals(UsagePurpose.answerClassifier(), shared.getPurpose());
		assertEquals(200, shared.getInputTokens());
		assertEquals(40, shared.getOutputTokens());
		assertEquals(10, shared.getThinkingTokens());
		assertEquals(60, shared.getCacheReadTokens());
		assertEquals(14, shared.getCacheWriteTokens());

		assertEquals("The budget counts all runs.", 4 * 157,
			_store.usageLedger().spentSince(_owner, null).tokens());
		assertEquals("The hour before is outside of the window.", 3 * 157,
			_store.usageLedger().spentSince(_owner, _hour).tokens());
	}

	/** The ledger goes on with a carried over record, and the record can be deleted. */
	public void testCarriedOverRecordsAreOrdinaryObjects() throws Exception {
		run(session(SessionKind.CHAT, _owner, _owner), "agent", at(1), 2.0);
		migrate(CREATE_USAGE);

		UsageRecord record = records().get(0);
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			record.setInputTokens(1000);
			tx.commit();
		}
		assertEquals(1057, _store.usageLedger().spentSince(_owner, null).tokens());

		deleteAll();
		assertEquals(0, _store.usageLedger().spentSince(_owner, null).tokens());
	}

	/** The kind of the session tells whether a script started the run. */
	public void testPurposeOfAScriptSession() throws Exception {
		run(session(SessionKind.SCRIPT, _owner, null), "agent", at(1), 2.0);
		run(session(SessionKind.SCHEDULED, _owner, null), "agent", at(1), 1.0);

		migrate(CREATE_USAGE);

		assertEquals(List.of(UsagePurpose.answerClassifier(), UsagePurpose.scriptClassifier()),
			records().stream().map(UsageRecord::getPurpose).toList());
	}

	/** A run without a session, an account or a cost is booked with what is known. */
	public void testMissingValues() throws Exception {
		deleteSessionLink(run(session(SessionKind.CHAT, _owner, null), "no-session", at(1), 1.0));
		run(session(SessionKind.BACKGROUND, null, null), "no-account", at(1), 2.0);
		run(session(SessionKind.CHAT, _owner, null), "no-cost", at(1), null);
		inTransaction(run(session(SessionKind.CHAT, _owner, null), "no-usage", at(1), null), run -> {
			run.setInputTokens(null);
			run.setOutputTokens(null);
			run.setThinkingTokens(null);
			run.setCacheReadTokens(null);
			run.setCacheWriteTokens(null);
		});

		migrate(CREATE_USAGE);

		List<UsageRecord> records = records();
		assertEquals(List.of("no-cost", "no-session", "no-account"),
			records.stream().map(UsageRecord::getAgent).toList());
		assertEquals(_owner, records.get(0).getAccount());
		assertNull(records.get(1).getSession());
		assertNull(records.get(1).getAccount());
		assertNull(records.get(1).getAccountName());
		assertNotNull(records.get(2).getSession());
		assertNull(records.get(2).getAccount());
		assertNull(records.get(2).getSubject());
	}

	/**
	 * In an upgrade that also deletes the recorded sessions, the usage is booked before, and only
	 * once.
	 */
	public void testUsageOfDeletedSessions() throws Exception {
		run(session(SessionKind.CHAT, _owner, _owner), "agent", at(1), 2.0);

		migrate(DELETE_SESSIONS, CREATE_USAGE);

		assertTrue(instances(TlAiExecutionFactory.getAgentExecutionType()).isEmpty());
		assertTrue(instances(TlAiExecutionFactory.getAgentSessionType()).isEmpty());
		List<UsageRecord> records = records();
		assertEquals(1, records.size());
		assertNull(records.get(0).getSession());
		assertEquals(_owner, records.get(0).getAccount());
		assertEquals(_owner, records.get(0).getSubject());
		assertEquals(157, _store.usageLedger().spentSince(_owner, null).tokens());
	}

	/** Without a stored run, nothing is booked. */
	public void testEmptyDatabase() throws Exception {
		migrate(DELETE_SESSIONS, CREATE_USAGE);

		assertEquals(List.of(), records());
	}

	private Date at(long offset) {
		return new Date(_hour.getTime() + offset);
	}

	private AgentSession session(SessionKind kind, Person owner, TLObject subject) {
		AgentSession result = _store.createSession(kind, owner, "stored");
		inTransaction(result, session -> session.setSubject(subject));
		return result;
	}

	private AgentExecution run(AgentSession session, String agent, Date startedAt, Double cost) {
		AgentExecution result;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			result = TlAiExecutionFactory.getInstance().createAgentExecution();
			result.setSession(session);
			result.setRunId("migration-30871-run");
			result.setAgentName(agent);
			result.setProvider("provider");
			result.setModel("model");
			result.setStatus(ExecutionStatus.completeClassifier());
			result.setStartedAt(startedAt);
			result.setInputTokens(100L);
			result.setOutputTokens(20L);
			result.setThinkingTokens(5L);
			result.setCacheReadTokens(30L);
			result.setCacheWriteTokens(7L);
			result.setCost(cost);
			tx.commit();
		}
		return result;
	}

	/** Leaves the run without its session, in the database only, since the model demands one. */
	private static void deleteSessionLink(AgentExecution run) throws SQLException {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		MOStructure table = (MOStructure) kb.getMORepository()
			.getMetaObject(ApplicationObjectUtil.WRAPPER_ATTRIBUTE_ASSOCIATION);
		MOReference source = (MOReference) table.getAttributeOrNull(DBKnowledgeAssociation.REFERENCE_SOURCE_NAME);
		MOReference dest = (MOReference) table.getAttributeOrNull(DBKnowledgeAssociation.REFERENCE_DEST_NAME);
		ConnectionPool pool = KBUtils.getConnectionPool(kb);
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			DBHelper sql = pool.getSQLDialect();
			try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM " + sql.tableRef(table.getDBMapping().getDBName())
					+ " WHERE " + sql.columnRef(source.getColumn(ReferencePart.name).getDBName()) + " = ?"
					+ " AND " + sql.columnRef(dest.getColumn(ReferencePart.name).getDBName()) + " = ?")) {
				sql.setFromJava(statement, run.tIdLocal(), 1, DBType.ID);
				sql.setFromJava(statement, run.getSession().tIdLocal(), 2, DBType.ID);
				assertEquals(1, statement.executeUpdate());
			}
			connection.commit();
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	private static <T> void inTransaction(T object, Consumer<T> change) {
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			change.accept(object);
			tx.commit();
		}
	}

	private static void migrate(String... versions) throws Exception {
		HistoryUtils.updateSessionRevision();
		TestDeleteRecordedSessions.runPostProcessors(versions).checkErrors();
		HistoryUtils.updateSessionRevision();
	}

	/** All records, ordered by their cost. */
	private static List<UsageRecord> records() {
		return instances(TlAiExecutionFactory.getUsageRecordType()).stream()
			.map(UsageRecord.class::cast)
			.sorted(Comparator.comparing(UsageRecord::getCost))
			.toList();
	}

	private static void deleteAll() {
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			for (TLClass type : List.of(TlAiExecutionFactory.getUsageRecordType(),
				TlAiExecutionFactory.getAgentExecutionType(), TlAiExecutionFactory.getAgentSessionType())) {
				KBUtils.deleteAll(instances(type));
			}
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
	}

	private static List<TLObject> instances(TLClass type) {
		return MetaElementUtil.getAllInstancesOf(type, TLObject.class);
	}

	/**
	 * The suite, against a knowledge base with the model, the accounts and the store.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestCarryOverUsage.class),
				TimeZones.Module.INSTANCE,
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
