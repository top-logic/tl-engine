/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.EnumSet;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.util.model.ModelService;

/**
 * That {@link ConversationRuntimes#deleted(String)} lets go of a conversation that was deleted.
 *
 * <p>
 * The runtime holds the conversation in memory - its messages, its conversation memory, its task
 * store, the unsent text. Deleting the chat (a row command, another tab, the REST endpoint) must not
 * leave it behind, or the next control showing the id would write into a session that no longer
 * exists. {@link ConversationRuntimes#onSessionDeleted(Person, String)} calls it when the store
 * reports a deletion.
 * </p>
 */
public class TestForgetDeletedSession extends BasicTestCase {

	/** Made once: no test here changes the account. */
	private static Person owner;

	private static final String EFFORT = "high";

	private TLObject _open;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("forget-session-owner");
		}
	}

	/** The runtime of the deleted chat goes, with what it held. */
	public void testTheDeletedChatIsLetGoOf() throws Exception {
		TLObject session = ChatHistoryService.createSession("Offener Chat", owner);
		HistoryUtils.updateSessionRevision();
		String id = idOf(session);
		ConversationRuntime runtime = ConversationRuntimes.of(id);
		runtime.setDraft(owner, "Halb geschrieben", null);

		ConversationRuntimes.deleted(id);

		assertNull("Nothing may still be held.", ConversationRuntimes.find(id));
		assertEquals("A runtime asked for again starts empty.", "", ConversationRuntimes.of(id).draft(owner));
	}

	/** A chat nobody used, and a nonsense id, change nothing. */
	public void testAnUnheldSessionIsANoOp() throws Exception {
		ConversationRuntimes.deleted("999999999");
		ConversationRuntimes.deleted("");
		ConversationRuntimes.deleted(null);
	}

	/** Deleting some other chat leaves the runtime of this one. */
	public void testAnotherChatDoesNotDropThisOne() throws Exception {
		TLObject open = ChatHistoryService.createSession("Bleibt offen", owner);
		TLObject other = ChatHistoryService.createSession("Wird gelöscht", owner);
		HistoryUtils.updateSessionRevision();
		ConversationRuntime runtime = ConversationRuntimes.of(idOf(open));

		ConversationRuntimes.deleted(idOf(other));

		assertSame("The open chat keeps its runtime.", runtime, ConversationRuntimes.find(idOf(open)));
	}

	/** A window that is left after its chat was deleted, e.g. in another one, stores nothing and reports nothing. */
	public void testTheSettingsOfTheDeletedChatAreDropped() throws Exception {
		ConversationRuntime runtime = openChatWithSettings();
		TLObject session = _open;
		ChatHistoryService.deleteSession(session);
		HistoryUtils.updateSessionRevision();
		assertFalse(session.tValid());

		assertPersistsSilently(runtime);
	}

	/** The same while the interaction of the window still sees the chat. */
	public void testTheSettingsOfAChatDeletedMeanwhileAreDropped() throws Exception {
		ConversationRuntime runtime = openChatWithSettings();
		TLObject session = _open;
		ChatHistoryService.deleteSession(session);
		assertTrue("Precondition: the deletion is not visible yet.", session.tValid());

		assertPersistsSilently(runtime);
	}

	/** The counter check: the settings of an existing chat are stored. */
	public void testTheSettingsOfAnExistingChatAreStored() throws Exception {
		ConversationRuntime runtime = openChatWithSettings();

		assertPersistsSilently(runtime);
		HistoryUtils.updateSessionRevision();

		assertEquals(EFFORT, ((AgentSession) _open).getLastEffort());
	}

	/** Opens a new chat as a window does, and changes a setting that is not stored yet. */
	private ConversationRuntime openChatWithSettings() {
		_open = ChatHistoryService.createSession("Offener Chat", owner);
		HistoryUtils.updateSessionRevision();
		ConversationRuntime runtime = ConversationRuntimes.of(idOf(_open));
		runtime.chatState(owner).setEffort(EFFORT);
		return runtime;
	}

	private static void assertPersistsSilently(ConversationRuntime runtime) {
		assertNotNull("Precondition: there are settings to store.", runtime.loadedChatState());
		CollectingLogListener log =
			new CollectingLogListener(EnumSet.of(Level.WARN, Level.ERROR, Level.FATAL), true);
		try {
			runtime.persistSettings(owner);
		} finally {
			log.deactivate();
		}
		assertEquals(List.of(), log.getLogEntries().stream().map(LogEntry::getMessage).toList());
	}

	private static String idOf(TLObject session) {
		return session.tHandle().getObjectName().toExternalForm();
	}

	/** Creates the test suite: KB + PersonManager (for a real owner) around the store. */
	public static Test suite() {
		Test test = new TestSuite(TestForgetDeletedSession.class);
		test = ServiceTestSetup.createSetup(test,
			ModelService.Module.INSTANCE,
			AgentExecutionStore.Module.INSTANCE,
			ConversationRuntimes.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}
}
