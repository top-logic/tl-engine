/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.ExecutionStatus;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.model.migration.model.CreateTLReferenceProcessor;
import com.top_logic.element.model.migration.model.DeleteTLReferenceProcessor;
import com.top_logic.element.model.migration.model.UpdateTLAnnotations;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.wrap.list.FastListElement;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.QualifiedPartName;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.migration.data.TypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

/**
 * Tests the migration {@value #VERSION}: it creates the references {@link AgentSession#getFiles()} and
 * {@link AgentSession#getArchivedPages()} and the status {@value ExecutionStatus#WAITING_CLASSIFIER} in a
 * database without them, and sets the definitions of
 * the derived transcript and of the duration to the ones the model ships.
 */
public class TestAgentSessionFiles extends BasicTestCase {

	private static final String VERSION = "Ticket_30751_agent_session_files";

	/**
	 * In a database without the references, the migration creates them, with the types they refer to, at
	 * their place in the model; repeated, it changes nothing.
	 */
	public void testReferencesAreCreated() throws Exception {
		inRevertedMigration((context, log, connection) -> {
			for (CreateTLReferenceProcessor.Config reference : createReferences()) {
				DeleteTLReferenceProcessor.Config delete =
					TypedConfiguration.newConfigItem(DeleteTLReferenceProcessor.Config.class);
				delete.setName((QualifiedPartName) reference.getName());
				run(delete, context, log, connection);
			}
			for (TLReference reference : references()) {
				assertNull("Precondition: the database has no such reference.",
					storedReference(context, connection, reference));
			}

			runProcessors(context, log, connection);
			List<TypePart> created = storedReferences(context, connection);
			assertEquals(shippedSessionParts(), storedSessionParts(context, connection));

			runProcessors(context, log, connection);
			assertSameIds(created, storedReferences(context, connection));
			assertEquals(shippedSessionParts(), storedSessionParts(context, connection));
		});
	}

	/** On a database whose model is upgraded already, the migration leaves the references alone. */
	public void testExistingReferencesAreKept() throws Exception {
		inRevertedMigration((context, log, connection) -> {
			List<TypePart> existing = storedReferences(context, connection);

			runProcessors(context, log, connection);

			assertSameIds(existing, storedReferences(context, connection));
			assertEquals(shippedSessionParts(), storedSessionParts(context, connection));
		});
	}

	/** The migration creates the references the model ships, stored the same way. */
	public void testReferencesAreTheShippedOnes() throws Exception {
		List<CreateTLReferenceProcessor.Config> migrations = createReferences();
		List<TLReference> references = references();
		assertEquals(references.size(), migrations.size());
		for (int n = 0; n < references.size(); n++) {
			TLReference shipped = references.get(n);
			CreateTLReferenceProcessor.Config migrated = migrations.get(n);
			String name = TLModelUtil.qualifiedName(shipped);

			assertEquals(name, migrated.getName().getName());
			assertEquals(name, TLModelUtil.qualifiedName(shipped.getType()), migrated.getType().getName());
			assertEquals(name, shipped.isComposite(), migrated.isComposite());
			assertEquals(name, shipped.isMultiple(), migrated.isMultiple());
			assertEquals(name, shipped.isOrdered(), migrated.isOrdered());
			assertEquals(name, shipped.isMandatory(), migrated.isMandatory());
			assertEquals(name, shipped.getEnd().canNavigate(), migrated.canNavigate());
			assertEquals(name, TypedConfiguration.toString(shipped.getAnnotation(TLStorage.class)),
				TypedConfiguration.toString(migrated.getAnnotation(TLStorage.class)));
		}
	}

	/**
	 * The conversation is found from a file or a page, which the right to read it depends on.
	 */
	public void testConversationIsFoundFromItsObjects() {
		for (TLReference reference : references()) {
			assertTrue(TLModelUtil.qualifiedName(reference), reference.supportsReferers());
		}
	}

