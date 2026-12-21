/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;


import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;


import com.top_logic.ai.chat.api.ChatTranscripts;
import com.top_logic.ai.chat.api.DtoMapper;
import com.top_logic.ai.chat.api.messages.AttachmentDto;
import com.top_logic.ai.chat.api.messages.AttachmentPolicyDto;
import com.top_logic.ai.chat.api.messages.AttachmentUploadReply;
import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse;
import com.top_logic.ai.chat.api.messages.ConversationFeaturesDto;
import com.top_logic.ai.chat.api.messages.SessionOpenReply;
import com.top_logic.ai.chat.backend.AttachmentPolicy;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.backend.I18NConstants;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedBackend;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.chat.view.ChatCommandDriver;
import com.top_logic.ai.chat.view.ChatControl;
import com.top_logic.ai.chat.view.ChatConversationControl;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.util.Resources;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * A conversation answered by a {@link ConversationBackend} is served by what the backend supports,
 * not by what the agent policy says about the account's own agents.
 *
 * <p>
 * The commands of the chat controls are run as the browser sends them ({@link ChatCommandDriver}).
 * The backend is the test resolver {@link ScriptedBackend}, claiming the conversations about one
 * subject per test.
 * </p>
 */
public class TestChatBackendFeatures extends BasicTestCase {

	/**
	 * An agent the policy refuses as a conversation partner whatever the account's roles say: naming
	 * it is refused in a conversation of the framework's own agent.
	 */
	private static final String INFRASTRUCTURE_AGENT = "TL_PromptImprover";

	private static final String ANSWER = "Answered from outside.";

	private static final long TIMEOUT_MILLIS = 60_000;

	private static final String SUBJECT = "chatSubject";

	private static final byte[] CONTENT = { 1, 2, 3, 4 };

	private static final AttachmentPolicy CSV_AND_ZIP = new AttachmentPolicy("text/csv, *.zip", 2, 1024, 2048);

	private static Person anna;

	private ChatCommandDriver _driver;

	private ChatCommandDriver.Conversation _conversation;

	private TaskProgressTracker _window;

	private TLObject _subject;

	private AgentSession _chat;

