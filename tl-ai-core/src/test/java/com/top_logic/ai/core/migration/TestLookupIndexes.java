/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.KBTestUtils;
import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.screenshots.ScreenshotService;
import com.top_logic.ai.core.screenshots.model.Screenshot;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.migration.processors.AddPrimitiveMOAttributeProcessor;
import com.top_logic.util.model.ModelService;

/**
 * Tests the migration {@value #VERSION}: the ID of a stored screenshot moves to the column the
 * screenshot is looked up by.
 */
public class TestLookupIndexes extends BasicTestCase {

	private static final String VERSION = "Ticket_30802_lookup_indexes";

	private static final String SCREENSHOT = "Screenshot";

	/** An ID in the generic storage is found in the column after the migration. */
	public void testStoredIdIsMoved() throws Exception {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, null, "screenshots");
		String id;
		ObjectKey key;
		try (Transaction tx = kb.beginTransaction()) {
			Screenshot screenshot = ScreenshotService.getInstance().createScreenshot(session, "a.png", new byte[] { 1 },
				"https://example.com/");
			tx.commit();
			id = screenshot.getId();
			key = screenshot.tId();
		}
		HistoryUtils.updateSessionRevision();
		assertEquals(0, storedGenerically(id));

		CommittedMigration.runProcessors("<make-flex-attribute table='" + SCREENSHOT + "' column='"
			+ Screenshot.ID_ATTR + "' attribute='" + Screenshot.ID_ATTR
			+ "' types='tl.ai.screenshots:Screenshot'/>");
		assertEquals("Precondition: the ID is in the generic storage.", 1, storedGenerically(id));

		// Repeated, the migration changes nothing.
		for (int n = 0; n < 2; n++) {
			CommittedMigration.runVersion(VERSION);

			assertEquals(0, storedGenerically(id));
			KBTestUtils.removeFromCache(kb, List.of(key));
			assertEquals(key, ScreenshotService.getInstance().findById(id).get().tId());
		}
		store.deleteSession(session);
		HistoryUtils.updateSessionRevision();
	}

	/** The column the migration adds is the one the table is created with. */
	public void testColumnIsTheConfiguredOne() throws Exception {
		AddPrimitiveMOAttributeProcessor.Config<?> added = TestDeleteRecordedSessions.readMigration(VERSION)
			.getProcessors().stream()
			.filter(AddPrimitiveMOAttributeProcessor.Config.class::isInstance)
			.map(config -> (AddPrimitiveMOAttributeProcessor.Config<?>) config)
			.findFirst().get();
		CommittedMigration.withConnection((context, log, connection) -> {
			AttributeConfig configured =
				((MetaObjectConfig) context.getApplicationSchema().getMetaObjects().getTypes().get(SCREENSHOT))
					.getAttributes().get(0);
			assertEquals(TypedConfiguration.toString(configured),
				TypedConfiguration.toString(added.getPrimitiveAttribute()));
		});
	}

	private static int storedGenerically(String id) throws Exception {
		int[] result = new int[1];
		CommittedMigration.withConnection((context, log, connection) -> result[0] = count(connection, id));
		return result[0];
	}

	private static int count(PooledConnection connection, String id) throws Exception {
		MOClass flexData = (MOClass) PersistencyLayer.getKnowledgeBase().getMORepository()
			.getTypeOrNull(AbstractFlexDataManager.FLEX_DATA);
		try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM "
			+ connection.getSQLDialect().tableRef(flexData.getDBMapping().getDBName()) + " WHERE "
			+ connection.getSQLDialect().columnRef(AbstractFlexDataManager.VARCHAR_DATA_DBNAME) + " = ?")) {
			statement.setString(1, id);
			try (ResultSet rows = statement.executeQuery()) {
				assertTrue(rows.next());
				return rows.getInt(1);
			}
		}
	}

	/**
	 * The suite, against a knowledge base with the model.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestLookupIndexes.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ScreenshotService.Module.INSTANCE));
	}
}
