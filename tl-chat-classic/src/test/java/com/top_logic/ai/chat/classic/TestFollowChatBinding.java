/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatSessionRegistry;
import com.top_logic.ai.chat.layout.ChatStart;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedBackend;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.chat.view.ChatConversationControl;
import com.top_logic.ai.chat.view.ChatSessionIds;
import com.top_logic.ai.chat.view.SecurityCheckedTestCase;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.LayoutContext;
import com.top_logic.layout.internal.WindowId;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link FollowChatBinding} at a {@link ReactViewComponent}: the chat the server makes the
 * active one of the window is written onto the channel of the component's view, as long as the
 * component keeps the view.
 */
public class TestFollowChatBinding extends SecurityCheckedTestCase {

	/** The chat and its channel in {@code test-follow-chat/chat.view.xml}. */
	private static final String CHAT_ID = "follow";

	private static final String CHANNEL = "chatSession";

	/** The state of a conversation that names the chat the browser shows. */
	private static final String SELECTED = "selected";

	private static final long TIMEOUT_SECONDS = 60;

	private static Person anna;

	private static Person ben;

	private static int windows;

	private Person _previousPerson;

	private LayoutContext _previousLayout;

	private ReactWindowRegistry _registry;

	private ReactViewComponent _component;

	/** The view the component has built last. */
	private ViewContext _view;

