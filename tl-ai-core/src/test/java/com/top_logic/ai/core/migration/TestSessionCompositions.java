/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.TaskState;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.LongID;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOIndex;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.kbbased.storage.LinkStorage;
import com.top_logic.element.model.migration.model.CreateInverseTLReferenceProcessor;
import com.top_logic.element.model.migration.model.CreateTLReferenceProcessor;
import com.top_logic.element.model.migration.model.UpdateTLAnnotations;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.migration.data.TypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

/**
 * Tests the migration {@value #VERSION}: the runs and tasks of a session and the questions and turns of
 * a run keep their whole, which they refer to with a link before the migration and with a column after
 * it, and the model is the shipped one.
 */
public class TestSessionCompositions extends BasicTestCase {

	private static final String VERSION = "Ticket_30802_session_compositions";

	private static final String MODULE = TlAiExecutionFactory.TL_AI_EXECUTION_MODULE;

	private static final String LINKS = ApplicationObjectUtil.WRAPPER_ATTRIBUTE_ASSOCIATION;

	private static final String DELETE_REFERER_LINKS = "hasWrapperDeleteReferer";

	private static final String PARENT_EXECUTION = MODULE + ":AgentExecution#parentExecution";

	/** First identifier of the links written by the test. */
	private static final long FIRST_LINK = 800_000_000_000_000_000L;

	/**
	 * A composition the migration creates.
	 *
	 * @param table
	 *        The table of the parts.
	 * @param linkTable
	 *        The table that contained the links from the part to its whole.
	 */
	private record Composition(TLReference whole, TLReference inverse, String table, String linkTable) {

		/** The column of the part referring to its whole, named like the reference. */
		MOReference column() {
			return (MOReference) type(table()).getAttribute(inverse().getName());
		}
	}

	private long _nextLink = FIRST_LINK;

	private static List<Composition> compositions() {
		return List.of(
			new Composition(TlAiExecutionFactory.getExecutionsAgentSessionAttr(),
				TlAiExecutionFactory.getSessionAgentExecutionAttr(), "AgentExecution", LINKS),
			new Composition(TlAiExecutionFactory.getTasksAgentSessionAttr(),
				TlAiExecutionFactory.getSessionAgentTaskAttr(), "AgentTask", LINKS),
			new Composition(TlAiExecutionFactory.getInteractionsAgentExecutionAttr(),
				TlAiExecutionFactory.getExecutionInteractionRequestAttr(), "AgentInteractionRequest", LINKS),
			new Composition(TlAiExecutionFactory.getTurnsAgentExecutionAttr(),
				TlAiExecutionFactory.getExecutionTurnAttr(), "AgentTurn", DELETE_REFERER_LINKS));
	}

	/**
	 * In a database whose parts refer to their whole with links, the migration moves them to the
	 * columns, in all revisions, and deletes the parts without a whole. The model parts are those of a
	 * new database, in the same order. Repeated, the migration changes nothing.
	 */
	public void testPartsKeepTheirWhole() throws Exception {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, null, "recorded");
		AgentSession lost = store.createSession(SessionKind.BACKGROUND, null, "lost");
		AgentExecution run = beginRun(store, session, "migration-30802-run", null);
		beginRun(store, session, "migration-30802-subagent", run);
		AgentExecution lostRun = beginRun(store, lost, "migration-30802-lost", null);
		store.syncTasks(session, List.of(
			new TaskState("1", "a step", null, null, TaskStore.STATUS_PENDING, null, List.of(), 1)), 1, null);
		// A deleted session leaves the history of its parts.
		store.deleteSession(deletedSession(store));
		HistoryUtils.updateSessionRevision();

