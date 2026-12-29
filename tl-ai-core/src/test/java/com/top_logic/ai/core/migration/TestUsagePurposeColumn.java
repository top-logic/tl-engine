/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.util.Date;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.activity.ActivityPeriod;
import com.top_logic.ai.core.activity.AgentActivityFunctions;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.UsageAttribution;
import com.top_logic.ai.core.execution.UsageLedger;
import com.top_logic.ai.core.execution.UsageLedger.Purpose;
import com.top_logic.ai.core.execution.UsageSelection;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.sql.DBIndex;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.event.CommitChecker;
import com.top_logic.knowledge.service.migration.DropColumnProcessor;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.processors.AddMOReferenceProcessor;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.util.model.ModelService;

/**
 * Tests that the migrations give a table {@code UsageRecord} without a column for the purpose this
 * column, so that usage is recorded and evaluated, and that the stored purposes are kept.
 */
public class TestUsagePurposeColumn extends BasicTestCase {

	private static final String MIGRATION = "Ticket_30871_usage_purpose_column";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		deleteAll();
	}

	@Override
	protected void tearDown() throws Exception {
		deleteAll();
		super.tearDown();
	}

	/** On a table without the column, usage can be recorded and evaluated after the migration. */
	public void testColumnIsAdded() throws Exception {
		withConnection((context, log, connection) -> {
			MOStructure table = (MOStructure) context.getPersistentRepository().getMetaObject(UsageRecord.TABLE_NAME);
			MOReference reference = (MOReference) table.getAttributeOrNull(UsageRecord.PURPOSE_ATTR);
			String tableName = table.getDBMapping().getDBName();
			DBIndex index = (DBIndex) reference.getIndex().resolve((MOClass) table);
			query(dropIndex(table(tableName), context.getSQLDialect().qualifiedName(tableName, index.getDBName())))
				.toSql(context.getSQLDialect()).executeUpdate(connection);

			DropColumnProcessor.Config<?> drop = TypedConfiguration.newConfigItem(DropColumnProcessor.Config.class);
			drop.update(drop.descriptor().getProperty("table"), UsageRecord.TABLE_NAME);
			drop.update(drop.descriptor().getProperty("column"), UsageRecord.PURPOSE_ATTR);
			TypedConfigUtil.createInstance(drop).doMigration(context, log, connection);
		});
		assertNull("Precondition: the stored schema has no purpose.", storedPurpose());

		runSchemaProcessors();

		assertNotNull("The stored schema has the purpose.", storedPurpose());
		UsageLedger.record(new UsageAttribution(null, null, "agent", "provider", "model", Purpose.TITLE),
			new TokenUsage(100, 20, 5, 30, 7), new Money(3, Money.USD));
		// The request is booked before the sum is read.
		assertEquals(157, AgentExecutionStore.getInstance().usageLedger().spent(UsageSelection.ALL, null).tokens());
		HistoryUtils.updateSessionRevision();
		assertEquals(3.0, records().get(0).getCost());
		List<Map<String, Object>> usage =
			AgentActivityFunctions.usage(AgentActivityFunctions.period(ActivityPeriod.ALL, null, false), false);
		assertEquals(1, usage.size());
		assertTrue("The purpose is evaluated: " + usage,
			usage.get(0).containsValue(UsagePurpose.titleClassifier()));

		// Repeated, the migration changes nothing.
		runSchemaProcessors();
		assertEquals(UsagePurpose.titleClassifier(), records().get(0).getPurpose());
	}

	/** The column the migration adds is the one the table is created with. */
	public void testColumnIsTheConfiguredOne() throws Exception {
		withConnection((context, log, connection) -> {
			AttributeConfig configured = purpose(
				(MetaObjectConfig) context.getApplicationSchema().getMetaObjects().getTypes().get(UsageRecord.TABLE_NAME));
			assertEquals(TypedConfiguration.toString(configured),
				TypedConfiguration.toString(columnProcessor().getReference()));
		});
	}

	/** A purpose in the generic association storage is moved to the column. */
	public void testStoredPurposeIsMoved() throws Exception {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		UsageRecord linked = recordWithLink(UsagePurpose.answerClassifier());
		UsageRecord stored = record(UsagePurpose.titleClassifier());
		assertNull("Precondition: the column is empty.", linked.getPurpose());

		TestDeleteRecordedSessions.runPostProcessors(MIGRATION).checkErrors();
		HistoryUtils.updateSessionRevision();

		assertEquals(UsagePurpose.answerClassifier(), linked.getPurpose());
		assertEquals(UsagePurpose.titleClassifier(), stored.getPurpose());
		StoredModel model = new StoredModel(kb, TlAiExecutionFactory.TL_AI_EXECUTION_MODULE);
		assertEquals("No link is left.", List.of(),
			model.links(model.type(UsageRecord.USAGE_RECORD_TYPE), UsageRecord.PURPOSE_ATTR));
	}

	private static AddMOReferenceProcessor.Config<?> columnProcessor() {
		return TestDeleteRecordedSessions.readMigration(MIGRATION).getProcessors().stream()
			.filter(AddMOReferenceProcessor.Config.class::isInstance)
			.map(config -> (AddMOReferenceProcessor.Config<?>) config)
			.findFirst().get();
	}

	private static void runSchemaProcessors() throws Exception {
		for (PolymorphicConfiguration<? extends MigrationProcessor> config : TestDeleteRecordedSessions
			.readMigration(MIGRATION).getProcessors()) {
			withConnection((context, log, connection) -> TypedConfigUtil.createInstance(config)
				.doMigration(context, log, connection));
		}
	}

	private static AttributeConfig storedPurpose() throws Exception {
		AttributeConfig[] result = new AttributeConfig[1];
		withConnection((context, log, connection) -> result[0] = purpose(
			(MetaObjectConfig) context.getPersistentSchema().getMetaObjects().getTypes().get(UsageRecord.TABLE_NAME)));
		return result[0];
	}

	private static AttributeConfig purpose(MetaObjectConfig table) {
		return table.getAttributes().stream()
			.filter(attribute -> UsageRecord.PURPOSE_ATTR.equals(attribute.getAttributeName()))
			.findFirst().orElse(null);
	}

	/** A step of a migration. */
	private interface Step {
		void run(MigrationContext context, BufferingProtocol log, PooledConnection connection) throws Exception;
	}

	private static void withConnection(Step step) throws Exception {
		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			BufferingProtocol log = new BufferingProtocol();
			step.run(new MigrationContext(log, connection), log, connection);
			log.checkErrors();
			connection.commit();
		} finally {
			// Cached statements do not know the changed table.
			pool.invalidateWriteConnection(connection);
		}
	}

	/**
	 * A record with its purpose in the generic association storage. The model does not allow the empty
	 * column, but it is not available during a migration.
	 */
	private static UsageRecord recordWithLink(TLClassifier purpose) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		CommitChecker model = (CommitChecker) ModelService.getInstance();
		kb.removeCommitChecker(model);
		try {
			UsageRecord result = record(null);
			try (Transaction tx = kb.beginTransaction()) {
				KnowledgeAssociation link = kb.createAssociation(result.tHandle(), purpose.tHandle(),
					ApplicationObjectUtil.WRAPPER_ATTRIBUTE_ASSOCIATION_UNVERSIONED);
				link.setAttributeValue(ApplicationObjectUtil.META_ATTRIBUTE_ATTR,
					TlAiExecutionFactory.getPurposeUsageRecordAttr().tHandle());
				tx.commit();
			}
			HistoryUtils.updateSessionRevision();
			return result;
		} finally {
			kb.addCommitChecker(model);
		}
	}

	private static UsageRecord record(TLClassifier purpose) {
		UsageRecord result;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			result = TlAiExecutionFactory.getInstance().createUsageRecord();
			result.setStartOfHour(new Date());
			result.setAgent("agent");
			result.setInputTokens(1);
			result.setOutputTokens(0);
			result.setThinkingTokens(0);
			result.setCacheReadTokens(0);
			result.setCacheWriteTokens(0);
			result.setCost(2);
			((KnowledgeObject) result.tHandle()).setAttributeValue(UsageRecord.PURPOSE_ATTR,
				purpose == null ? null : purpose.tHandle());
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		return result;
	}

	private static List<UsageRecord> records() {
		return MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getUsageRecordType(), TLObject.class).stream()
			.map(UsageRecord.class::cast)
			.toList();
	}

	private static void deleteAll() {
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			KBUtils.deleteAll(records());
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
	}

	/**
	 * The suite, against a knowledge base with the model.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestUsagePurposeColumn.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
