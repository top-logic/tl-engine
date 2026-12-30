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
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.KBTestUtils;
import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.LongID;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.element.model.migration.model.UpdateTLAnnotations;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.migration.data.TypePart;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

/**
 * Tests the migration {@value #VERSION}: a session of the removed kind becomes a chat, and the status
 * of a session is removed from model and table.
 */
public class TestRemoveSessionStatus extends BasicTestCase {

	private static final String VERSION = "Ticket_30802_remove_session_status";

	private static final String MODULE = TlAiExecutionFactory.TL_AI_EXECUTION_MODULE;

	private static final String SESSION = "AgentSession";

	private static final String KIND = "SessionKind";

	private static final String SCHEDULED = "SCHEDULED";

	private static final String STATUS = "status";

	private static final String LINKS = ApplicationObjectUtil.WRAPPER_ATTRIBUTE_ASSOCIATION;

	/**
	 * A stored session of the removed kind is a chat after the migration, in all revisions. The one
	 * with an owner is in the chat history of the owner. The kinds of the other sessions are kept.
	 */
	public void testScheduledSessionsBecomeChats() throws Exception {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		Person owner = TestPerson.createPerson("scheduled-session-owner");
		ObjectKey owned = store.createSession(SessionKind.BACKGROUND, owner, "owned").tId();
		ObjectKey ownerless = store.createSession(SessionKind.BACKGROUND, null, "ownerless").tId();
		ObjectKey background = store.createSession(SessionKind.BACKGROUND, owner, "background").tId();
		ObjectKey script = store.createSession(SessionKind.SCRIPT, owner, "script").tId();
		AgentSession gone = store.createSession(SessionKind.BACKGROUND, owner, "deleted");
		ObjectKey deleted = gone.tId();
		HistoryUtils.updateSessionRevision();
		store.deleteSession(gone);
		HistoryUtils.updateSessionRevision();
		assertEquals(List.of(), chats(owner));
		List<ObjectKey> stored = new ArrayList<>();
		for (ObjectKey session : List.of(owned, ownerless, background, script)) {
			stored.add(session);
			((KnowledgeObject) kb.resolveObjectKey(session)).getOutgoingAssociations(LINKS)
				.forEachRemaining(link -> stored.add(link.tId()));
		}

		CommittedMigration.runProcessors("<create-classifier name='" + MODULE + ":" + KIND + "#" + SCHEDULED + "'/>"
			+ "<create-property name='" + MODULE + ":" + SESSION + "#" + STATUS + "' type='tl.core:String'/>"
			+ "<add-mo-attribute table='" + SESSION + "'><mo_attribute att_name='" + STATUS
			+ "' att_type='String' db_size='255' mandatory='false'/></add-mo-attribute>");
		TLID[] scheduled = new TLID[1];
		CommittedMigration.withConnection((context, log, connection) -> {
			scheduled[0] = context.getSQLUtils()
				.getTLTypePartOrFail(connection, TLContext.TRUNK_ID, MODULE, KIND, SCHEDULED).getID();
			for (ObjectKey session : List.of(owned, ownerless, deleted)) {
				assertEquals(1, update(connection, "UPDATE " + links(connection) + " SET "
					+ column(connection, DBKnowledgeAssociation.REFERENCE_DEST_NAME) + " = " + id(scheduled[0])
					+ " WHERE " + column(connection, DBKnowledgeAssociation.REFERENCE_SOURCE_NAME) + " = "
					+ id(session.getObjectName()) + " AND "
					+ column(connection, ApplicationObjectUtil.META_ATTRIBUTE_ATTR) + " = "
					+ id(TlAiExecutionFactory.getKindAgentSessionAttr().tId().getObjectName())));
			}
			assertEquals(3, linksTo(connection, scheduled[0]));
			assertTrue(hasStatusColumn(context.getPersistentSchema().getMetaObjects().getTypes().get(SESSION)));
		});

		CommittedMigration.runVersion(VERSION);

		// Repeated, the migration changes nothing.
		for (int n = 0; n < 2; n++) {
			CommittedMigration.withConnection((context, log, connection) -> {
				assertEquals("In no revision.", 0, linksTo(connection, scheduled[0]));
				assertFalse(names(context.getSQLUtils().getTLTypeParts(connection,
					context.getSQLUtils().getTLTypeOrFail(connection, TLContext.TRUNK_ID, MODULE, KIND)))
						.contains(SCHEDULED));
				assertFalse(names(context.getSQLUtils().getTLTypeParts(connection,
					context.getSQLUtils().getTLTypeOrFail(connection, TLContext.TRUNK_ID, MODULE, SESSION)))
						.contains(STATUS));
				assertFalse(
					hasStatusColumn(context.getPersistentSchema().getMetaObjects().getTypes().get(SESSION)));
			});
			KBTestUtils.removeFromCache(kb, stored);
			assertEquals(TlAiExecutionFactory.getCHATSessionKindClassifier().tId(), kind(kb, owned));
			assertEquals(TlAiExecutionFactory.getCHATSessionKindClassifier().tId(), kind(kb, ownerless));
			assertEquals(TlAiExecutionFactory.getBACKGROUNDSessionKindClassifier().tId(), kind(kb, background));
			assertEquals(TlAiExecutionFactory.getSCRIPTSessionKindClassifier().tId(), kind(kb, script));
			CommittedMigration.runVersion(VERSION);
		}

		HistoryUtils.updateSessionRevision();
		assertEquals("In the history of the owner.", List.of("owned"),
			AgentExecutionStore.getInstance().sessionsForOwner(session(kb, owned).getOwner(), SessionKind.CHAT)
				.stream().map(AgentSession::getTitle).toList());
		for (ObjectKey session : List.of(owned, ownerless, background, script)) {
			store.deleteSession(session(kb, session));
		}
		HistoryUtils.updateSessionRevision();
	}

