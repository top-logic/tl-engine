/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedBackend;
import com.top_logic.ai.chat.view.ChatCommandDriver.Conversation;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.document.DocumentContent;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.DocumentKind;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * The first message of a new conversation, and the opening of another one, while a form with
 * unsaved input depends on a channel they write.
 */
public class TestChatSendVeto extends SecurityCheckedTestCase {

	private static final String INPUT = "chat";

	private static final String SUBJECT = "chatSubject";

	private static final String PRESENTED = "paneObject";

	private static final String SUBJECT_TYPE = "tl.ai.execution:UserMemory";

	private static final String MESSAGE = "Plan the trip";

	private static final long TIMEOUT_MILLIS = 60_000;

	/** A factory creating a subject that holds the message, with every mandatory value. */
	private static final String CREATE = "text -> attachments -> {"
		+ " subject = new(`" + SUBJECT_TYPE + "`);"
		+ " $subject.set(`" + SUBJECT_TYPE + "#text`, $text);"
		+ " $subject.set(`" + SUBJECT_TYPE + "#owner`, currentUser());"
		+ " $subject.set(`" + SUBJECT_TYPE + "#kind`, `tl.ai.execution:MemoryKind#FACT`);"
		+ " $subject.set(`" + SUBJECT_TYPE + "#createdAt`, now());"
		+ " $subject; }";

	private final List<BackendTurn> _turns = new CopyOnWriteArrayList<>();

	private final List<ConversationRuntime> _runtimes = new ArrayList<>();

	private VetoFixture _window;

	private ChatCommandDriver _driver;

	private Conversation _conversation;

	private ViewChannel _input;

	private ViewChannel _subject;

