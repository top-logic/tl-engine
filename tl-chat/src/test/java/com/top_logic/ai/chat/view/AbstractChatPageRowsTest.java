/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.MemoryKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.UserMemory;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.misc.DescendingConfigurationItemVisitor;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.list.DataListElement;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Evaluates the {@link DataListElement.Config#getRows() rows} of the lists of a shipped chat page
 * as different accounts.
 *
 * <p>
 * The expressions are read from the view the application displays, see {@link #viewPath()}, and
 * receive the values of the channels the list names as its
 * {@link DataListElement.Config#getInputs() inputs}.
 * </p>
 *
 * <p>
 * The rights hide the objects of others from an account without administrator rights, whatever an
 * expression asks for. That an expression itself asks for the objects of the account only shows with
 * the {@link #_administrator}, who may read the chats and memories of everybody.
 * </p>
 */
public abstract class AbstractChatPageRowsTest extends SecurityCheckedTestCase {

	/** The id of the list of chats. */
	protected static final String CHATS = "chats";

	/** An account without administrator rights. */
	protected Person _anna;

	/** Another account without administrator rights. */
	protected Person _bert;

	/** An account that may read the objects of all accounts. */
	protected Person _administrator;

	private final List<AgentSession> _sessions = new ArrayList<>();

	private final List<UserMemory> _memories = new ArrayList<>();

	/** The path of the tested view, as {@link ViewLoader#loadConfig(String)} takes it. */
	protected abstract String viewPath();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_anna = TestPerson.createPerson("chat-rows-anna");
		_bert = TestPerson.createPerson("chat-rows-bert");
		_administrator = TestPerson.createPerson("chat-rows-admin");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			_administrator.setAdmin(true);
			tx.commit();
		}
		assertFalse(_anna.isAdmin());
		assertFalse(_bert.isAdmin());
	}

	@Override
	protected void tearDown() throws Exception {
		_sessions.stream().filter(TLObject::tValid).forEach(store()::deleteSession);
		_memories.stream().filter(TLObject::tValid).forEach(store()::deleteMemory);
		HistoryUtils.updateSessionRevision();
		TestPerson.deletePersonAndUser(_anna);
		TestPerson.deletePersonAndUser(_bert);
		TestPerson.deletePersonAndUser(_administrator);
		super.tearDown();
	}

	/**
	 * Every account sees its own chats only, also the administrator, and no session of its own that
	 * is no chat.
	 */
	public void testOwnChatsOnly() throws Exception {
		AgentSession annasChat = chat(_anna);
		AgentSession annasOtherChat = chat(_anna);
		AgentSession bertsChat = chat(_bert);
		AgentSession administratorsChat = chat(_administrator);
		session(SessionKind.BACKGROUND, _anna);
		session(SessionKind.BACKGROUND, null);

		assertEquals(Set.of(annasChat, annasOtherChat), rows(_anna, CHATS, Map.of()));
		assertEquals(Set.of(bertsChat), rows(_bert, CHATS, Map.of()));
		assertEquals(Set.of(administratorsChat), rows(_administrator, CHATS, Map.of()));
	}

	/** Creates a chat of the given account. */
	protected final AgentSession chat(Person owner) {
		return session(SessionKind.CHAT, owner);
	}

	private AgentSession session(SessionKind kind, Person owner) {
		AgentSession session = store().createSession(kind, owner, "session " + _sessions.size());
		_sessions.add(session);
		HistoryUtils.updateSessionRevision();
		return session;
	}

	/** Creates a chat of the given account that is about the given object. */
	protected final AgentSession chatAbout(Person owner, TLObject subject) {
		AgentSession chat = chat(owner);
		assertTrue(store().setSubject(chat, subject));
		HistoryUtils.updateSessionRevision();
		return chat;
	}

	/** Creates a memory of the given account. */
	protected final UserMemory memory(Person owner) {
		UserMemory memory = store().createMemory(owner, MemoryKind.FACT, "memory " + _memories.size(), null);
		_memories.add(memory);
		HistoryUtils.updateSessionRevision();
		return memory;
	}

	/** Deletes the given memory. */
	protected final void delete(UserMemory memory) {
		store().deleteMemory(memory);
		HistoryUtils.updateSessionRevision();
		assertFalse(memory.tValid());
	}

	/**
	 * The rows the given account sees in a list of the view.
	 *
	 * @param account
	 *        The account the page is shown to.
	 * @param listId
	 *        The id of the {@code <data-list>}.
	 * @param channels
	 *        The values of the channels by their name; a channel without entry is empty.
	 */
	protected final Set<Object> rows(Person account, String listId, Map<String, ?> channels) throws Exception {
		DataListElement.Config list = list(listId);
		Object[] inputs = list.getInputs().stream().map(input -> channels.get(input.getChannelName())).toArray();
		QueryExecutor rows = QueryExecutor.compile(list.getRows());
		Collection<?> result = TLContextManager.<Collection<?>, RuntimeException, RuntimeException> inPersonContext(
			account, () -> (Collection<?>) rows.executeWith(Args.some(inputs)));
		Set<Object> distinct = new HashSet<>(result);
		assertEquals("No object is listed twice: " + result, distinct.size(), result.size());
		return distinct;
	}

	private DataListElement.Config list(String id) throws Exception {
		List<DataListElement.Config> found = new ArrayList<>();
		new DescendingConfigurationItemVisitor() {
			@Override
			protected void handleProperties(ConfigurationItem config) {
				if (config instanceof DataListElement.Config list && id.equals(list.getId())) {
					found.add(list);
				}
				super.handleProperties(config);
			}

			@Override
			protected void handlePlainProperty(ConfigurationItem config, PropertyDescriptor property) {
				// Holds no element.
			}

			void search(ConfigurationItem root) {
				handleProperties(root);
			}
		}.search(ViewLoader.loadConfig(viewPath()));
		assertEquals("Lists with the id '" + id + "' in " + viewPath(), 1, found.size());
		return found.get(0);
	}

	private static AgentExecutionStore store() {
		return AgentExecutionStore.getInstance();
	}

	/**
	 * The given test with the services the rows need: the model, the rights on its objects and the
	 * store of the chats and memories.
	 */
	protected static Test suite(Class<? extends TestCase> test) {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(test),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE));
	}

}