	/**
	 * The migration sets the definition of the derived attribute {@code transcriptHtml} to the one the
	 * model ships, so that an application without the automatic model upgrade shows the files, too. The
	 * migration runs while a turn still refers to its run, so its definition finds the turns this way.
	 */
	public void testTranscriptHtmlIsUpdatedToTheShippedDefinition() throws Exception {
		UpdateTLAnnotations.Config update = TestDeleteRecordedSessions.transcriptHtmlUpdate(VERSION);

		assertEquals("The migration writes the definition the model ships (whitespace aside).",
			TestDeleteRecordedSessions.normalized(TypedConfiguration.toString(
				TlAiExecutionFactory.getTranscriptHtmlAgentExecutionAttr().getAnnotation(TLStorage.class)))
				.replace(".get(`tl.ai.execution:AgentExecution#turns`)", ".referers(`tl.ai.execution:Turn#execution`)"),
			TestDeleteRecordedSessions.normalized(TypedConfiguration.toString(update.getAnnotation(TLStorage.class))));
	}

	/** The same for the derived attribute {@code durationSeconds}. */
	public void testDurationIsUpdatedToTheShippedDefinition() {
		TLStructuredTypePart shipped = TlAiExecutionFactory.getDurationSecondsAgentExecutionAttr();
		UpdateTLAnnotations.Config update = processors().stream()
			.filter(UpdateTLAnnotations.Config.class::isInstance)
			.map(UpdateTLAnnotations.Config.class::cast)
			.filter(config -> TLModelUtil.qualifiedName(shipped).equals(config.getName()))
			.findFirst().get();

		assertEquals(
			TestDeleteRecordedSessions.normalized(TypedConfiguration.toString(shipped.getAnnotation(TLStorage.class))),
			TestDeleteRecordedSessions.normalized(TypedConfiguration.toString(update.getAnnotation(TLStorage.class))));
	}

	/**
	 * In a database without the status of a waiting run, the migration creates it as the last one, which
	 * is its place in the model; repeated, it changes nothing.
	 */
	public void testWaitingStatusIsCreated() throws Exception {
		List<String> shipped = ExecutionStatus.type().getClassifiers().stream().map(TLClassifier::getName).toList();
		assertEquals(ExecutionStatus.WAITING_CLASSIFIER, shipped.get(shipped.size() - 1));

		inRevertedMigration((context, log, connection) -> {
			assertEquals("Precondition: a new database.", shipped, storedStatuses(context, connection, shipped));
			TypePart waiting = storedStatus(context, connection, ExecutionStatus.WAITING_CLASSIFIER);
			try (PreparedStatement delete = connection.prepareStatement("DELETE" + fromStatus(waiting, connection))) {
				delete.setLong(1, ((Number) waiting.getID().toStorageValue()).longValue());
				assertEquals(1, delete.executeUpdate());
			}
			assertEquals(shipped.subList(0, shipped.size() - 1), storedStatuses(context, connection, shipped));

			runProcessors(context, log, connection);
			assertEquals(shipped, storedStatuses(context, connection, shipped));

			runProcessors(context, log, connection);
			assertEquals(shipped, storedStatuses(context, connection, shipped));
		});
	}

	/** The given statuses the database has, in their stored order. */
	private static List<String> storedStatuses(MigrationContext context, PooledConnection connection,
			List<String> names) throws Exception {
		Map<Integer, String> result = new TreeMap<>();
		for (String name : names) {
			TypePart status = storedStatus(context, connection, name);
			if (status == null) {
				continue;
			}
			try (PreparedStatement select = connection.prepareStatement("SELECT "
				+ connection.getSQLDialect().columnRef(FastListElement.ORDER_DB_NAME) + fromStatus(status, connection))) {
				select.setLong(1, ((Number) status.getID().toStorageValue()).longValue());
				try (ResultSet row = select.executeQuery()) {
					assertTrue(row.next());
					assertNull("Each status has a place of its own.", result.put(Integer.valueOf(row.getInt(1)), name));
				}
			}
		}
		return List.copyOf(result.values());
	}

	private static String fromStatus(TypePart status, PooledConnection connection) throws Exception {
		DBHelper sql = connection.getSQLDialect();
		return " FROM " + sql.tableRef(SQLH.mangleDBName(status.getTable())) + " WHERE "
			+ sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ?";
	}