	private final List<BackendTurn> _turns = new CopyOnWriteArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-with-a-backend");
		}
		_subject = ChatHistoryService.createSession("What the backend works on " + getName(), anna);
		_chat = (AgentSession) ChatHistoryService.createSession("Backend " + getName(), anna, ApprovalMode.MANUAL,
			_subject);
		HistoryUtils.updateSessionRevision();
		_driver = new ChatCommandDriver("backendWindow", "backend-" + getName());
		_conversation = _driver.conversation(anna);
		_window = ChatCommandDriver.tracker(_conversation);
	}

	@Override
	protected void tearDown() throws Exception {
		awaitIdle();
		ScriptedBackend.reset();
		_conversation.cleanupTree();
		_driver.close();
		super.tearDown();
	}

	/** Precondition: what the policy refusal below relies on reached the application. */
	public void testFixture() {
		assertTrue(AiToolAccessService.Module.INSTANCE.isActive());
		assertTrue(ConversationBackendService.Module.INSTANCE.isActive());
	}

	/**
	 * A send naming an agent the policy refuses goes through in a backend's conversation, and the
	 * backend answers it: no agent of this application runs there.
	 */
	public void testSendIsNotAskedAboutTheAccountsAgents() throws Exception {
		claim(BackendFeatures.NONE);

		Map<String, Object> reply = command(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Hallo",
			ChatControl.ARG_SESSION_ID, id(), ChatControl.ARG_AGENT, INFRASTRUCTURE_AGENT));

		assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, reply.get(ChatSendReply.STATUS__PROP));
		ConversationFeaturesDto features = (ConversationFeaturesDto) reply.get(ChatSendReply.FEATURES__PROP);
		assertFalse("The send tells the client what the conversation supports: " + reply, features.isRegenerate());

		awaitIdle();
		HistoryUtils.updateSessionRevision();
		String transcript = ChatHistoryService.loadConversationJson(_chat);
		assertNotNull(transcript);
		assertTrue(transcript, transcript.contains(ANSWER));
	}

	/** The same send in a conversation of the framework's own agent is refused, as before. */
	public void testInternalConversationIsStillAskedAboutTheAccountsAgents() throws Exception {
		Map<String, Object> reply = command(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Hallo",
			ChatControl.ARG_SESSION_ID, id(), ChatControl.ARG_AGENT, INFRASTRUCTURE_AGENT));

		assertEquals(reply.toString(), ChatControl.STATUS_FORBIDDEN, reply.get(ChatSendReply.STATUS__PROP));
	}

	/** A backend that cannot answer again is refused a regenerate, with the reason. */
	public void testRegenerateIsRefused() throws Exception {
		claim(BackendFeatures.NONE);

		Map<String, Object> reply = command(ChatControl.CMD_REGENERATE, Map.of(ChatControl.ARG_SESSION_ID, id()));

		assertRefused(reply, I18NConstants.REGENERATE_NOT_SUPPORTED);
	}

	/**
	 * A backend that can answer again is not refused a regenerate for an agent the policy refuses.
	 */
	public void testSupportedRegenerateIsNotAskedAboutTheAccountsAgents() throws Exception {
		claim(new BackendFeatures(true, false, false, false, false, false, AttachmentPolicy.NONE, false));

		Map<String, Object> reply = command(ChatControl.CMD_REGENERATE,
			Map.of(ChatControl.ARG_SESSION_ID, id(), ChatControl.ARG_AGENT, INFRASTRUCTURE_AGENT));

		// The chat has no turn to answer again, which is how this request gets that far and starts
		// nothing: what is asserted is that it was not refused.
		assertEquals(reply.toString(), ChatControl.STATUS_ERROR, reply.get(ChatSendReply.STATUS__PROP));
	}

	/** A backend that cannot drop turns is refused an edit. */
	public void testEditIsRefused() throws Exception {
		claim(BackendFeatures.NONE);

		Map<String, Object> reply = command(ChatControl.CMD_EDIT_SEND, Map.of(ChatControl.ARG_TEXT, "Anders",
			ChatControl.ARG_SESSION_ID, id(), ChatControl.ARG_FROM_TURN, Integer.valueOf(0)));

		assertRefused(reply, I18NConstants.EDIT_NOT_SUPPORTED);
	}

	/**
	 * A backend that accepts no files is refused a file on upload, and a message with one attached
	 * before it answered the chat.
	 */
	public void testAttachmentIsRefused() throws Exception {
		assertAccepted(upload(id(), "dot.png"));
		claim(BackendFeatures.NONE);

		assertEquals(Map.of(AttachmentUploadReply.REASON__PROP,
			List.of(Resources.getInstance().getString(I18NConstants.ATTACHMENTS_NOT_SUPPORTED))),
			upload(id(), "noch-eins.png"));

		Map<String, Object> reply = command(ChatControl.CMD_SEND,
			Map.of(ChatControl.ARG_TEXT, "Sieh dir das an", ChatControl.ARG_SESSION_ID, id()));

		assertRefused(reply, I18NConstants.ATTACHMENTS_NOT_SUPPORTED);
		assertEquals("A refused send leaves the file with the message.", 1,
			ChatCommandDriver.attachments(_conversation, id()).entries().size());
	}

	/**
	 * A backend taking CSV and ZIP files is sent both; a file of another type is refused on upload,
	 * naming the types it takes.
	 */
	public void testBackendTakesTheFilesOfItsPolicy() throws Exception {
		claim(new BackendFeatures(false, false, false, false, false, false, CSV_AND_ZIP, false));

		assertAccepted(upload(id(), "daten.csv"));
		assertAccepted(upload(id(), "archiv.zip"));
		assertNotOfTypes(CSV_AND_ZIP, "bild.png", upload(id(), "bild.png"));

		Map<String, Object> reply = command(ChatControl.CMD_SEND,
			Map.of(ChatControl.ARG_TEXT, "Hier die Daten", ChatControl.ARG_SESSION_ID, id()));

		assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, reply.get(ChatSendReply.STATUS__PROP));
		awaitIdle();
		assertEquals(1, _turns.size());
		assertEquals(List.of("daten.csv", "archiv.zip"),
			_turns.get(0).attachments().stream().map(AttachmentDto::getFileName).toList());
		assertEquals(List.of(), ChatCommandDriver.attachments(_conversation, id()).entries());
	}

	/**
	 * A file attached while the framework's own agent was to answer is checked again when the message
	 * goes to a chat a backend answers, and the send is refused, naming the file.
	 */
	public void testSendChecksThePolicyOfTheAnsweringChat() throws Exception {
		assertAccepted(upload(id(), "bild.png"));
		claim(new BackendFeatures(false, false, false, false, false, false, CSV_AND_ZIP, false));

		Map<String, Object> reply = command(ChatControl.CMD_SEND,
			Map.of(ChatControl.ARG_TEXT, "Sieh dir das an", ChatControl.ARG_SESSION_ID, id()));

		assertRefused(reply, com.top_logic.ai.chat.view.I18NConstants.ERROR_ATTACHMENT_TYPE__FILE_TYPES
			.fill("bild.png", CSV_AND_ZIP.typesLabel()));
		assertEquals("A refused send leaves the file with the message.", 1,
			ChatCommandDriver.attachments(_conversation, id()).entries().size());
		assertEquals(List.of(), _turns);
	}

	/**
	 * An upload is checked against the policy of the chat it names, whichever chat the conversation
	 * shows: the backend's for the backend's chat, the configured one of the framework's own agent
	 * for a chat of that agent.
	 */
	public void testUploadIsCheckedAgainstThePolicyOfTheChatItNames() throws Exception {
		String internal = idOf(ChatHistoryService.createSession("Internal " + getName(), anna));
		HistoryUtils.updateSessionRevision();
		claim(new BackendFeatures(false, false, false, false, false, false, CSV_AND_ZIP, false));

		select(internal);
		assertAccepted(upload(id(), "daten.csv"));
		assertNotOfTypes(CSV_AND_ZIP, "bild.png", upload(id(), "bild.png"));

		select(id());
		assertAccepted(upload(internal, "bild.png"));
		assertNotOfTypes(AttachmentPolicy.MODEL_READABLE, "daten.csv", upload(internal, "daten.csv"));

		assertEquals(List.of("daten.csv"), fileNames(_conversation, id()));
		assertEquals(List.of("bild.png"), fileNames(_conversation, internal));
	}

	/**
	 * An upload to the chat not created yet is checked against the policy of the backend that
	 * answers a conversation about the element's subject, the one the first send creates.
	 */
	public void testUploadToANewChatIsCheckedAgainstTheSubjectsBackend() throws Exception {
		claim(new BackendFeatures(false, false, false, false, false, false, CSV_AND_ZIP, false));
		ChatCommandDriver.Conversation about = conversationAboutTheSubject();
		try {
			assertAccepted(_driver.upload(about, "daten.csv", "text/csv", CONTENT));
			assertNotOfTypes(CSV_AND_ZIP, "bild.png", _driver.upload(about, "bild.png", "image/png", CONTENT));
			assertEquals(List.of("daten.csv"), fileNames(about, null));
		} finally {
			about.cleanupTree();
		}

		// Without a subject, the framework's own agent answers the chat not created yet.
		assertAccepted(upload(null, "bild.png"));
		assertNotOfTypes(AttachmentPolicy.MODEL_READABLE, "daten.csv", upload(null, "daten.csv"));
	}

	/**
	 * What an empty chat offers states the attachment policy of the backend that answers a
	 * conversation about the subject, and the configured one of the framework's own agent without a
	 * subject.
	 */
	public void testSubjectFeaturesCarryThePolicyOfTheSubjectsAnswerer() throws Exception {
		claim(new BackendFeatures(false, false, false, false, false, false, CSV_AND_ZIP, false));
		ChatCommandDriver.Conversation about = conversationAboutTheSubject();
		try {
			AttachmentPolicyDto policy = subjectFeatures(about).getAttachments();
			assertEquals(List.of("text/csv", "*.zip"), policy.getTypes());
			assertEquals(CSV_AND_ZIP.maxFileSize(), policy.getMaxFileSize());
		} finally {
			about.cleanupTree();
		}

		AttachmentPolicyDto internal = subjectFeatures(_conversation).getAttachments();
		assertEquals(AttachmentPolicy.MODEL_READABLE.types(), internal.getTypes());
		assertEquals(AttachmentPolicy.MODEL_READABLE_MAX_FILE_SIZE, internal.getMaxFileSize());
	}

	/** The features of a backend's conversation carry the backend's attachment policy. */
	public void testFeaturesCarryTheBackendsAttachmentPolicy() {
		ConversationBackend backend = backend(new BackendFeatures(false, false, false, false, false, false, CSV_AND_ZIP, false));

		AttachmentPolicyDto policy = ChatTranscripts.featuresDto(backend).getAttachments();

		assertEquals("text/csv,.zip", policy.getAccept());
		assertEquals(List.of("text/csv", "*.zip"), policy.getTypes());
		assertEquals(List.of("CSV", "ZIP"), policy.getTypeNames());
		assertEquals(CSV_AND_ZIP.maxFiles(), policy.getMaxFiles());
		assertEquals(CSV_AND_ZIP.maxFileSize(), policy.getMaxFileSize());
		assertEquals(CSV_AND_ZIP.maxMessageSize(), policy.getMaxMessageSize());
	}

	/** A backend that takes no files states no file at all. */
	public void testFeaturesOfABackendWithoutAttachments() {
		AttachmentPolicyDto policy = ChatTranscripts.featuresDto(backend(BackendFeatures.NONE)).getAttachments();

		assertEquals(0, policy.getMaxFiles());
		assertEquals(List.of(), policy.getTypes());
	}

	/** The features of a conversation of the framework's own agent carry the configured policy. */
	public void testFeaturesOfTheOwnAgentCarryTheInternalPolicy() {
		AttachmentPolicyDto policy = ChatTranscripts.featuresDto((ConversationBackend) null).getAttachments();

		assertEquals(AttachmentPolicy.MODEL_READABLE.types(), policy.getTypes());
		assertEquals("image/png,image/jpeg,image/gif,image/webp,application/pdf", policy.getAccept());
		assertEquals(AttachmentPolicy.MODEL_READABLE_MAX_FILES, policy.getMaxFiles());
		assertEquals(AttachmentPolicy.MODEL_READABLE_MAX_FILE_SIZE, policy.getMaxFileSize());
		assertEquals(AttachmentPolicy.MODEL_READABLE_MAX_MESSAGE_SIZE, policy.getMaxMessageSize());
	}

	/** Loading a backend's conversation tells the client what it supports. */
	public void testSessionDetailCarriesTheBackendsFeatures() throws Exception {
		claim(BackendFeatures.NONE);

		String body = detail();

		assertTrue(body, body.contains("\"features\":{"));
		assertTrue(body, body.contains("\"regenerate\":false"));
		assertTrue(body, body.contains("\"editMessages\":false"));
		assertTrue(body, body.contains("\"maxFiles\":0"));
		assertTrue(body, body.contains("\"approvals\":false"));
		assertFalse(body, body.contains("\":true"));
	}

	/** Loading a conversation of the framework's own agent tells the client: everything. */
	public void testSessionDetailOfAnInternalConversationSupportsEverything() throws Exception {
		String body = detail();

		assertTrue(body, body.contains("\"features\":{"));
		assertTrue(body, body.contains("\"regenerate\":true"));
		assertTrue(body, body.contains("\"agentPicker\":true"));
		assertTrue(body, body.contains("\"approvals\":true"));
		assertFalse(body, body.contains("\":false"));
	}

	/**
	 * Lets a backend with the given features answer the conversations about the test's subject, and
	 * name these features for a conversation about an object of the subject's type.
	 */
	private void claim(BackendFeatures features) {
		ConversationBackend backend = backend(features);
		TLObject claimed = _subject;
		ScriptedBackend.install(subject -> subject.equals(claimed) ? backend : null,
			type -> type.equals(claimed.tType()) ? features : null);
	}

	private ConversationBackend backend(BackendFeatures features) {
		return new ConversationBackend() {
			@Override
			public String agentName() {
				return "test-backend";
			}

			@Override
			public BackendFeatures features() {
				return features;
			}

			@Override
			public String send(BackendTurn turn, AgentEventListener sink, CancellationToken cancel) {
				_turns.add(turn);
				String runId = "backend-" + System.nanoTime();
				TokenUsage usage = new TokenUsage(10, 5, 0, 0, 0);
				sink.onEvent(new AgentEvent.RunStarted(runId, 0, Instant.now(), null));
				sink.onEvent(new AgentEvent.TurnStarted(runId, 1, Instant.now()));
				sink.onEvent(new AgentEvent.TextDelta(runId, 1, Instant.now(), ANSWER));
				sink.onEvent(new AgentEvent.TurnCompleted(runId, 1, Instant.now(), usage, List.of()));
				sink.onEvent(new AgentEvent.RunCompleted(runId, 1, Instant.now(), StopReason.COMPLETE, usage,
					new Money(0.001, Money.USD)));
				return ANSWER;
			}
		};
	}

	private static void assertRefused(Map<String, Object> reply, ResKey reason) {
		assertEquals(reply.toString(), ChatControl.STATUS_FORBIDDEN, reply.get(ChatSendReply.STATUS__PROP));
		assertEquals("The client shows the reason: " + reply, Resources.getInstance().getString(reason),
			reply.get(ChatSendReply.REASON__PROP));
	}

	/** Waits until no run of the test's chat is in flight, so that none outlives its test. */
	private void awaitIdle() throws InterruptedException {
		long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (_window.hasActiveProcessingStateFor(id())) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	/** A conversation of Anna's whose subject channel shows the test's subject. */
	private ChatCommandDriver.Conversation conversationAboutTheSubject() throws Exception {
		ViewChannel subject = new DefaultViewChannel(SUBJECT);
		subject.set(_subject);
		_driver.registerChannel(SUBJECT, subject);
		return _driver.conversation(anna, "subject='" + SUBJECT + "'", "");
	}

	private static ConversationFeaturesDto subjectFeatures(ChatCommandDriver.Conversation conversation) {
		return (ConversationFeaturesDto) conversation.state(ChatConversationControl.STATE_SUBJECT_FEATURES);
	}

	/** Uploads a file of the given name to the given chat, the one not created yet for <code>null</code>. */
	private Map<String, Object> upload(String sessionId, String fileName) {
		return _driver.upload(_conversation, sessionId, fileName, "application/octet-stream", CONTENT);
	}

	private static List<String> fileNames(ChatCommandDriver.Conversation conversation, String sessionId) {
		return ChatCommandDriver.attachments(conversation, sessionId).entries().stream()
			.map(entry -> entry.attachment().getFileName())
			.toList();
	}

	private static void assertAccepted(Map<String, Object> reply) {
		assertEquals(Map.of(AttachmentUploadReply.REASON__PROP, List.of()), reply);
	}

	private static void assertNotOfTypes(AttachmentPolicy policy, String fileName, Map<String, Object> reply) {
		assertEquals(Map.of(AttachmentUploadReply.REASON__PROP, List.of(Resources.getInstance().getString(
			com.top_logic.ai.chat.view.I18NConstants.ERROR_ATTACHMENT_TYPE__FILE_TYPES.fill(fileName,
				policy.typesLabel())))),
			reply);
	}

	/** Opens the given chat in the conversation, as a pick from the chat list does. */
	private void select(String sessionId) {
		Map<String, Object> reply = command(ChatControl.CMD_SELECT_SESSION, Map.of(ChatControl.ARG_SESSION_ID, sessionId));
		assertEquals(reply.toString(), Boolean.TRUE, reply.get(SessionOpenReply.OPENED__PROP));
	}

	private Map<String, Object> command(String name, Map<String, Object> arguments) {
		return _driver.command(_conversation, name, arguments);
	}

	/** The chat as Anna's window reads it when it opens it. */
	private String detail() throws Exception {
		ChatSessionDetailResponse detail = ChatTranscripts.sessionDetail(_window, anna, id());
		assertNotNull("Anna's chat must be found.", detail);
		return DtoMapper.toJson(detail);
	}

	private String id() {
		return idOf(_chat);
	}

	private static String idOf(TLObject session) {
		return session.tHandle().getObjectName().toExternalForm();
	}

	/** The suite, on the services a chat request and a backend's run pass through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatBackendFeatures.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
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
				ChatThreads.Module.INSTANCE));
	}
}