		try {
			inRevertedMigration((context, log, connection) -> {
				List<String> order = storedOrder(context, connection);
				List<List<String>> expected = new ArrayList<>();
				for (Composition composition : compositions()) {
					expected.add(wholes(connection, composition));
				}
				List<String> subagentLinks = links(connection, DELETE_REFERER_LINKS, parentExecution());
				assertFalse("Precondition: a sub-agent run.", subagentLinks.isEmpty());

				revert(context, log, connection);
				assertEquals(subagentLinks, links(connection, LINKS, parentExecution()));
				// A run without a session, and its parts.
				assertEquals(1, update(connection, "DELETE FROM " + table(connection, LINKS) + " WHERE "
					+ linkColumn(connection, DBKnowledgeAssociation.REFERENCE_SOURCE_NAME) + " = " + id(lostRun)
					+ " AND " + linkColumn(connection, DBKnowledgeAssociation.REFERENCE_DEST_NAME) + " = " + id(lost)));

				runProcessors(context, log, connection);

				Set<Long> lostParts = Set.of(id(lostRun));
				for (int n = 0; n < expected.size(); n++) {
					Composition composition = compositions().get(n);
					String name = TLModelUtil.qualifiedName(composition.whole());
					String partOfLost = " in " + id(lostRun);
					List<String> remaining = expected.get(n).stream()
						.filter(row -> !row.endsWith(partOfLost))
						.filter(row -> lostParts.stream().noneMatch(id -> row.startsWith(id + ":")))
						.toList();
					assertTrue(name, n == 1 ? remaining.size() == expected.get(n).size()
						: remaining.size() < expected.get(n).size());
					assertEquals(name, remaining, wholes(connection, composition));
				}
				assertEquals(subagentLinks, links(connection, DELETE_REFERER_LINKS, parentExecution()));
				assertEquals(List.of(), links(connection, LINKS, parentExecution()));
				assertEquals("The order of the model.", order, storedOrder(context, connection));

				List<String> ids = storedIds(context, connection);
				List<List<String>> migrated = new ArrayList<>();
				for (Composition composition : compositions()) {
					migrated.add(wholes(connection, composition));
				}
				runProcessors(context, log, connection);
				assertEquals(ids, storedIds(context, connection));
				assertEquals(order, storedOrder(context, connection));
				for (int n = 0; n < migrated.size(); n++) {
					assertEquals(migrated.get(n), wholes(connection, compositions().get(n)));
				}
			});
		} finally {
			store.deleteSession(session);
			store.deleteSession(lost);
			HistoryUtils.updateSessionRevision();
		}
	}

	/** On a database that has the compositions already, the migration changes nothing. */
	public void testNothingToDo() throws Exception {
		inRevertedMigration((context, log, connection) -> {
			List<String> ids = storedIds(context, connection);
			List<String> order = storedOrder(context, connection);

			runProcessors(context, log, connection);

			assertEquals(ids, storedIds(context, connection));
			assertEquals(order, storedOrder(context, connection));
		});
	}

	/** The migration creates the references the model ships, stored the same way. */
	public void testReferencesAreTheShippedOnes() {
		List<CreateTLReferenceProcessor.Config> created = processors(CreateTLReferenceProcessor.Config.class);
		List<CreateInverseTLReferenceProcessor.Config> inverse =
			processors(CreateInverseTLReferenceProcessor.Config.class);
		List<Composition> compositions = compositions();
		assertEquals(compositions.size(), created.size());
		assertEquals(compositions.size(), inverse.size());
		for (int n = 0; n < compositions.size(); n++) {
			TLReference shipped = compositions.get(n).whole();
			CreateTLReferenceProcessor.Config migrated = created.get(n);
			String name = TLModelUtil.qualifiedName(shipped);

			assertEquals(name, migrated.getName().getName());
			assertEquals(name, TLModelUtil.qualifiedName(shipped.getType()), migrated.getType().getName());
			assertEquals(name, shipped.isComposite(), migrated.isComposite());
			assertEquals(name, shipped.isMultiple(), migrated.isMultiple());
			assertEquals(name, shipped.isOrdered(), migrated.isOrdered());
			assertEquals(name, shipped.isMandatory(), migrated.isMandatory());
			assertEquals(name, shipped.getEnd().canNavigate(), migrated.canNavigate());
			assertEquals(name, shipped.getEnd().getDeletionPolicy(), migrated.getDeletionPolicy());
			assertEquals(name, shipped.getEnd().getHistoryType(), migrated.getHistoryType());
			assertEquals(name, xml(shipped.getAnnotation(TLStorage.class)),
				xml(migrated.getAnnotation(TLStorage.class)));

			TLReference shippedInverse = compositions.get(n).inverse();
			String inverseName = TLModelUtil.qualifiedName(shippedInverse);
			assertEquals(inverseName, inverse.get(n).getName().getName());
			assertEquals(name, inverse.get(n).getInverseReference().getName());
			assertEquals(inverseName, shippedInverse.isMandatory(), inverse.get(n).isMandatory());
			assertEquals(inverseName, shippedInverse.isComposite(), inverse.get(n).isComposite());
		}
	}

	/**
	 * The migration sets the definitions of the derived attributes that read the parts to the ones the
	 * model ships, for an application without the automatic model upgrade. The one of the transcript is
	 * set again by a later migration, see {@link TestVisibleCharacters}.
	 */
	public void testDefinitionsAreTheShippedOnes() {
		TLStructuredTypePart transcript = TlAiExecutionFactory.getTranscriptHtmlAgentExecutionAttr();
		List<TLStructuredTypePart> shipped = List.of(
			TlAiExecutionFactory.getRunCountAgentSessionAttr(),
			TlAiExecutionFactory.getErrorCountAgentSessionAttr(),
			TlAiExecutionFactory.getPendingCountAgentSessionAttr(),
			TlAiExecutionFactory.getTokenCountAgentSessionAttr(),
			TlAiExecutionFactory.getCostTotalAgentSessionAttr(),
			transcript,
			TlAiExecutionFactory.getPendingCountAgentExecutionAttr());
		List<UpdateTLAnnotations.Config> updates = processors(UpdateTLAnnotations.Config.class);
		assertEquals(shipped.stream().map(TLModelUtil::qualifiedName).toList(),
			updates.stream().map(UpdateTLAnnotations.Config::getName).toList());
		for (int n = 0; n < shipped.size(); n++) {
			if (shipped.get(n) == transcript) {
				continue;
			}
			assertEquals(updates.get(n).getName(), xml(shipped.get(n).getAnnotation(TLStorage.class)),
				xml(updates.get(n).getAnnotation(TLStorage.class)));
		}
	}

	/** What a run and a request are looked up by has an index. */
	public void testIdentifiersHaveAnIndex() {
		assertIndex("AgentExecution", "runId");
		assertIndex("AgentInteractionRequest", "requestId");
	}

	private static void assertIndex(String table, String attribute) {
		for (MOIndex index : type(table).getIndexes()) {
			if (index.getAttributes().stream().anyMatch(part -> attribute.equals(part.getName()))) {
				assertFalse(index.isUnique());
				return;
			}
		}
		fail("No index for " + table + "." + attribute);
	}

	private static AgentSession deletedSession(AgentExecutionStore store) {
		AgentSession result = store.createSession(SessionKind.CHAT, null, "deleted");
		beginRun(store, result, "migration-30802-gone", null);
		HistoryUtils.updateSessionRevision();
		return result;
	}

	private static AgentExecution beginRun(AgentExecutionStore store, AgentSession session, String runId,
			AgentExecution parent) {
		AgentExecution result = store.beginExecution(session, runId, "agent", null, null, parent);
		HistoryUtils.updateSessionRevision();
		store.writeTurns(result, List.of(turn(runId, 1)));
		store.createInteraction(result, InteractionType.QUESTION, runId + "-question", null, "Which one?", null);
		return result;
	}

	private static PersistedTurn turn(String prefix, int number) {
		return PersistedTurn.create().setId(prefix + "-turn-" + number).setTurnNumber(number);
	}

	/**
	 * Brings model and data to the state before the migration: a reference with links from the part to
	 * its whole, no composition, and nothing in the columns.
	 */
	private void revert(MigrationContext context, BufferingProtocol log, PooledConnection connection)
			throws Exception {
		StringBuilder processors = new StringBuilder();
		for (Composition composition : compositions()) {
			String inverse = TLModelUtil.qualifiedName(composition.inverse());
			String whole = TLModelUtil.qualifiedName(composition.whole());
			processors.append("<delete-inverse-reference name='" + inverse + "'/>");
			processors.append("<delete-reference name='" + whole + "'/>");
			processors.append("<create-reference name='" + inverse + "' type='"
				+ TLModelUtil.qualifiedName(composition.whole().getOwner()) + "'"
				+ (DELETE_REFERER_LINKS.equals(composition.linkTable()) ? " deletion-policy='delete-referer'" : "")
				+ "/>");
		}
		processors.append("<update-reference name='" + PARENT_EXECUTION + "' deletion-policy='clear-reference'/>");
		processors.append("<move-links reference='" + PARENT_EXECUTION + "' source-table='" + DELETE_REFERER_LINKS
			+ "' dest-table='" + LINKS + "'/>");
		for (PolymorphicConfiguration<? extends MigrationProcessor> config : read(processors.toString())
			.getProcessors()) {
			run(config, context, log, connection);
		}

		for (Composition composition : compositions()) {
			long reference = id(storedPart(context, connection, composition.inverse()));
			for (String[] row : partRows(connection, composition)) {
				insertLink(connection, composition, reference, row);
			}
			update(connection, "UPDATE " + table(connection, composition.table()) + " SET "
				+ column(connection, composition.column(), ReferencePart.name) + " = 0");
		}
	}

	/** Branch, identifier, first and last revision, and the whole of each row of a part. */
	private static List<String[]> partRows(PooledConnection connection, Composition composition) throws Exception {
		DBHelper sql = connection.getSQLDialect();
		return query(connection, "SELECT "
			+ (multipleBranches() ? sql.columnRef(BasicTypes.BRANCH_DB_NAME) : Long.toString(TLContext.TRUNK_ID)) + ", "
			+ sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + ", " + sql.columnRef(BasicTypes.REV_MIN_DB_NAME) + ", "
			+ sql.columnRef(BasicTypes.REV_MAX_DB_NAME) + ", "
			+ column(connection, composition.column(), ReferencePart.name) + " FROM "
			+ table(connection, composition.table()) + " ORDER BY 1, 2, 3", 5);
	}

	/** The rows of the parts with their whole, except for rows without one. */
	private static List<String> wholes(PooledConnection connection, Composition composition) throws Exception {
		return partRows(connection, composition).stream()
			.map(row -> row[1] + ":[" + row[2] + ", " + row[3] + "] in " + row[4])
			.toList();
	}

	private void insertLink(PooledConnection connection, Composition composition, long reference, String[] row)
			throws Exception {
		MOClass links = type(composition.linkTable());
		MOReference source = (MOReference) links.getAttribute(DBKnowledgeAssociation.REFERENCE_SOURCE_NAME);
		MOReference dest = (MOReference) links.getAttribute(DBKnowledgeAssociation.REFERENCE_DEST_NAME);
		MOReference attribute = (MOReference) links.getAttribute(ApplicationObjectUtil.META_ATTRIBUTE_ATTR);
		String whole = composition.whole().getOwner().getName();
		DBHelper sql = connection.getSQLDialect();
		boolean branches = multipleBranches();
		assertEquals(1, update(connection, "INSERT INTO " + table(connection, composition.linkTable()) + " ("
			+ (branches ? sql.columnRef(BasicTypes.BRANCH_DB_NAME) + ", " : "")
			+ String.join(", ",
				sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME),
				sql.columnRef(BasicTypes.REV_MIN_DB_NAME),
				sql.columnRef(BasicTypes.REV_MAX_DB_NAME),
				sql.columnRef(BasicTypes.REV_CREATE_DB_NAME),
				column(connection, source, ReferencePart.type),
				column(connection, source, ReferencePart.name),
				column(connection, dest, ReferencePart.type),
				column(connection, dest, ReferencePart.name),
				column(connection, attribute, ReferencePart.name),
				sql.columnRef(SQLH.mangleDBName(LinkStorage.SORT_ORDER)))
			+ ") VALUES (" + (branches ? row[0] + ", " : "") + String.join(", ", Long.toString(_nextLink++), row[2], row[3], row[2],
				"'" + composition.table() + "'", row[1], "'" + whole + "'", row[4], Long.toString(reference), "0")
			+ ")"));
	}

	/** The links of the given reference, as source, destination and life time. */
	private static List<String> links(PooledConnection connection, String table, TLReference reference)
			throws Exception {
		DBHelper sql = connection.getSQLDialect();
		MOReference attribute = (MOReference) type(table).getAttribute(ApplicationObjectUtil.META_ATTRIBUTE_ATTR);
		return query(connection, "SELECT " + linkColumn(connection, DBKnowledgeAssociation.REFERENCE_SOURCE_NAME)
			+ ", " + linkColumn(connection, DBKnowledgeAssociation.REFERENCE_DEST_NAME) + ", "
			+ sql.columnRef(BasicTypes.REV_MIN_DB_NAME) + ", " + sql.columnRef(BasicTypes.REV_MAX_DB_NAME) + " FROM "
			+ table(connection, table) + " WHERE " + column(connection, attribute, ReferencePart.name) + " = "
			+ id(reference) + " ORDER BY 1, 3", 4).stream().map(row -> String.join("/", row)).toList();
	}

	private static TLReference parentExecution() {
		return TlAiExecutionFactory.getParentExecutionAgentExecutionAttr();
	}

	/** The names of the parts of the types with a composition or its inverse, in the stored order. */
	private static List<String> storedOrder(MigrationContext context, PooledConnection connection) throws Exception {
		return storedParts(context, connection).stream()
			.map(part -> part.getOwner().getTypeName() + "#" + part.getPartName())
			.toList();
	}

	private static List<String> storedIds(MigrationContext context, PooledConnection connection) throws Exception {
		return storedParts(context, connection).stream().map(part -> part.getID().toExternalForm()).toList();
	}

	private static List<TypePart> storedParts(MigrationContext context, PooledConnection connection)
			throws Exception {
		List<TypePart> result = new ArrayList<>();
		Set<TLStructuredTypePart> shipped = compositions().stream()
			.flatMap(composition -> List.of(composition.whole(), composition.inverse()).stream())
			.collect(Collectors.toSet());
		for (String owner : shipped.stream().map(part -> part.getOwner().getName()).distinct().sorted().toList()) {
			Type type = storedType(context, connection, owner);
			List<TypePart> parts = new ArrayList<>(context.getSQLUtils().getTLTypeParts(connection, type));
			parts.sort((a, b) -> Integer.compare(a.getOrder(), b.getOrder()));
			result.addAll(parts);
		}
		return result;
	}

	private static TypePart storedPart(MigrationContext context, PooledConnection connection, TLReference reference)
			throws Exception {
		TypePart result = context.getSQLUtils().getTLTypePart(connection,
			storedType(context, connection, reference.getOwner().getName()), reference.getName());
		assertNotNull(TLModelUtil.qualifiedName(reference), result);
		return result;
	}

	private static Type storedType(MigrationContext context, PooledConnection connection, String name)
			throws Exception {
		Util util = context.getSQLUtils();
		return util.getTLTypeOrFail(connection, TLContext.TRUNK_ID, MODULE, name);
	}

	private static long id(TypePart part) {
		return ((LongID) part.getID()).longValue();
	}

	private static long id(TLObject object) {
		return ((LongID) object.tId().getObjectName()).longValue();
	}

	private static boolean multipleBranches() {
		return PersistencyLayer.getKnowledgeBase().getMORepository().multipleBranches();
	}

	private static MOClass type(String table) {
		return (MOClass) PersistencyLayer.getKnowledgeBase().getMORepository().getTypeOrNull(table);
	}

	private static String table(PooledConnection connection, String table) throws SQLException {
		return connection.getSQLDialect().tableRef(type(table).getDBMapping().getDBName());
	}

	private static String linkColumn(PooledConnection connection, String end) throws SQLException {
		return column(connection, (MOReference) type(LINKS).getAttribute(end), ReferencePart.name);
	}

	private static String column(PooledConnection connection, MOReference reference, ReferencePart part)
			throws SQLException {
		return connection.getSQLDialect().columnRef(reference.getColumn(part).getDBName());
	}

	private static int update(PooledConnection connection, String sql) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			return statement.executeUpdate(sql);
		}
	}

	private static List<String[]> query(PooledConnection connection, String sql, int columns) throws SQLException {
		List<String[]> result = new ArrayList<>();
		try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
			while (rows.next()) {
				String[] row = new String[columns];
				for (int n = 0; n < columns; n++) {
					row[n] = rows.getString(n + 1);
				}
				result.add(row);
			}
		}
		return result;
	}

	private static String xml(TLStorage storage) {
		return TestDeleteRecordedSessions.normalized(TypedConfiguration.toString(storage));
	}

	private static <C> List<C> processors(Class<C> type) {
		return TestDeleteRecordedSessions.readMigration(VERSION).getProcessors().stream()
			.filter(type::isInstance)
			.map(type::cast)
			.toList();
	}

	/** A migration with the given processors. */
	private static MigrationConfig read(String processors) throws Exception {
		InstantiationContext context = new DefaultInstantiationContext(TestSessionCompositions.class);
		MigrationConfig result = (MigrationConfig) new ConfigurationReader(context,
			Collections.singletonMap(MigrationUtil.ROOT_TAG_NAME,
				TypedConfiguration.getConfigurationDescriptor(MigrationConfig.class)))
					.setSource(CharacterContents.newContent("<" + MigrationUtil.ROOT_TAG_NAME
						+ "><version name='test' module='test'/><processors>" + processors + "</processors></"
						+ MigrationUtil.ROOT_TAG_NAME + ">"))
					.read();
		context.checkErrors();
		return result;
	}

	private static void runProcessors(MigrationContext context, BufferingProtocol log, PooledConnection connection) {
		for (PolymorphicConfiguration<? extends MigrationProcessor> config : TestDeleteRecordedSessions
			.readMigration(VERSION).getProcessors()) {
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
		return KBSetup.withAndWithoutBranches(TestSessionCompositions::kbTest);
	}

	private static Test kbTest() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSessionCompositions.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
