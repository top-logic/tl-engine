/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TopLogicSecurityContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.tools.model.ObjectEditTool;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.base.locking.LockService;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.MemoryKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.TaskState;
import com.top_logic.ai.core.execution.AgentExecutionStore.WaitingMessage;
import com.top_logic.ai.core.execution.ExecutionRecorder;
import com.top_logic.ai.core.execution.UsageAttribution;
import com.top_logic.ai.core.execution.UsageLedger;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.AgentTask;
import com.top_logic.ai.core.execution.model.ArchivedPage;
import com.top_logic.ai.core.citation.PageArchive;
import com.top_logic.ai.core.document.DocumentContent;
import com.top_logic.ai.core.execution.model.DocumentKind;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.Turn;
import com.top_logic.ai.core.screenshots.ScreenshotService;
import com.top_logic.ai.core.screenshots.model.Screenshot;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UserMemory;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.ai.core.tools.model.TidResolver;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.autoconf.InAppServiceConfigStore;
import com.top_logic.util.model.ModelService;

/**
 * The shipped access policy for the conversations of the agents (Ticket #30144): <b>the owner, plus
 * administrators</b>, in an application with model-based security, and what belongs to a conversation
 * read by whoever the application lets read the conversation.
 *
 * <p>
 * Asked the way a view asks: TL-Script evaluated for a user who is no administrator, which hides
 * every object that user may not discover. Nothing is stubbed - the roles come from the role rules
 * of {@code tl-ai-core.chatSecurity.config.xml}, the grants and access parents from its
 * {@code <security-config>}.
 * </p>
 */
public class TestChatSessionAccessPolicy extends BasicTestCase {

	/** The scoped session list of a host page, as documented on the chat element's subject. */
	private static final String SESSIONS_ABOUT =
		"x -> $x.referers(`tl.ai.execution:AgentSession#subject`)";

	/** Every session the acting user can see. */
	private static final String ALL_SESSIONS = "all(`tl.ai.execution:AgentSession`)";

	/** Every memory the acting user can see. */
	private static final String ALL_MEMORIES = "all(`tl.ai.execution:UserMemory`)";

	/** Every usage record the acting user can see. */
	private static final String ALL_USAGE = "all(`tl.ai.execution:UsageRecord`)";

	/** The chats of the acting user, as the chat lists of the shipped chat pages ask for them. */
	private static final String OWN_CHATS =
		"currentUser().referers(`tl.ai.execution:AgentSession#owner`)"
			+ ".filter(s -> $s.get(`tl.ai.execution:AgentSession#kind`) == `tl.ai.execution:SessionKind#CHAT`)"
			+ ".sort((s -> $s.get(`tl.ai.execution:AgentSession#lastUpdated`)).comparator().desc())";

	/** The memories of the acting user, as the memory list of the shipped chat page asks for them. */
	private static final String OWN_MEMORIES =
		"currentUser().referers(`tl.ai.execution:UserMemory#owner`)"
			+ ".sort((m -> $m.get(`tl.ai.execution:UserMemory#createdAt`)).comparator().desc())";

	/** The runs of a session, as the chat list of the demo asks for them. */
	private static final String EXECUTIONS_OF =
		"s -> $s.get(`tl.ai.execution:AgentSession#executions`)";

	/** The plan of a session. */
	private static final String TASKS_OF = "s -> $s.get(`tl.ai.execution:AgentSession#tasks`)";

	/** The questions a run asked. */
	private static final String INTERACTIONS_OF =
		"e -> $e.get(`tl.ai.execution:AgentExecution#interactions`)";

	/** The turns of a run. */
	private static final String TURNS_OF = "e -> $e.get(`tl.ai.execution:AgentExecution#turns`)";

	/** The documents of a session, as the document list of the shipped chat page asks for them. */
	private static final String DOCUMENTS_OF = "s -> $s.get(`tl.ai.execution:AgentSession#documents`)";

	/** What the delete button of a document runs. */
	private static final String DELETE_DOCUMENT = "d -> aiDocumentDelete($d)";

	/** A script function returning the session it was given, as {@code chatStart} returns one. */
	private static final String RENAME = "s -> aiSessionRename($s, 'renamed')";

	/** The role of the test configuration that may create an {@link AgentFile}. */
	private static final String FILE_CREATOR_ROLE = "TestFileCreator";

	/** The role of the test configuration that may read a conversation. */
	private static final String CHAT_READER_ROLE = "TestChatReader";

	/** The role of the test configuration that may read and write a conversation. */
	private static final String CHAT_WRITER_ROLE = "TestChatWriter";

	/** The accounts and objects, made once: no test here leaves them changed for another one. */
	private static Person owner;

	private static Person stranger;

	private static Person administrator;

	private static TLObject subject;

	private static AgentSession ownedSession;

	private static AgentSession foreignSession;

	private static AgentSession ownerlessSession;

