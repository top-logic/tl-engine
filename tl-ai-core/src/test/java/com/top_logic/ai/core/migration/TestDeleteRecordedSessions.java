/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.MemoryKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.TaskState;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UserMemory;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.migration.model.UpdateTLAnnotations;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationPostProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.util.model.ModelService;

/**
 * Tests the migration {@value #VERSION}: it deletes the recorded sessions with everything recorded
 * under them, keeps what outlives a conversation, and sets the definition of the derived transcript
 * to the one the model ships.
 */
public class TestDeleteRecordedSessions extends BasicTestCase {

	private static final String MODULE = "tl-ai-core";

	private static final String VERSION = "Ticket_30801_turn_objects";

	private static final String TRANSCRIPT_HTML = "tl.ai.execution:AgentExecution#transcriptHtml";

	/**
	 * After the migration there is no session, run, turn, question or task; a memory that came out
	 * of a session is kept, without its reference to the session.
	 */
	public void testRecordedSessionsAreDeleted() throws Exception {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		Person owner = TestPerson.createPerson("migration-30801-owner");
		AgentSession session = store.createSession(SessionKind.CHAT, owner, "recorded");
		AgentSession background = store.createSession(SessionKind.BACKGROUND, null, "background");
		AgentExecution run = store.beginExecution(session, "migration-30801-run", "agent", null, null, null);
		store.beginExecution(background, "migration-30801-background", "agent", null, null, null);
		store.writeTurns(run, List.of(PersistedTurn.create().setId("migration-30801-turn").setTurnNumber(1)));
		store.createInteraction(run, InteractionType.QUESTION, "migration-30801-question", "A question",
			"Which one?", null);
		store.syncTasks(session, List.of(
			new TaskState("1", "a step", null, null, TaskStore.STATUS_PENDING, null, List.of(), 1)), 1, null);
		UserMemory memory = store.createMemory(owner, MemoryKind.FACT, "kept memory", run);
		HistoryUtils.updateSessionRevision();
		assertEquals("Precondition: the memory came out of the session.", session, memory.getSession());

		BufferingProtocol log = runPostProcessors(VERSION);
		log.checkErrors();
		HistoryUtils.updateSessionRevision();

		assertTrue(instances(TlAiExecutionFactory.getAgentSessionType()).isEmpty());
		assertTrue(instances(TlAiExecutionFactory.getAgentExecutionType()).isEmpty());
		assertTrue(instances(TlAiExecutionFactory.getTurnType()).isEmpty());
		assertTrue(instances(TlAiExecutionFactory.getInteractionRequestType()).isEmpty());
		assertTrue(instances(TlAiExecutionFactory.getAgentTaskType()).isEmpty());

		assertTrue("A memory outlives the conversation it came out of.", memory.tValid());
		assertEquals("kept memory", memory.getText());
		assertNull("The reference of the memory to the deleted session is cleared.", memory.getSession());

		// Repeated, the migration finds nothing to delete and changes nothing.
		runPostProcessors(VERSION).checkErrors();
		HistoryUtils.updateSessionRevision();
		assertTrue(memory.tValid());
	}

	/**
	 * The migration sets the definition of the derived attribute {@code transcriptHtml} to the one
	 * the model ships, so that an application without the automatic model upgrade renders the turns
	 * instead of reading the dropped attribute {@code transcript}.
	 */
	public void testTranscriptHtmlIsUpdatedToTheShippedDefinition() throws Exception {
		MigrationConfig migration = readMigration(VERSION);
		UpdateTLAnnotations.Config update = migration.getProcessors().stream()
			.filter(UpdateTLAnnotations.Config.class::isInstance)
			.map(UpdateTLAnnotations.Config.class::cast)
			.filter(config -> TRANSCRIPT_HTML.equals(config.getName()))
			.findFirst()
			.orElse(null);
		assertNotNull("The migration updates the definition of " + TRANSCRIPT_HTML + ".", update);

		TLStorage migrated = update.getAnnotation(TLStorage.class);
		TLStorage shipped = TlAiExecutionFactory.getTranscriptHtmlAgentExecutionAttr().getAnnotation(TLStorage.class);
		assertNotNull(migrated);
		assertNotNull(shipped);
		assertEquals("The migration writes the definition the model ships (whitespace aside).",
			normalized(TypedConfiguration.toString(shipped)), normalized(TypedConfiguration.toString(migrated)));
		assertFalse("The definition reads no dropped attribute.",
			TypedConfiguration.toString(migrated).contains("AgentExecution#transcript`"));
	}

	private static String normalized(String xml) {
		return xml.replaceAll("\\s+", " ").trim();
	}

	private static MigrationConfig readMigration(String version) {
		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration = MigrationUtil.readMigration(log, MODULE, version + MigrationUtil.MIGRATION_FILE_SUFFIX);
		log.checkErrors();
		assertNotNull("The migration must exist: " + version, migration);
		return migration;
	}

	/**
	 * Runs the post-processors of the given migrations of the module, in one transaction, as the
	 * migration does.
	 */
	static BufferingProtocol runPostProcessors(String... versions) throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			for (String version : versions) {
				for (PolymorphicConfiguration<? extends MigrationPostProcessor> config : readMigration(version)
					.getPostProcessors()) {
					MigrationPostProcessor processor = TypedConfigUtil.createInstance(config);
					processor.afterMigration(log, kb);
				}
			}
			tx.commit();
		}
		return log;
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
				new TestSuite(TestDeleteRecordedSessions.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
