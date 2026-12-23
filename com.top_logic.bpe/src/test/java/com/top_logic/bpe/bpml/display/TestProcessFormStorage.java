/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.bpml.display;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.service.db2.FlexTextTables;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.bpe.bpml.model.ManualTask;
import com.top_logic.bpe.bpml.model.Participant;
import com.top_logic.bpe.bpml.model.TlBpeBpmlFactory;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.model.TLObject;
import com.top_logic.model.form.definition.Columns;
import com.top_logic.model.form.definition.FormDefinition;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Test of the stored forms of a {@link ManualTask} and a {@link Participant} and their migration by
 * {@link #MIGRATION}.
 */
@SuppressWarnings("javadoc")
public class TestProcessFormStorage extends BasicTestCase {

	private static final String MIGRATION_MODULE = "tl-bpe";

	private static final String MIGRATION = "Ticket_30973_default_form_implementation";

	private static final String DEFAULT_CLASS =
		" class=\"com.top_logic.model.form.implementation.FormDefinitionTemplateProvider\"";

	private static final String OTHER_CLASS =
		" class=\"com.top_logic.model.form.implementation.FormDefinitionTemplateProviderExtension\"";

	public void testRoundTrip() {
		ManualTask task = newTask(null);
		Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
		FormDefinition form = TypedConfiguration.newConfigItem(FormDefinition.class);
		form.setColumns(Columns.THREE);
		SpecializedForm.Config<?> provider = TypedConfiguration.newConfigItem(SpecializedForm.Config.class);
		provider.setForm(form);
		ProcessFormDefinition definition = TypedConfiguration.newConfigItem(ProcessFormDefinition.class);
		definition.setFormProvider(provider);
		task.setFormDefinition(definition);
		tx.commit();

		String stored = (String) task.tHandle().getAttributeValue(ManualTask.FORM_DEFINITION_ATTR);
		assertFalse(stored, stored.contains("class="));
		assertFalse(stored, stored.contains(ProcessFormDefinition.class.getName()));
		assertEquals(Columns.THREE, form(task).getColumns());
		assertEquals(form.getImplementationClass(), form(task).getImplementationClass());
	}

	public void testMigration() throws Exception {
		ManualTask plain = newTask(value(DEFAULT_CLASS));
		ManualTask specialized = newTask(value(OTHER_CLASS));
		ManualTask migrated = newTask(value(""));
		ManualTask empty = newTask(null);

		runMigration();

		assertStored(value(""), plain);
		assertStored(value(OTHER_CLASS), specialized);
		assertStored(value(""), migrated);
		assertNull(empty.getFormDefinition());
		assertEquals(Columns.THREE, form(migrated).getColumns());
	}

	public void testParticipantRoundTrip() {
		Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
		Participant participant = TlBpeBpmlFactory.getInstance().createParticipant();
		FormDefinition form = TypedConfiguration.newConfigItem(FormDefinition.class);
		form.setColumns(Columns.THREE);
		participant.setDisplayDescription(form);
		tx.commit();

		String stored = (String) participant.tHandle().getAttributeValue(Participant.DISPLAY_DESCRIPTION_ATTR);
		assertFalse(stored, stored.contains("class="));
		assertEquals(Columns.THREE, participant.getDisplayDescription().getColumns());
	}

	public void testParticipantMigration() throws Exception {
		Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
		Participant participant = TlBpeBpmlFactory.getInstance().createParticipant();
		participant.tHandle().setAttributeValue(Participant.DISPLAY_DESCRIPTION_ATTR, participantValue(DEFAULT_CLASS));
		participant.tHandle().setAttributeValue(Participant.EXPORT_DESCRIPTION_ATTR, participantValue(DEFAULT_CLASS));
		Participant specialized = TlBpeBpmlFactory.getInstance().createParticipant();
		specialized.tHandle().setAttributeValue(Participant.DISPLAY_DESCRIPTION_ATTR, participantValue(OTHER_CLASS));
		tx.commit();

		runMigration();

		assertStored(participantValue(""), participant, Participant.DISPLAY_DESCRIPTION_ATTR);
		assertStored(participantValue(""), participant, Participant.EXPORT_DESCRIPTION_ATTR);
		assertStored(participantValue(OTHER_CLASS), specialized, Participant.DISPLAY_DESCRIPTION_ATTR);
	}

	/**
	 * A stored form of a {@link Participant}.
	 */
	private static String participantValue(String implementation) {
		return "<?xml version=\"1.0\" ?><config xmlns:config=\"http://www.top-logic.com/ns/config/6.0\""
			+ " config:interface=\"" + FormDefinition.class.getName() + "\"" + implementation
			+ " columns=\"THREE\"></config>";
	}

	/**
	 * A stored value naming the configuration type of the form definition, as it was created by an
	 * earlier migration from the value of another attribute.
	 */
	private static String value(String implementation) {
		return "<?xml version=\"1.0\" ?><config xmlns:config=\"http://www.top-logic.com/ns/config/6.0\""
			+ " config:interface=\"" + ProcessFormDefinition.class.getName() + "\"><specialized-form>"
			+ "<form config:interface=\"" + FormDefinition.class.getName() + "\"" + implementation
			+ " columns=\"THREE\"></form></specialized-form></config>";
	}

	private static ManualTask newTask(String storedForm) {
		Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
		ManualTask result = TlBpeBpmlFactory.getInstance().createManualTask();
		result.tHandle().setAttributeValue(ManualTask.FORM_DEFINITION_ATTR, storedForm);
		tx.commit();
		return result;
	}

	private static FormDefinition form(ManualTask task) {
		SpecializedForm.Config<?> provider = (SpecializedForm.Config<?>) task.getFormDefinition().getFormProvider();
		return provider.getForm();
	}

	private static void assertStored(String expected, ManualTask task) throws Exception {
		assertStored(expected, task, ManualTask.FORM_DEFINITION_ATTR);
	}

	private static void assertStored(String expected, TLObject object, String attribute) throws Exception {
		FlexTextTables.assertText(pool(), AbstractFlexDataManager.FLEX_DATA_DB_NAME, object.tIdLocal(),
			attribute, AbstractFlexDataManager.STRING_TYPE, expected, null);
	}

	private static void runMigration() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration =
			MigrationUtil.readMigration(log, MIGRATION_MODULE, MIGRATION + MigrationUtil.MIGRATION_FILE_SUFFIX);
		assertEquals(List.of(), log.getErrors());

		PooledConnection connection = pool().borrowWriteConnection();
		try {
			MigrationContext context = new MigrationContext(log, connection);
			for (PolymorphicConfiguration<? extends MigrationProcessor> config : migration.getProcessors()) {
				SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config)
					.doMigration(context, log, connection);
			}
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
		assertEquals(List.of(), log.getErrors());
	}

	private static ConnectionPool pool() {
		return KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestProcessFormStorage.class),
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE));
	}

}