	/** A session of the {@link #owner} that is no chat. */
	private static AgentSession ownedBackgroundSession;

	private static AgentExecution ownedExecution;

	private static AgentTask ownedTask;

	private static InteractionRequest ownedInteraction;

	private static Turn ownedTurn;

	private static UserMemory ownedMemory;

	private static UserMemory foreignMemory;

	private static GeneratedDocument ownedDocument;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner != null) {
			return;
		}
		owner = TestPerson.createPerson("chat-policy-owner");
		stranger = TestPerson.createPerson("chat-policy-stranger");
		administrator = TestPerson.createPerson("chat-policy-admin");
		// Any object can be what a conversation is about. The owner's own account is one the owner
		// may read, as a host page's object is: referers() looks up nothing from an object the
		// acting user may not read.
		subject = owner;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			administrator.setAdmin(true);
			tx.commit();
		}

		AgentExecutionStore store = AgentExecutionStore.getInstance();
		ownedSession = store.createSession(SessionKind.CHAT, owner, "owned");
		foreignSession = store.createSession(SessionKind.CHAT, stranger, "foreign");
		ownerlessSession = store.createSession(SessionKind.BACKGROUND, null, "background");
		ownedBackgroundSession = store.createSession(SessionKind.BACKGROUND, owner, "owned background");
		store.setSubject(ownedSession, subject);
		store.setSubject(foreignSession, subject);
		store.setSubject(ownerlessSession, subject);

		ownedExecution = store.beginExecution(ownedSession, "chat-policy-run", "agent", null, null, null);
		store.syncTasks(ownedSession,
			List.of(
				new TaskState("1", "a step", null, null, TaskStore.STATUS_PENDING, null, List.of(), 1)), 1, null);
		ownedInteraction = store.createInteraction(ownedExecution, InteractionType.QUESTION,
			"chat-policy-question", "A question", "Which one?", null);
		store.writeTurns(ownedExecution, List.of(PersistedTurn.create().setId("chat-policy-turn").setTurnNumber(1)));

		ownedMemory = store.createMemory(owner, MemoryKind.FACT, "owned memory", null);
		foreignMemory = store.createMemory(stranger, MemoryKind.FACT, "foreign memory", null);
		// The store writes on its own thread: this thread sees the session only after catching up.
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			BinaryData file = BinaryDataFactory.createBinaryData("Hello".getBytes(StandardCharsets.UTF_8),
				"text/plain", "notes.txt");
			ownedDocument = GeneratedDocument.create(ownedSession, "Notes", DocumentKind.scriptClassifier(),
				new DocumentContent("binary(name: \"notes.txt\", data: \"Hello\")", file));
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		ownedTask = store.tasksOf(ownedSession).get(0);
		ownedTurn = store.turnsOf(ownedExecution).get(0);
	}

	/**
	 * Runs each test with the security checks on, so that the rights are decided for the account
	 * each question names, not bypassed for the system context the test runs in.
	 */
	@Override
	protected void runTest() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> withSecurityChecks(true, () -> {
			super.runTest();
			return null;
		});
	}

	/**
	 * The owner finds their own session through the subject, and not the session another user
	 * holds about the same object.
	 */
	public void testReferersFindOwnSessionOnly() {
		assertEquals(Set.of(ownedSession), asSet(evalAs(owner, SESSIONS_ABOUT, subject)));
	}

	/** An administrator sees every session, the ownerless one of a background job included. */
	public void testAdministratorFindsEverySession() {
		assertEquals(Set.of(ownedSession, foreignSession, ownerlessSession),
			asSet(evalAs(administrator, SESSIONS_ABOUT, subject)));
	}

	/** A scan over all sessions keeps the acting user's own. */
	public void testAllKeepsOwnSessionsOnly() {
		Set<Object> visible = asSet(evalAs(owner, ALL_SESSIONS));
		assertTrue(visible.contains(ownedSession));
		assertFalse(visible.contains(foreignSession));
		assertFalse("A session without an owner has no role holder.", visible.contains(ownerlessSession));
	}

	/** A script function's result reaches the view when it is the user's own session. */
	public void testScriptFunctionReturnsOwnSession() {
		assertEquals(ownedSession, evalAs(owner, RENAME, ownedSession));
	}

	/** The runs, the plan, the turns and the questions of a session are readable with the session. */
	public void testPartsFollowTheirSession() {
		assertEquals(Set.of(ownedExecution), asSet(evalAs(owner, EXECUTIONS_OF, ownedSession)));
		assertEquals(Set.of(ownedTask), asSet(evalAs(owner, TASKS_OF, ownedSession)));
		assertEquals(Set.of(ownedInteraction), asSet(evalAs(owner, INTERACTIONS_OF, ownedExecution)));
		assertEquals(Set.of(ownedTurn), asSet(evalAs(owner, TURNS_OF, ownedExecution)));

		// A stranger may not read the session or the run, so their parts cannot be looked up.
		assertReadDenied(EXECUTIONS_OF, ownedSession);
		assertReadDenied(TASKS_OF, ownedSession);
		assertReadDenied(INTERACTIONS_OF, ownedExecution);
		assertReadDenied(TURNS_OF, ownedExecution);
	}

	private void assertReadDenied(String script, Object arg) {
		try {
			evalAs(stranger, script, arg);
			fail("A stranger must not read the parts of a foreign session: " + script);
		} catch (ReadDenied ex) {
			// Expected: a denied read aborts the script.
		}
	}

	/** An administrator reads the turns of every conversation, to evaluate the ratings. */
	public void testAdministratorReadsTurns() {
		assertEquals(Set.of(ownedTurn), asSet(evalAs(administrator, TURNS_OF, ownedExecution)));
		assertTrue(rights(owner).canRead(ownedTurn));
		assertFalse(rights(stranger).canRead(ownedTurn));
	}

	/** What an account consumed is read by administrators alone, and changed by no role. */
	public void testUsageRecordsAreForAdministrators() {
		UsageLedger.record(new UsageAttribution(owner, ExecutionRecorder.conversationIdOf(ownedSession), "agent", null,
			"model", UsageLedger.Purpose.ANSWER), new TokenUsage(1, 1, 0, 0, 0), null);
		// Read behind the queued write.
		AgentExecutionStore.getInstance().usageLedger().spentSince(owner, null);
		HistoryUtils.updateSessionRevision();

		Set<Object> all = asSet(evalAs(administrator, ALL_USAGE));
		assertFalse("An administrator sees the usage.", all.isEmpty());
		TLObject usage = (TLObject) all.iterator().next();
		assertEquals(Set.of(), asSet(evalAs(owner, ALL_USAGE)));
		assertEquals(Set.of(), asSet(evalAs(stranger, ALL_USAGE)));
		assertFalse(rights(owner).canRead(usage));
		assertFalse(rights(stranger).canRead(usage));
	}

	/** A memory is its owner's. */
	public void testAllKeepsOwnMemoriesOnly() {
		Set<Object> visible = asSet(evalAs(owner, ALL_MEMORIES));
		assertTrue(visible.contains(ownedMemory));
		assertFalse(visible.contains(foreignMemory));
	}

	/**
	 * Navigating back from the own account finds the account's own chats, and neither a session of
	 * its own that is no chat nor the chat of another account.
	 */
	public void testAccountFindsOwnChatsThroughReferers() {
		assertFalse("The rights decide, not the administrator.", owner.isAdmin());
		assertTrue(asSet(evalAs(owner, ALL_SESSIONS)).contains(ownedBackgroundSession));

		assertEquals(List.of(ownedSession), asList(evalAs(owner, OWN_CHATS)));
		assertEquals(List.of(foreignSession), asList(evalAs(stranger, OWN_CHATS)));
	}

	/** Navigating back from the own account finds the account's own memories only. */
	public void testAccountFindsOwnMemoriesThroughReferers() {
		assertFalse("The rights decide, not the administrator.", owner.isAdmin());

		assertEquals(List.of(ownedMemory), asList(evalAs(owner, OWN_MEMORIES)));
		assertEquals(List.of(foreignMemory), asList(evalAs(stranger, OWN_MEMORIES)));
	}

	/**
	 * A chat and a memory are found as soon as they are created, and no longer once they are
	 * deleted.
	 */
	public void testReferersFollowCreationAndDeletion() {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		assertEquals(Set.of(ownedSession), asSet(evalAs(owner, OWN_CHATS)));
		assertEquals(Set.of(ownedMemory), asSet(evalAs(owner, OWN_MEMORIES)));

		AgentSession chat = store.createSession(SessionKind.CHAT, owner, "another chat");
		UserMemory memory = store.createMemory(owner, MemoryKind.FACT, "another memory", null);
		HistoryUtils.updateSessionRevision();
		assertEquals(Set.of(ownedSession, chat), asSet(evalAs(owner, OWN_CHATS)));
		assertEquals(Set.of(ownedMemory, memory), asSet(evalAs(owner, OWN_MEMORIES)));

		store.deleteSession(chat);
		store.deleteMemory(memory);
		HistoryUtils.updateSessionRevision();
		assertEquals(Set.of(ownedSession), asSet(evalAs(owner, OWN_CHATS)));
		assertEquals(Set.of(ownedMemory), asSet(evalAs(owner, OWN_MEMORIES)));
	}

	/**
	 * The owner may edit their session and their memory, which renaming and deleting them need, and
	 * nobody else may read or edit them.
	 */
	public void testOwnerWritesOwnSessionOnly() {
		assertTrue(rights(owner).canRead(ownedSession));
		assertTrue(rights(owner).canWrite(ownedSession));
		assertFalse(rights(stranger).canRead(ownedSession));
		assertFalse(rights(stranger).canWrite(ownedSession));

		assertTrue(rights(owner).canRead(ownedMemory));
		assertTrue(rights(owner).canWrite(ownedMemory));
		assertFalse(rights(stranger).canRead(ownedMemory));
		assertFalse(rights(stranger).canWrite(ownedMemory));
	}

	/**
	 * A document of a conversation nobody else may read is the owner's alone: the owner reads it and
	 * edits its source, nobody else reads it or the file stored with it, and the delete function refuses
	 * anybody else.
	 */
	public void testDocumentIsItsOwnersOnly() {
		assertEquals(owner, ownedDocument.getOwner());
		assertTrue(rights(owner).canRead(ownedDocument));
		assertTrue(rights(owner).canWrite(ownedDocument));
		assertFalse(rights(stranger).canRead(ownedDocument));
		assertFalse(rights(stranger).canWrite(ownedDocument));
		assertTrue(rights(administrator).canRead(ownedDocument));

		TLStructuredTypePart file = ownedDocument.tType().getPart(GeneratedDocument.FILE_ATTR);
		assertNotNull("The file is stored with the document.", ownedDocument.getFile());
		assertTrue(rights(owner).canRead(ownedDocument, file));
		assertTrue(rights(owner).canWrite(ownedDocument, file));
		assertFalse(rights(stranger).canRead(ownedDocument, file));
		assertFalse(rights(stranger).canWrite(ownedDocument, file));

		try {
			evalAs(stranger, DELETE_DOCUMENT, ownedDocument);
			fail("A stranger must not delete the document.");
		} catch (RuntimeException ex) {
			// Expected: the refusal, possibly wrapped by the script evaluation.
		}
		assertTrue(ownedDocument.tValid());
	}

	/**
	 * Whoever may read a conversation reads its files and their content, but may neither change nor
	 * delete them - not even with the right to write the conversation - and does not see the upload
	 * address. Whoever may not read the conversation does not read its files.
	 */
	public void testReaderOfAConversationReadsItsFiles() {
		Person reader = TestPerson.createPerson("chat-policy-reader");
		Person writer = TestPerson.createPerson("chat-policy-writer");
		AgentSession chat = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "shared");
		HistoryUtils.updateSessionRevision();
		AgentExecutionStore.getInstance().recordWaitingRun(chat, "agent",
			new WaitingMessage(owner, List.of(notes()), parts -> {
				ConversationLog log = new ConversationLog();
				log.startTurn().setUserParts(List.copyOf(parts));
				return ConversationLogSerializer.toDtos(log.turns()).get(0);
			}, WaitingMessage.KEEP_ALL, Set.of()));
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			BoundedRole.assignRole(chat, reader, BoundedRole.getRoleByName(CHAT_READER_ROLE));
			BoundedRole.assignRole(chat, writer, BoundedRole.getRoleByName(CHAT_WRITER_ROLE));
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		AgentFile file = chat.getFiles().get(0);
		String fileId = ReadFilter.idOf(file);
		TLStructuredTypePart content = file.tType().getPart(AgentFile.FILE_ATTR);

		assertTrue(rights(writer).canWrite(chat));
		for (Person participant : List.of(reader, writer)) {
			assertTrue(rights(participant).canRead(file));
			assertTrue(rights(participant).canRead(file, content));
			assertNotNull(TidResolver.resolveFile(fileId, rights(participant)));

			assertFalse("Only Read comes from the conversation.", rights(participant).canWrite(file));
			assertFalse(rights(participant).canWrite(file, content));
			assertFalse(allowed(participant, file, SimpleBoundCommandGroup.DELETE));
			assertUploadAddressHidden(participant, file);
		}

		assertTrue(rights(owner).canWrite(file, content));
		assertUploadAddressHidden(owner, file);

		assertFalse(rights(stranger).canRead(file));
		assertFalse(rights(stranger).canRead(file, content));
		try {
			TidResolver.resolveFile(fileId, rights(stranger));
			fail("A stranger must not get the file.");
		} catch (IllegalArgumentException ex) {
			// Expected: refused like an identifier that does not exist.
		}

		AgentExecutionStore.getInstance().deleteSession(chat);
		HistoryUtils.updateSessionRevision();
		assertFalse("The file goes with the conversation.", file.tValid());
	}

	/**
	 * Whoever may read a conversation reads its documents and their content, as the document list of
	 * the chat asks for them, but may neither change nor delete them - not even with the right to write
	 * the conversation.
	 */
	public void testReaderOfAConversationReadsItsDocuments() {
		Person reader = TestPerson.createPerson("chat-policy-document-reader");
		Person writer = TestPerson.createPerson("chat-policy-document-writer");
		AgentSession chat = sharedChat(reader, writer);
		GeneratedDocument document;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			document = GeneratedDocument.create(chat, "Notes", DocumentKind.scriptClassifier(),
				new DocumentContent("binary(name: \"notes.txt\", data: \"Hello\")", notes()));
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		TLStructuredTypePart file = document.tType().getPart(GeneratedDocument.FILE_ATTR);
		TLStructuredTypePart source = document.tType().getPart(GeneratedDocument.SOURCE_ATTR);

		assertTrue(rights(writer).canWrite(chat));
		for (Person participant : List.of(reader, writer)) {
			assertEquals(Set.of(document), asSet(evalAs(participant, DOCUMENTS_OF, chat)));
			assertTrue(rights(participant).canRead(document));
			assertTrue(rights(participant).canRead(document, file));
			assertTrue(rights(participant).canRead(document, source));

			assertFalse("Only Read comes from the conversation.", rights(participant).canWrite(document));
			assertFalse(rights(participant).canWrite(document, source));
			assertFalse(allowed(participant, document, SimpleBoundCommandGroup.DELETE));
			ToolResult changed = callAs(participant, context -> new ObjectEditTool()
				.updateObject(ReadFilter.idOf(document), Map.of(GeneratedDocument.TITLE_ATTR, "changed"), context));
			assertTrue(changed.text(), changed.failed());
			try {
				evalAs(participant, DELETE_DOCUMENT, document);
				fail("A reader must not delete the document.");
			} catch (RuntimeException ex) {
				// Expected: the refusal, possibly wrapped by the script evaluation.
			}
			assertTrue(document.tValid());
			assertEquals("Notes", document.getTitle());
		}
		assertTrue(rights(owner).canWrite(document, source));

		assertFalse(rights(stranger).canRead(document));
		assertFalse(rights(stranger).canRead(document, file));
		AgentExecutionStore.getInstance().deleteSession(chat);
	}

	/** A chat of the {@link #owner} a reader may read and a writer may read and write. */
	private static AgentSession sharedChat(Person reader, Person writer) {
		AgentSession chat = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "shared");
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			BoundedRole.assignRole(chat, reader, BoundedRole.getRoleByName(CHAT_READER_ROLE));
			BoundedRole.assignRole(chat, writer, BoundedRole.getRoleByName(CHAT_WRITER_ROLE));
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		return chat;
	}

	/** An application keeps documents and files for their owner with an access parent of its own. */
	public void testApplicationKeepsTypesForTheirOwner() throws Exception {
		Person reader = TestPerson.createPerson("chat-policy-excluded-reader");
		Person writer = TestPerson.createPerson("chat-policy-excluded-writer");
		AgentSession chat = sharedChat(reader, writer);
		GeneratedDocument document;
		AgentFile file;
		Screenshot screenshot;
		ArchivedPage page;
		PageArchive.Copy copy = PageArchive.getInstance().archive("https://example.com/kept", "Kept", "Kept text.", owner,
			null, ExecutionRecorder.conversationIdOf(chat));
		HistoryUtils.updateSessionRevision();
		page = PageArchive.find(copy.handle()).get();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			document = GeneratedDocument.create(chat, "Notes", DocumentKind.scriptClassifier(),
				new DocumentContent("binary(name: \"notes.txt\", data: \"Hello\")", notes()));
			file = AgentFile.create(owner, "notes.txt", notes(), null);
			chat.addFile(file);
			screenshot = ScreenshotService.getInstance().createScreenshot(chat, "page.png", new byte[] { 1 },
				"https://example.com/");
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();

		for (TLObject object : List.of(document, file, screenshot, page)) {
			String type = TLModelUtil.qualifiedName(object.tType());
			assertTrue(type, rights(reader).canRead(object));

			ModelAccessRights configured = rightsWithAccessParent(type, "<self config:override='true'/>");
			assertTrue(type, mayRead(configured, owner, object));
			assertFalse(type, mayRead(configured, reader, object));
			assertFalse(type, mayRead(configured, writer, object));
			assertTrue("The other rights stay as shipped.", mayRead(configured, reader, chat));
		}
		AgentExecutionStore.getInstance().deleteSession(chat);
	}

	/**
	 * Decided on a thread without an interaction, and so in one of its own: an interaction keeps the
	 * decisions made in it, also those of other rights.
	 */
	private static boolean mayRead(ModelAccessRights configured, Person account, TLObject object) {
		return CompletableFuture.supplyAsync(
			() -> TLContextManager.<Boolean, RuntimeException, RuntimeException> inPersonContext(account,
				() -> Boolean.valueOf(new ModelAccessRightsSecurity(account, configured).canRead(object))))
			.join().booleanValue();
	}

	/**
	 * The rights of an application whose configuration, layered onto the shipped one, sets the access
	 * parent of the given type.
	 */
	private static ModelAccessRights rightsWithAccessParent(String type, String accessParent) throws Exception {
		File file = File.createTempFile("access-parent", ".config.xml", BasicTestCase.createdCleanTestDir("accessParent"));
		FileUtilities.writeStringToFile("""
			<application xmlns:config="http://www.top-logic.com/ns/config/6.0">
				<services>
					<config service-class="com.top_logic.model.security.SecurityConfigurationService">
						<instance>
							<security-config>
								<class name="%s">
									<access-parent>%s</access-parent>
								</class>
							</security-config>
						</instance>
					</config>
				</services>
			</application>
			""".formatted(type, accessParent), file);
		ApplicationConfig.Config effective =
			InAppServiceConfigStore.readOnto(InAppServiceConfigStore.readBase(file), file);
		BufferingProtocol log = new BufferingProtocol();
		SecurityConfigurationService result = new SecurityConfigurationService(new DefaultInstantiationContext(log),
			(SecurityConfigurationService.Config) effective.getServices().get(SecurityConfigurationService.class)
				.getInstance());
		log.checkErrors();
		return result;
	}

	/** A file that belongs to no conversation is read by its owner alone. */
	public void testFileWithoutConversationIsItsOwners() {
		AgentFile file;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			file = AgentFile.create(owner, "notes.txt", notes(), null);
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();

		assertTrue(rights(owner).canRead(file));
		assertTrue(rights(owner).canWrite(file));
		assertFalse(rights(stranger).canRead(file));
	}

	/**
	 * An account cannot take an object into a conversation: it would open the object to the readers of
	 * that conversation, and delete a part of it with the conversation. That also holds for an object
	 * the account may read as a reader of another conversation.
	 */
	public void testObjectsOfAConversationAreLocked() {
		Person reader = TestPerson.createPerson("chat-policy-taker");
		AgentSession chat = sharedChat(reader, reader);
		PageArchive.Copy copy = PageArchive.getInstance().archive("https://example.com/foreign", "Foreign", "Foreign text.",
			owner, null, ExecutionRecorder.conversationIdOf(chat));
		AgentSession own = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, reader, "own");
		HistoryUtils.updateSessionRevision();
		ArchivedPage foreign = PageArchive.find(copy.handle()).get();
		assertTrue(rights(reader).canRead(foreign));
		assertTrue(rights(reader).canWrite(own));

		for (String attribute : List.of(AgentSession.FILES_ATTR, AgentSession.DOCUMENTS_ATTR,
			AgentSession.SCREENSHOTS_ATTR, AgentSession.ARCHIVED_PAGES_ATTR, AgentSession.EXECUTIONS_ATTR,
			AgentSession.TASKS_ATTR)) {
			TLStructuredTypePart part = own.tType().getPart(attribute);
			assertTrue(attribute, rights(reader).canRead(own, part));
			assertFalse(attribute, rights(reader).canWrite(own, part));
		}
		ToolResult taken = callAs(reader, context -> new ObjectEditTool().updateObject(ReadFilter.idOf(own),
			Map.of(AgentSession.ARCHIVED_PAGES_ATTR, List.of(ReadFilter.idOf(foreign))), context));
		assertTrue(taken.text(), taken.failed());
		assertTrue(taken.text(), taken.text().contains("may not change '" + AgentSession.ARCHIVED_PAGES_ATTR + "'"));
		assertEquals(Set.of(), own.getArchivedPages());

		AgentExecutionStore.getInstance().deleteSession(own);
		AgentExecutionStore.getInstance().deleteSession(chat);
	}

	/**
	 * An account with the right to write its own conversation, or even one of another account, cannot
	 * move a run, a task, a question or a turn from one to the other, whichever side it changes.
	 */
	public void testPartsCannotBeMovedToAnotherConversation() {
		Person taker = TestPerson.createPerson("chat-policy-mover");
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession own = store.createSession(SessionKind.CHAT, taker, "own");
		AgentExecution ownRun = store.beginExecution(own, "chat-policy-own-run", "agent", null, null, null);
		AgentSession chat = sharedChat(taker, taker);
		AgentExecution run = store.beginExecution(chat, "chat-policy-shared-run", "agent", null, null, null);
		store.syncTasks(chat, List.of(
			new TaskState("1", "a step", null, null, TaskStore.STATUS_PENDING, null, List.of(), 1)), 1, null);
		store.createInteraction(run, InteractionType.QUESTION, "chat-policy-shared-question", "A question", "Which?",
			null);
		store.writeTurns(run, List.of(PersistedTurn.create().setId("chat-policy-shared-turn").setTurnNumber(1)));
		HistoryUtils.updateSessionRevision();
		AgentTask task = store.tasksOf(chat).get(0);
		InteractionRequest question = run.getInteractions().iterator().next();
		Turn turn = store.turnsOf(run).get(0);

		// The runs and tasks the account can read, but not those of a stranger.
		for (TLObject part : List.of(run, task, question, turn)) {
			assertTrue(rights(taker).canRead(part));
			assertFalse(rights(stranger).canRead(part));
		}
		for (String attribute : List.of(AgentExecution.INTERACTIONS_ATTR, AgentExecution.TURNS_ATTR)) {
			TLStructuredTypePart part = ownRun.tType().getPart(attribute);
			assertTrue(attribute, rights(taker).canRead(ownRun, part));
			assertFalse(attribute, rights(taker).canWrite(ownRun, part));
			assertFalse("Not the owner either: " + attribute, rights(owner).canWrite(run, part));
		}

		assertNotMovable(taker, own, AgentSession.EXECUTIONS_ATTR, List.of(ReadFilter.idOf(run)));
		assertNotMovable(taker, own, AgentSession.TASKS_ATTR, List.of(ReadFilter.idOf(task)));
		assertNotMovable(taker, ownRun, AgentExecution.INTERACTIONS_ATTR, List.of(ReadFilter.idOf(question)));
		assertNotMovable(taker, ownRun, AgentExecution.TURNS_ATTR, List.of(ReadFilter.idOf(turn)));
		assertNotMovable(taker, run, AgentExecution.SESSION_ATTR, ReadFilter.idOf(own));
		assertNotMovable(taker, task, AgentTask.SESSION_ATTR, ReadFilter.idOf(own));
		assertNotMovable(taker, question, InteractionRequest.EXECUTION_ATTR, ReadFilter.idOf(ownRun));
		assertNotMovable(taker, turn, Turn.EXECUTION_ATTR, ReadFilter.idOf(ownRun));

		assertEquals(chat, run.getSession());
		assertEquals(chat, task.getSession());
		assertEquals(run, question.getExecution());
		assertEquals(run, turn.getExecution());
		assertEquals(Set.of(ownRun), own.getExecutions());
		store.deleteSession(own);
		store.deleteSession(chat);
	}

	private static void assertNotMovable(Person account, TLObject object, String attribute, Object value) {
		ToolResult result = callAs(account,
			context -> new ObjectEditTool().updateObject(ReadFilter.idOf(object), Map.of(attribute, value), context));
		assertTrue(attribute + ": " + result.text(), result.failed());
		HistoryUtils.updateSessionRevision();
	}

	private static void assertUploadAddressHidden(Person account, AgentFile file) {
		for (String attribute : List.of(AgentFile.UPLOAD_SECRET_HASH_ATTR, AgentFile.UPLOAD_EXPIRES_AT_ATTR)) {
			assertFalse(attribute, rights(account).canRead(file, file.tType().getPart(attribute)));
			assertFalse(attribute, rights(account).canWrite(file, file.tType().getPart(attribute)));
		}
	}

	private static boolean allowed(Person account, TLObject object, BoundCommandGroup operation) {
		return ModelAccessRights.getInstance().isAllowed(account, object, operation);
	}

	private static BinaryData notes() {
		return BinaryDataFactory.createBinaryData("Hello".getBytes(StandardCharsets.UTF_8), "text/plain", "notes.txt");
	}

	/**
	 * The agent of an owner cannot hand an object over to another account, while it still changes
	 * what the owner may change.
	 */
	public void testOwnerCannotBeReassigned() {
		AgentFile file;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			file = AgentFile.create(owner, "notes.txt", null, null);
			tx.commit();
		}

		assertOwnerLocked(ownedBackgroundSession, AgentSession.OWNER_ATTR, AgentSession.TITLE_ATTR);
		assertOwnerLocked(ownedMemory, UserMemory.OWNER_ATTR, UserMemory.TEXT_ATTR);
		assertOwnerLocked(ownedDocument, GeneratedDocument.OWNER_ATTR, GeneratedDocument.TITLE_ATTR);
		assertOwnerLocked(file, AgentFile.OWNER_ATTR, AgentFile.NAME_ATTR);
	}

	/**
	 * An account with the right to create a file cannot set the attributes that the application
	 * writes alone, so it cannot create a file for another account or with an upload address.
	 */
	public void testRightToCreateFileDoesNotCoverLockedAttributes() {
		Person creator = TestPerson.createPerson("chat-policy-creator");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			BoundedRole.assignRole(BoundHelper.getInstance().getDefaultObject(), creator,
				BoundedRole.getRoleByName(FILE_CREATOR_ROLE));
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();

		assertInitialLocked(creator, AgentFile.OWNER_ATTR, ReadFilter.idOf(creator));
		assertInitialLocked(creator, AgentFile.UPLOAD_SECRET_HASH_ATTR, "0123456789abcdef");

		ToolResult created = createFile(creator, Map.of(AgentFile.NAME_ATTR, "created.txt"));
		assertFalse(created.text(), created.failed());

		ToolResult withoutRight = createFile(stranger, Map.of(AgentFile.NAME_ATTR, "created.txt"));
		assertTrue(withoutRight.text(), withoutRight.failed());
	}

	private static void assertInitialLocked(Person creator, String attribute, Object value) {
		int before = files();
		ToolResult refused = createFile(creator, Map.of(AgentFile.NAME_ATTR, "locked.txt", attribute, value));
		assertTrue(refused.text(), refused.failed());
		assertTrue(refused.text(), refused.text().contains("'" + attribute + "'"));
		assertTrue(refused.text(), refused.text().contains("Permission denied"));
		assertEquals("Nothing is created.", before, files());
	}

	private static int files() {
		return MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getAgentFileType(), AgentFile.class).size();
	}

	private static ToolResult createFile(Person account, Map<String, Object> values) {
		return callAs(account, context -> new ObjectEditTool()
			.createObject(TLModelUtil.qualifiedName(TlAiExecutionFactory.getAgentFileType()), values, null, null, context));
	}

	/**
	 * An agent stores a file of its own account in an attribute, the file of another account is
	 * refused like one that does not exist.
	 */
	public void testFileOfAnotherAccountIsNoAttributeValue() {
		AgentFile target;
		AgentFile own;
		AgentFile foreign;
		AgentFile deleted;
		BinaryData content = BinaryDataFactory.createBinaryData("Hello".getBytes(StandardCharsets.UTF_8),
			"text/plain", "content.txt");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			target = AgentFile.create(owner, "target.txt", null, null);
			own = AgentFile.create(owner, "own.txt", content, null);
			foreign = AgentFile.create(stranger, "foreign.txt", content, null);
			deleted = AgentFile.create(owner, "deleted.txt", content, null);
			tx.commit();
		}
		String foreignId = ReadFilter.idOf(foreign);
		String unknownId = ReadFilter.idOf(deleted);
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			deleted.tDelete();
			tx.commit();
		}

		ToolResult refused = updateAsOwner(target, Map.of(AgentFile.FILE_ATTR, foreignId));
		ToolResult unknown = updateAsOwner(target, Map.of(AgentFile.FILE_ATTR, unknownId));
		assertTrue(refused.text(), refused.failed());
		assertTrue(unknown.text(), unknown.failed());
		assertEquals(unknown.text().replace(unknownId, "ID"), refused.text().replace(foreignId, "ID"));
		assertNull(target.getFile());

		ToolResult changed = updateAsOwner(target, Map.of(AgentFile.FILE_ATTR, ReadFilter.idOf(own)));
		assertFalse(changed.text(), changed.failed());
		assertEquals("content.txt", target.getFile().getName());
	}

	private static void assertOwnerLocked(TLObject object, String ownerAttribute, String textAttribute) {
		ToolResult handedOver = updateAsOwner(object, Map.of(ownerAttribute, ReadFilter.idOf(stranger)));
		assertTrue(handedOver.text(), handedOver.failed());
		assertTrue(handedOver.text(), handedOver.text().contains("may not change '" + ownerAttribute + "'"));
		assertEquals(owner, object.tValueByName(ownerAttribute));

		ToolResult changed = updateAsOwner(object, Map.of(textAttribute, "changed"));
		assertFalse(changed.text(), changed.failed());
		assertEquals("changed", object.tValueByName(textAttribute));
	}

	private static ToolResult updateAsOwner(TLObject object, Map<String, Object> values) {
		return callAs(owner, context -> new ObjectEditTool().updateObject(ReadFilter.idOf(object), values, context));
	}

	private static ToolResult callAs(Person account, Function<ToolContext, ToolResult> call) {
		ToolContext context = new ToolContext(TopLogicSecurityContext.forRun(account, false),
			ApprovalCallback.AUTO_APPROVE, TransactionScope.NOOP);
		return TLContextManager.<ToolResult, RuntimeException, RuntimeException> inPersonContext(account, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				ToolResult result = call.apply(context);
				tx.commit();
				return result;
			}
		});
	}

	private static ModelSecurity rights(Person account) {
		return new ModelAccessRightsSecurity(account);
	}

	/** Evaluates the given TL-Script for the given account, with the security checks on. */
	private static Object evalAs(Person account, String script, Object... args) {
		return TLContextManager.<Object, RuntimeException, RuntimeException> inPersonContext(account,
			() -> TLScriptExecutor.compile(script).executeWith(Args.some(args)));
	}

	private static List<Object> asList(Object value) {
		return new ArrayList<>((Collection<?>) value);
	}

	private static Set<Object> asSet(Object value) {
		if (value == null) {
			return Set.of();
		}
		if (value instanceof Collection<?> collection) {
			return new HashSet<>(collection);
		}
		return Set.of(value);
	}

	/**
	 * Creates the test suite with the services the policy is made of: the model, the access manager
	 * that derives the roles, the rights service that grants them, and the store of the
	 * conversations.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatSessionAccessPolicy.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LockService.Module.INSTANCE,
				ScreenshotService.Module.INSTANCE,
				PageArchive.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