	/** What was written onto the channel of the view the component has built last. */
	private final List<Object> _writes = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-in-the-classic-ui");
			ben = TestPerson.createPerson("ben-in-the-classic-ui");
		}
		ScriptedBackend.install(subject -> new AnsweringBackend());

		// The classic window, as the component finds it when it is rendered.
		String windowName = "followChatWindow" + windows++;
		TLContext window = (TLContext) TLContextManager.getSubSession();
		_previousPerson = window.getPerson();
		_previousLayout = window.getLayoutContext();
		window.setPerson(anna);
		WindowId windowId = new WindowId(windowName);
		window.initLayoutContext((LayoutContext) Proxy.newProxyInstance(LayoutContext.class.getClassLoader(),
			new Class<?>[] { LayoutContext.class },
			(proxy, method, args) -> method.getName().equals("getWindowId") ? windowId : null));

		_registry = new ReactWindowRegistry(windowName + "-session");
		_component = component();
	}

	@Override
	protected void tearDown() throws Exception {
		TLContext window = (TLContext) TLContextManager.getSubSession();
		TaskProgressTracker chat = ChatSessionRegistry.tracker(window, CHAT_ID);
		if (chat != null) {
			awaitIdle(chat);
		}
		_component.notifyRemoveFromMainLayout();
		// The next test starts with a window without an open chat.
		ChatSessionRegistry.register(window, CHAT_ID, new TaskProgressTracker());
		ScriptedBackend.reset();
		window.initLayoutContext(_previousLayout);
		window.setPerson(_previousPerson);
		super.tearDown();
	}

	/** A chat started while the tab is displayed is on the channel at once, and the browser shows it. */
	public void testAStartedChatIsOpenedInTheDisplayedView() throws Exception {
		display();

		TLObject started = start();

		assertEquals(List.of(started), _writes);
		assertEquals(idOf(started), shownInBrowser());
	}

	/** A chat started while the tab is hidden is on the channel at once, in place of another chat. */
	public void testAStartedChatIsOpenedInTheHiddenView() throws Exception {
		display();
		channel().set(chat(anna, "shown before"));
		_writes.clear();
		hide();

		TLObject started = start();

		assertEquals("Written before the view is displayed again.", List.of(started), _writes);
		display();
		assertEquals(List.of(started), _writes);
		assertEquals(idOf(started), shownInBrowser());
	}

	/** A chat started before the tab is displayed for the first time is on the channel then. */
	public void testAChatStartedBeforeTheFirstDisplayIsOpened() throws Exception {
		TLObject started = start();

		display();

		assertSame(started, channel().get());
		assertEquals(idOf(started), shownInBrowser());
	}

	/** In a window without an open chat, the view starts with an empty channel. */
	public void testWithoutAnActiveChatNothingIsWritten() throws Exception {
		display();

		assertNull(chat().getActiveSessionId());
		assertNull(channel().get());
		assertEquals(List.of(), _writes);
	}

	/** A chat the channel holds already is not written again. */
	public void testTheSameChatIsNotWrittenAgain() throws Exception {
		TLObject open = chat(anna, "already open");
		display();
		// As a list with multiple selection writes it.
		List<TLObject> selection = List.of(open);
		channel().set(selection);
		_writes.clear();

		assertTrue(chat().setActiveSessionId(idOf(open), anna));

		assertEquals(List.of(), _writes);
		assertSame(selection, channel().get());
	}

	/** A chat of another account is not written, although the window was switched to it. */
	public void testAChatOfAnotherAccountIsNotWritten() throws Exception {
		TLObject foreign = chat(ben, "Ben's own");
		display();

		assertTrue(chat().setActiveSessionId(idOf(foreign), ben));

		assertEquals(List.of(), _writes);
		assertEquals("", shownInBrowser());
	}

	/** A chat the user opens in the view is reported by the view: the binding writes nothing. */
	public void testAChatOpenedInTheBrowserIsNotWritten() throws Exception {
		TLObject picked = chat(anna, "picked in the list");
		display();

		assertTrue(chat().adoptActiveSessionId(idOf(picked), anna));

		assertEquals(List.of(), _writes);
	}

	/** A listener of the channel that answers with a chat of its own wins. */
	public void testAListenerThatCorrectsTheChatWins() throws Exception {
		TLObject own = chat(anna, "the page's own");
		display();
		channel().addListener((sender, oldValue, newValue) -> {
			if (newValue != null && newValue != own) {
				sender.set(own);
			}
		});

		start();

		assertSame(own, channel().get());
		assertEquals(idOf(own), shownInBrowser());
	}

	/**
	 * A view with unsaved changes keeps its chat and asks the user; the chat is started nevertheless.
	 */
	public void testUnsavedChangesKeepTheChatOfTheView() throws Exception {
		TLObject open = chat(anna, "with unsaved changes");
		display();
		channel().set(open);
		UnsavedChanges changes = new UnsavedChanges();
		channel().addVetoListener((sender, oldValue, newValue) -> changes.isDirty() ? List.of(changes) : List.of());
		_writes.clear();

		TLObject started = start();

		assertTrue("The chat is kept.", started.tValid());
		assertEquals(idOf(started), chat().getActiveSessionId());
		assertSame(open, channel().get());
		assertEquals(List.of(), _writes);
		assertTrue("The user is asked.", isDialogOpen());
	}

	/** A view displayed again without a switch keeps its channel as the user left it. */
	public void testADisplayWithoutSwitchKeepsTheChannel() throws Exception {
		display();
		start();
		ViewContext built = _view;
		channel().set(null);
		_writes.clear();

		hide();
		display();

		assertSame("The view is kept.", built, _view);
		assertNull(channel().get());
		assertEquals(List.of(), _writes);
	}

	/** Displaying the view again does not register the binding again. */
	public void testAViewDisplayedAgainIsWrittenOnce() throws Exception {
		display();
		hide();
		display();

		TLObject started = start();

		assertEquals(List.of(started), _writes);
	}

	/** A view the component has replaced by another one is no longer written, the other one is. */
	public void testAReplacedViewIsNotWritten() throws Exception {
		display();
		ViewChannel replaced = channel();
		_registry.getWindow(_view.getWindowName()).requestRebuild();
		display();
		assertNotSame(replaced, channel());

		TLObject started = start();

		assertNull(replaced.get());
		assertEquals(List.of(started), _writes);
	}

	/** The view of a closed window is no longer written. */
	public void testTheViewOfAClosedWindowIsNotWritten() throws Exception {
		display();

		_component.notifyRemoveFromMainLayout();
		start();

		assertEquals(List.of(), _writes);
	}

	/** The channel is written while no other thread works with the controls of the session. */
	public void testTheChannelIsWrittenWithinAnInteraction() throws Exception {
		display();
		AtomicReference<Boolean> free = new AtomicReference<>();
		channel().addListener((sender, oldValue, newValue) -> free.set(anotherThreadGetsAnInteraction()));

		start();

		assertEquals(Boolean.FALSE, free.get());
	}

	private Boolean anotherThreadGetsAnInteraction() {
		AtomicReference<Boolean> result = new AtomicReference<>();
		CountDownLatch done = new CountDownLatch(1);
		new Thread(() -> {
			try (Interaction interaction = _registry.tryBeginInteraction(0)) {
				result.set(Boolean.valueOf(interaction != null));
			} finally {
				done.countDown();
			}
		}).start();
		try {
			assertTrue(done.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
		return result.get();
	}

	/** Records the writes of the channel of each view the component builds. */
	public static class Recorder implements ViewBinding {

		static TestFollowChatBinding test;

		@Override
		public Registration bind(ViewContext context) {
			TestFollowChatBinding current = test;
			current._view = context;
			current._writes.clear();
			current.channel().addListener((sender, oldValue, newValue) -> current._writes.add(newValue));
			return Registration.NONE;
		}
	}

	private ReactViewComponent component() throws Exception {
		Recorder.test = this;
		ReactViewComponent.Config config = (ReactViewComponent.Config) TypedConfiguration.parse(
			CharacterContents.newContent("<component xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + ReactViewComponent.Config.class.getName() + "'"
				+ " name='followChat' view='test-follow-chat/chat.view.xml'>"
				+ "<view-bindings>"
				+ "<view-binding class='" + Recorder.class.getName() + "'/>"
				+ "<follow-chat chat-id='" + CHAT_ID + "' channel='" + CHANNEL + "'/>"
				+ "</view-bindings>"
				+ "</component>"));
		return new ReactViewComponent(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	/** Displays the component, as a rendering of its tab does. */
	private void display() throws Exception {
		try (Interaction interaction = _registry.beginInteraction();
				TagWriter out = new TagWriter(new StringWriter())) {
			_component.root("/app", _registry).write(out);
		}
	}

	/** Hides the component, as a switch to another tab does. */
	private void hide() {
		_component.becomingInvisible();
	}

	private ViewChannel channel() {
		return _view.resolveChannel(new ChannelRef(CHANNEL));
	}

	/** The id of the chat the browser is told to show. */
	private Object shownInBrowser() {
		return conversation(_registry.getWindow(_view.getWindowName()).getRootControl()).scriptingScalarState()
			.get(SELECTED);
	}

	private boolean isDialogOpen() {
		return !((ReactControl) _view.getDialogManager()).scriptingChildren().isEmpty();
	}

	private static ReactControl conversation(ReactControl control) {
		if (control instanceof ChatConversationControl) {
			return control;
		}
		for (ReactControl child : control.scriptingChildren()) {
			ReactControl result = conversation(child);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/** The window's chat, which the elements of the view belong to. */
	private static TaskProgressTracker chat() {
		return ChatSessionRegistry.tracker(TLContextManager.getSubSession(), CHAT_ID, anna);
	}

	/** Starts a chat about an object, which a backend answers, as a command of the classic UI does. */
	private static TLObject start() {
		TLObject subject = chat(anna, "what the started chat is about");
		return ChatStart.start(TLContextManager.getSubSession(), CHAT_ID, anna, subject, "Hello");
	}

	private static TLObject chat(Person owner, String title) {
		TLObject session = ChatHistoryService.createSession(title, owner);
		HistoryUtils.updateSessionRevision();
		return session;
	}

	private static String idOf(TLObject session) {
		return ChatSessionIds.idOf(session);
	}

	/** Waits until no run of the window's chat is in flight, so that none outlives its test. */
	private static void awaitIdle(TaskProgressTracker chat) throws InterruptedException {
		String id = chat.getActiveSessionId();
		if (id == null) {
			return;
		}
		long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS);
		while (chat.hasActiveProcessingStateFor(id)) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	/** Unsaved changes of the view, until they are discarded. */
	private static final class UnsavedChanges implements StateHandler {

		private boolean _dirty = true;

		@Override
		public boolean isDirty() {
			return _dirty;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			_dirty = false;
		}

		@Override
		public void executeDiscard() {
			_dirty = false;
		}

		@Override
		public String getDescription() {
			return "unsaved";
		}
	}

	/** Answers every message at once, without a model. */
	private static final class AnsweringBackend implements ConversationBackend {

		@Override
		public String agentName() {
			return "test-backend";
		}

		@Override
		public BackendFeatures features() {
			return BackendFeatures.NONE;
		}

		@Override
		public String send(BackendTurn turn, AgentEventListener sink, CancellationToken cancel) {
			String runId = "follow-" + System.nanoTime();
			TokenUsage usage = new TokenUsage(1, 1, 0, 0, 0);
			sink.onEvent(new AgentEvent.RunStarted(runId, 0, Instant.now(), null));
			sink.onEvent(new AgentEvent.TurnStarted(runId, 1, Instant.now()));
			sink.onEvent(new AgentEvent.TextDelta(runId, 1, Instant.now(), "Hi."));
			sink.onEvent(new AgentEvent.TurnCompleted(runId, 1, Instant.now(), usage, List.of()));
			sink.onEvent(new AgentEvent.RunCompleted(runId, 1, Instant.now(), StopReason.COMPLETE, usage,
				new Money(0, Money.USD)));
			return "Hi.";
		}
	}

	/** The suite, on the services a started chat and the display of a conversation pass through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestFollowChatBinding.class),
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