	private static TypePart storedStatus(MigrationContext context, PooledConnection connection, String name)
			throws Exception {
		Util util = context.getSQLUtils();
		Type type = util.getTLTypeOrFail(connection, TLContext.TRUNK_ID, TlAiExecutionFactory.TL_AI_EXECUTION_MODULE,
			ExecutionStatus.TYPE_NAME);
		return util.getTLTypePart(connection, type, name);
	}

	private static List<PolymorphicConfiguration<? extends MigrationProcessor>> processors() {
		return TestDeleteRecordedSessions.readMigration(VERSION).getProcessors();
	}

	/** The references the migration creates, in the order of {@link #createReferences()}. */
	private static List<TLReference> references() {
		return List.of(TlAiExecutionFactory.getFilesAgentSessionAttr(),
			TlAiExecutionFactory.getArchivedPagesAgentSessionAttr());
	}

	private static List<CreateTLReferenceProcessor.Config> createReferences() {
		return processors().stream()
			.filter(CreateTLReferenceProcessor.Config.class::isInstance)
			.map(CreateTLReferenceProcessor.Config.class::cast)
			.toList();
	}

	private static List<TypePart> storedReferences(MigrationContext context, PooledConnection connection)
			throws Exception {
		List<TypePart> result = new ArrayList<>();
		for (TLReference reference : references()) {
			TypePart stored = storedReference(context, connection, reference);
			assertNotNull(TLModelUtil.qualifiedName(reference), stored);
			result.add(stored);
		}
		return result;
	}

	private static void assertSameIds(List<TypePart> expected, List<TypePart> actual) {
		assertEquals(expected.stream().map(TypePart::getID).toList(), actual.stream().map(TypePart::getID).toList());
	}

	private static TypePart storedReference(MigrationContext context, PooledConnection connection,
			TLReference reference) throws Exception {
		return context.getSQLUtils().getTLTypePart(connection, storedSessionType(context, connection),
			reference.getName());
	}

	/** The names of the attributes of a conversation in the order of the model. */
	private static List<String> shippedSessionParts() {
		return TlAiExecutionFactory.getAgentSessionType().getLocalClassParts().stream()
			.map(TLClassPart::getName)
			.toList();
	}

	/** The names of the attributes of a conversation the database has, in their stored order. */
	private static List<String> storedSessionParts(MigrationContext context, PooledConnection connection)
			throws Exception {
		return context.getSQLUtils().getTLTypeParts(connection, storedSessionType(context, connection)).stream()
			.sorted(Comparator.comparingInt(TypePart::getOrder))
			.map(TypePart::getPartName)
			.toList();
	}

	private static Type storedSessionType(MigrationContext context, PooledConnection connection) throws Exception {
		return context.getSQLUtils().getTLTypeOrFail(connection, TLContext.TRUNK_ID,
			TlAiExecutionFactory.TL_AI_EXECUTION_MODULE, AgentSession.AGENT_SESSION_TYPE);
	}

	private static void runProcessors(MigrationContext context, BufferingProtocol log, PooledConnection connection) {
		for (PolymorphicConfiguration<? extends MigrationProcessor> config : processors()) {
			run(config, context, log, connection);
		}
	}

	private static void run(PolymorphicConfiguration<? extends MigrationProcessor> config, MigrationContext context,
			BufferingProtocol log, PooledConnection connection) {
		TypedConfigUtil.createInstance(config).doMigration(context, log, connection);
		log.checkErrors();
	}

	/** A step of a migration. */
	private interface Step {
		void run(MigrationContext context, BufferingProtocol log, PooledConnection connection) throws Exception;
	}

	/** Runs the step on the database of the test and takes its changes back. */
	private static void inRevertedMigration(Step step) throws Exception {
		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			BufferingProtocol log = new BufferingProtocol();
			step.run(new MigrationContext(log, connection), log, connection);
		} finally {
			connection.rollback();
			pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * The suite, against a knowledge base with the model.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestAgentSessionFiles.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