	/** The new conversation the page shows. */
	private TLObject _new;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_window = new VetoFixture();
		_window.form.executeDiscard();
		_driver = new ChatCommandDriver("sendVetoWindow");
		answerSubjectsOf();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_conversation != null) {
			awaitIdle();
			_conversation.cleanupTree();
		}
		ScriptedBackend.reset();
		_driver.close();
		super.tearDown();
	}

	/** A form depends on the conversation shown: asked before the chat is stored. */
	public void testSendAsksForTheConversation() throws Exception {
		assertAsks(_window.channel(INPUT, null), new DefaultViewChannel(SUBJECT));
	}

	/** A form depends on the subject the first message creates: asked before it is created. */
	public void testSendAsksForTheSubject() throws Exception {
		assertAsks(new DefaultViewChannel(INPUT), _window.channel(SUBJECT, null));
	}

	private void assertAsks(ViewChannel input, ViewChannel subject) throws Exception {
		open(input, subject);
		type(MESSAGE);
		long before = lastRevision();
		_window.form.edit();

		Map<String, Object> reply = send();
		assertEquals(ChatControl.STATUS_ASKED, reply.get(ChatSendReply.STATUS__PROP));
		assertNothingSent(before);
		_window.dialogs.cancel();
		assertNothingSent(before);

		send();
		_window.dialogs.discard();
		assertEquals(2, _window.dialogs.opened());
		assertTrue("The conversation is shown.", _input.get() instanceof AgentSession);
		assertEquals(((AgentSession) _input.get()).getSubject(), _subject.get());
		awaitIdle();
		assertEquals("Sent once.", 1, _turns.size());
		assertEquals("The composer is cleared.", "",
			ChatCommandDriver.runtime(_conversation).draft(_conversation.account()));
	}

	/** A conversation refused for good is not stored. */
	public void testRefusedConversation() throws Exception {
		open(_window.channel(INPUT, null), new DefaultViewChannel(SUBJECT));
		type(MESSAGE);
		long before = lastRevision();
		_window.refuseFinally = true;

		assertRefused();
		assertNothingSent(before);
	}

	/** The conversation is refused only at the write: chat and subject are deleted, the text is kept. */
	public void testConversationRefusedAtTheWrite() throws Exception {
		assertRefusedAtTheWrite(false);
	}

	/** The subject is refused only at the write: chat and subject are deleted, the text is kept. */
	public void testSubjectRefusedAtTheWrite() throws Exception {
		assertRefusedAtTheWrite(true);
	}

	private void assertRefusedAtTheWrite(boolean refuseSubject) throws Exception {
		ViewChannel input = new DefaultViewChannel(INPUT);
		ViewChannel subject = new DefaultViewChannel(SUBJECT);
		List<Object> refused = new ArrayList<>();
		open(input, subject);
		type(MESSAGE);
		(refuseSubject ? subject : input).addVetoListener(new ViewChannel.VetoListener() {
			@Override
			public List<StateHandler> checkVeto(ViewChannel sender, Object oldValue, Object newValue) {
				refused.add(newValue);
				throw new VetoFixture.Refused();
			}

			@Override
			public List<StateHandler> checkDirty(ViewChannel sender) {
				return List.of();
			}
		});

		assertRefused();
		assertSame(_new, _input.get());
		assertEquals(1, refused.size());
		assertNull(_subject.get());
		HistoryUtils.updateSessionRevision();
		assertFalse("Deleted again.", ((TLObject) refused.get(0)).tValid());
		assertEquals(MESSAGE, draft());
		assertEquals(List.of(), _turns);
	}

	/** Opening another conversation asks before the part of the shown one leaves its channel. */
	public void testOpeningAnotherConversationAsks() throws Exception {
		Person root = PersonManager.getManager().getRoot();
		TLObject own = ChatHistoryService.createSession("own", root);
		TLObject other = ChatHistoryService.createSession("other", root);
		HistoryUtils.updateSessionRevision();
		TLObject document;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			document = GeneratedDocument.create((AgentSession) own, "Notes", DocumentKind.markdownClassifier(),
				DocumentContent.text("# Notes"));
			tx.commit();
		}
		_input = new DefaultViewChannel(INPUT);
		_input.set(own);
		ViewChannel presented = _window.channel(PRESENTED, document);
		_driver.registerChannel(INPUT, _input);
		_driver.registerChannel(PRESENTED, presented);
		_conversation = _driver.conversation(root, "input='" + INPUT + "' present='" + PRESENTED + "'", "");
		_window.form.edit();

		try {
			_input.set(other);
			fail("The user is asked.");
		} catch (ChannelVetoException ex) {
			DirtyConfirmDialogControl.openDialog(_window.context, ex);
		}
		assertSame(own, _input.get());
		assertSame(document, presented.get());
		_window.dialogs.discard();
		assertSame(other, _input.get());
		assertNull(presented.get());

		_window.form.edit();
		_input.set(own);
		assertSame("Nothing to empty, nothing to ask.", own, _input.get());
	}

	private void open(ViewChannel input, ViewChannel subject) throws Exception {
		_input = input;
		_new = ChatHistoryService.newDraft(null, null);
		_input.set(_new);
		_subject = subject;
		_driver.registerChannel(INPUT, input);
		_driver.registerChannel(SUBJECT, subject);
		_conversation = _driver.conversation(PersonManager.getManager().getRoot(), "input='" + INPUT + "' subject='"
			+ SUBJECT + "' subject-type='" + SUBJECT_TYPE + "' subject-factory='" + CREATE + "'", "");
		_conversation.getReactContext().getSSEQueue().setDialogManager(_window.dialogs);
		_runtimes.add(ChatCommandDriver.runtime(_conversation));
	}

	private void type(String text) {
		ChatCommandDriver.runtime(_conversation).setDraft(_conversation.account(), text, null);
	}

	private String draft() {
		return ChatCommandDriver.runtime(_conversation).draft(_conversation.account());
	}

	private Map<String, Object> send() {
		return _driver.command(_conversation, ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, MESSAGE));
	}

	private void assertRefused() {
		try {
			send();
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}
	}

	private void assertNothingSent(long before) {
		assertEquals("Nothing is stored.", before, lastRevision());
		assertSame(_new, _input.get());
		assertNull(_subject.get());
		assertEquals(MESSAGE, draft());
		assertEquals(List.of(), _turns);
	}

	private static long lastRevision() {
		return PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision();
	}

	private static TLStructuredType type() {
		return (TLStructuredType) TLModelUtil.findType(SUBJECT_TYPE);
	}

	/** Lets the test backend answer every conversation about a subject of {@link #SUBJECT_TYPE}. */
	private void answerSubjectsOf() {
		TLStructuredType subjectType = type();
		ConversationBackend backend = new ConversationBackend() {
			@Override
			public String agentName() {
				return "test-backend";
			}

			@Override
			public BackendFeatures features() {
				return BackendFeatures.INTERNAL;
			}

			@Override
			public String send(BackendTurn turn, AgentEventListener sink, CancellationToken cancel) {
				_turns.add(turn);
				String runId = "backend-" + System.nanoTime();
				TokenUsage usage = new TokenUsage(10, 5, 0, 0, 0);
				sink.onEvent(new AgentEvent.RunStarted(runId, 0, Instant.now(), null));
				sink.onEvent(new AgentEvent.TurnStarted(runId, 1, Instant.now()));
				sink.onEvent(new AgentEvent.TurnCompleted(runId, 1, Instant.now(), usage, List.of()));
				sink.onEvent(new AgentEvent.RunCompleted(runId, 1, Instant.now(), StopReason.COMPLETE, usage,
					new Money(0.001, Money.USD)));
				return "";
			}
		};
		ScriptedBackend.install(subject -> {
			return TLModelUtil.isCompatibleInstance(subjectType, subject) ? backend : null;
		}, type -> type.equals(subjectType) ? BackendFeatures.INTERNAL : null);
	}

	/** Waits until no run of the window is in flight, so that none outlives its test. */
	private void awaitIdle() throws InterruptedException {
		if (_conversation != null && ChatCommandDriver.runtime(_conversation) != null) {
			_runtimes.add(ChatCommandDriver.runtime(_conversation));
		}
		long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (_runtimes.stream().anyMatch(ConversationRuntime::isBusy)) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	/** The suite, on the services a chat request and a backend's run pass through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatSendVeto.class),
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
				ChatWindowService.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
