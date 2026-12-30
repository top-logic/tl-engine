/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.messages.AttachmentUploadReply;
import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedBackend;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.citation.PageArchive;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.screenshots.ScreenshotService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.util.model.ModelService;

/**
 * A chat of an account, about a subject a {@link ScriptedBackend} can answer, into which a test sends
 * messages with files the way the browser does; the model is a {@link ScriptedModel}.
 */
public abstract class AbstractChatFilesTest extends SecurityCheckedTestCase {

	/** The agent whose only tool is {@link FileReadingTool}. */
	protected static final String AGENT = "TestFileReader";

	/** The role of the test configuration that may read a conversation but not write it. */
	protected static final String READER_ROLE = "TestChatReader";

	/** The content of an image, as far as its type is recognized by it. */
	protected static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };

	/** The content of a PDF document, as far as its type is recognized by it. */
	protected static final byte[] PDF = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);

	/** The content of a table no model reads. */
	protected static final byte[] CSV = "a;b\n1;2".getBytes(StandardCharsets.US_ASCII);

	private static final String CSV_TYPE = "text/csv";

	private static final long TIMEOUT_MILLIS = 60_000;

	/** The owner of the chat. */
	protected Person _anna;

	/** The chat {@link #_conversation} shows. */
	protected AgentSession _chat;

	/** The window of the chat. */
	protected ChatCommandDriver _driver;

	/** The conversation showing {@link #_chat}. */
	protected ChatCommandDriver.Conversation _conversation;

	/** The messages of every request the model received, in order. */
	protected final List<List<Message>> _requests = new CopyOnWriteArrayList<>();

	private final List<Person> _accounts = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_anna = account("anna");
		_chat = newChat(_anna);
		_driver = new ChatCommandDriver("filesWindow");
		_conversation = _driver.conversation(_anna);
		_driver.open(_conversation, _chat);
		answerWithText();
	}

	@Override
	protected void tearDown() throws Exception {
		awaitIdle();
		ScriptedBackend.reset();
		_conversation.cleanupTree();
		_driver.close();
		// Waits until what the runs consumed is recorded, which refers to the accounts.
		AgentExecutionStore.getInstance().usageLedger().spentSince(_anna, null);
		HistoryUtils.updateSessionRevision();
		for (Person account : _accounts) {
			ThreadContext.inSystemContext(AbstractChatFilesTest.class,
				() -> TestPerson.deletePersonAndUser(account));
		}
		super.tearDown();
	}

	/** An account of the running test. */
	protected Person account(String name) {
		Person result = TestPerson.createPerson(name + "-" + System.nanoTime());
		_accounts.add(result);
		return result;
	}

	/** A chat of the given account, about a subject of its own. */
	protected AgentSession newChat(Person owner) {
		TLObject subject = ChatHistoryService.createSession("Subject " + getName(), owner);
		TLObject chat = ChatHistoryService.createSession("Chat " + getName(), owner, ApprovalMode.MANUAL, subject);
		HistoryUtils.updateSessionRevision();
		return (AgentSession) chat;
	}

	/** Lets the model answer every request with a text, and records the requests. */
	protected void answerWithText() {
		ScriptedModel.install((request, turn) -> {
			_requests.add(request.messages());
			return List.<ContentPart> of(new TextContent("Answer " + _requests.size()));
		});
	}

	/** What the given account gets in a window of its own. */
	protected static BinaryData readAs(Person account, String key) throws Exception {
		ChatCommandDriver window = ChatCommandDriver.ownWindow("window-" + System.nanoTime());
		ChatCommandDriver.Conversation conversation = window.conversation(account);
		try {
			return window.data(conversation, key);
		} finally {
			conversation.cleanupTree();
			window.close();
		}
	}

	/** The identifier of the given chat. */
	protected static String id(TLObject chat) {
		return chat.tHandle().getObjectName().toExternalForm();
	}

	/** The runtime of {@link #_chat}. */
	protected ConversationRuntime runtime() {
		return ConversationRuntimes.of(id(_chat));
	}

	/** The turns of the live conversation. */
	protected List<Turn> turns() {
		return runtime().chatState(_anna).log().turns();
	}

	/** The files of the message with the given index. */
	protected List<Part.FilePart> filesOf(int turn) {
		return filesOf(turns().get(turn));
	}

	/** The files of the message of the given turn. */
	protected static List<Part.FilePart> filesOf(Turn turn) {
		return turn.userParts().stream()
			.filter(Part.FilePart.class::isInstance).map(Part.FilePart.class::cast).toList();
	}

	/** Attaches a file to the message being written in {@link #_chat}. */
	protected void attach(String name, String type, byte[] content) {
		Map<String, Object> reply = _driver.upload(_conversation, id(_chat), name, type, content);
		assertEquals("Nothing was refused: " + reply, List.of(), reply.get(AttachmentUploadReply.REASON__PROP));
	}

	/** Attaches a file no model reads. */
	protected void attachCsv(String name) {
		attach(name, CSV_TYPE, CSV);
	}

	/** Names of the files that wait for the message being written in {@link #_chat}. */
	protected List<String> attached() {
		return runtime().attachments(_anna).entries().stream()
			.map(entry -> entry.attachment().getFileName()).toList();
	}

	/** Runs a command on {@link #_chat}. */
	protected Map<String, Object> command(String command, Map<String, Object> arguments) {
		Map<String, Object> all = new HashMap<>(arguments);
		all.put(ChatControl.ARG_SESSION_ID, id(_chat));
		all.put(ChatControl.ARG_AGENT, AGENT);
		return _driver.command(_conversation, command, all);
	}

	/** Runs a command that starts a run, and waits for the run to end. */
	protected Map<String, Object> run(String command, Map<String, Object> arguments) throws Exception {
		Map<String, Object> reply = command(command, arguments);
		assertStatus(ChatControl.STATUS_PROCESSING, reply);
		awaitIdle();
		HistoryUtils.updateSessionRevision();
		return reply;
	}

	/** Sends a message with the attached files, and waits for its run to end. */
	protected void send(String text) throws Exception {
		run(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, text));
	}

	/** Checks the status a command answered. */
	protected static void assertStatus(String expected, Map<String, Object> reply) {
		assertEquals(reply.toString(), expected, reply.get(ChatSendReply.STATUS__PROP));
	}

	/** Waits until no run of {@link #_chat} is in flight. */
	protected void awaitIdle() throws InterruptedException {
		awaitIdle(runtime());
	}

	/** Waits until no run of the given conversation is in flight. */
	protected static void awaitIdle(ConversationRuntime runtime) throws InterruptedException {
		long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (runtime.isBusy()) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	/** Forgets the live conversation, as a restart of the application does. */
	protected void reload() {
		ConversationRuntimes.deleted(id(_chat));
		HistoryUtils.updateSessionRevision();
	}

	/** Names of the stored files of {@link #_chat}. */
	protected List<String> stored() {
		HistoryUtils.updateSessionRevision();
		return _chat.getFiles().stream().map(AgentFile::getName).toList();
	}

	/** Identifiers of the stored files of {@link #_chat}. */
	protected List<String> storedIds() {
		HistoryUtils.updateSessionRevision();
		return _chat.getFiles().stream().map(file -> ReadFilter.idOf(file)).toList();
	}

	/** How many files are stored at all. */
	protected static int allFiles() {
		HistoryUtils.updateSessionRevision();
		return MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getAgentFileType(), AgentFile.class).size();
	}

	/** The content of the user's messages in the last request, in their order. */
	protected List<List<ContentPart>> lastRequest() {
		return _requests.get(_requests.size() - 1).stream()
			.filter(UserMessage.class::isInstance).map(message -> ((UserMessage) message).content()).toList();
	}

	/**
	 * The suite of the given test, on the services a chat request and its run pass through.
	 *
	 * @param further
	 *        Services the test needs in addition.
	 */
	protected static Test suite(Class<? extends AbstractChatFilesTest> test, BasicRuntimeModule<?>... further) {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.createSetup(new TestSuite(test), further),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ScreenshotService.Module.INSTANCE,
				PageArchive.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE,
				ConversationBackendService.Module.INSTANCE,
				ChatWindowService.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