	/** The annotations the migration sets for a session are the shipped ones. */
	public void testAnnotationsAreTheShippedOnes() {
		TLClass shipped = TlAiExecutionFactory.getAgentSessionType();
		UpdateTLAnnotations.Config update = TestDeleteRecordedSessions.readMigration(VERSION).getProcessors().stream()
			.filter(UpdateTLAnnotations.Config.class::isInstance)
			.map(UpdateTLAnnotations.Config.class::cast)
			.findFirst().get();
		assertEquals(shipped.getAnnotations().stream().map(TestRemoveSessionStatus::xml).sorted().toList(),
			update.getAnnotations().stream().map(TestRemoveSessionStatus::xml).sorted().toList());
	}

	private static String xml(TLAnnotation annotation) {
		return TestDeleteRecordedSessions.normalized(TypedConfiguration.toString(annotation));
	}

	private static List<String> chats(Person owner) {
		return AgentExecutionStore.getInstance().sessionsForOwner(owner, SessionKind.CHAT).stream()
			.map(AgentSession::getTitle).toList();
	}

	private static ObjectKey kind(KnowledgeBase kb, ObjectKey session) {
		return session(kb, session).getKind().tId();
	}

	private static AgentSession session(KnowledgeBase kb, ObjectKey key) {
		KnowledgeItem item = kb.resolveObjectKey(key);
		return (AgentSession) (TLObject) item.getWrapper();
	}

	private static List<String> names(List<TypePart> parts) {
		return parts.stream().map(TypePart::getPartName).toList();
	}

	private static boolean hasStatusColumn(Object table) {
		return ((MetaObjectConfig) table).getAttributes().stream()
			.anyMatch(attribute -> STATUS.equals(attribute.getAttributeName()));
	}

	private static int linksTo(PooledConnection connection, TLID target) throws SQLException {
		try (Statement statement = connection.createStatement();
				ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM " + links(connection) + " WHERE "
					+ column(connection, DBKnowledgeAssociation.REFERENCE_DEST_NAME) + " = " + id(target))) {
			assertTrue(rows.next());
			return rows.getInt(1);
		}
	}

	private static int update(PooledConnection connection, String sql) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			return statement.executeUpdate(sql);
		}
	}

	private static MOClass linkTable() {
		return (MOClass) PersistencyLayer.getKnowledgeBase().getMORepository().getTypeOrNull(LINKS);
	}

	private static String links(PooledConnection connection) throws SQLException {
		return connection.getSQLDialect().tableRef(linkTable().getDBMapping().getDBName());
	}

	private static String column(PooledConnection connection, String reference) throws SQLException {
		DBHelper sql = connection.getSQLDialect();
		return sql.columnRef(
			((MOReference) linkTable().getAttributeOrNull(reference)).getColumn(ReferencePart.name).getDBName());
	}

	private static long id(TLID id) {
		return ((LongID) id).longValue();
	}

	/**
	 * The suite, against a knowledge base with the model.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestRemoveSessionStatus.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
