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
import com.top_logic.ai.chat.layout.ChatStart;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedBackend;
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
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link ModelChannelBinding} at a {@link ReactViewComponent}: the model of the component
 * and the channel of its view follow each other, as long as the component keeps the view.
 */
public class TestModelChannelBinding extends SecurityCheckedTestCase {

	/** The channel of {@code test-model-channel/chat.view.xml}. */
	private static final String CHANNEL = "chatSession";

	private static final long TIMEOUT_SECONDS = 60;

	private static Person anna;

	private static int windows;

	private Person _previousPerson;

	private LayoutContext _previousLayout;

	private ReactWindowRegistry _registry;

	private ReactViewComponent _component;

	/** The view the component has built last. */
	private ViewContext _view;

	/** What was written onto the channel of the view the component has built last. */
	private final List<Object> _writes = new ArrayList<>();

	/** The conversations started in a test, whose runs must end before the next test. */
	private final List<TLObject> _started = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-in-the-classic-ui");
		}
		ScriptedBackend.install(subject -> new AnsweringBackend());

		// The classic window, as the component finds it when it is rendered.
		String windowName = "modelChannelWindow" + windows++;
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
		for (TLObject started : _started) {
			awaitIdle(started);
		}
		_component.notifyRemoveFromMainLayout();
		ScriptedBackend.reset();
		TLContext window = (TLContext) TLContextManager.getSubSession();
		window.initLayoutContext(_previousLayout);
		window.setPerson(_previousPerson);
		super.tearDown();
	}

	/** A model given to the displayed component stands on the channel at once. */
	public void testModelIsWrittenToTheChannel() throws Exception {
		display();
		TLObject chat = chat("given by the classic UI");

		_component.setModel(chat);

		assertEquals(List.of(chat), _writes);
	}

	/** A model given to the hidden component stands on the channel at once, in place of another. */
	public void testModelIsWrittenWhileHidden() throws Exception {
		display();
		channel().set(chat("shown before"));
		_writes.clear();
		hide();
		TLObject chat = chat("given while hidden");

		_component.setModel(chat);

		assertEquals("Written before the view is displayed again.", List.of(chat), _writes);
		display();
		assertEquals(List.of(chat), _writes);
	}

	/** A model the component has before its view is built is on the channel when it is built. */
	public void testModelBeforeTheFirstDisplayIsWritten() throws Exception {
		TLObject chat = chat("given before");
		_component.setModel(chat);

		display();

		assertSame(chat, channel().get());
	}

	/** A chat the view opens becomes the model of the component. */
	public void testChannelIsWrittenToTheModel() throws Exception {
		display();
		TLObject picked = chat("picked in the view");

		channel().set(picked);

		assertSame(picked, model());
		assertEquals("Not written back.", List.of(picked), _writes);
	}

	/** Without a model, the view keeps its channel and the component takes it as model. */
	public void testChannelValueBecomesTheFirstModel() throws Exception {
		display();

		assertNull(model());
		assertNull(channel().get());
		assertEquals(List.of(), _writes);
	}

	/** A model the channel holds already is not written again. */
	public void testTheSameModelIsNotWrittenAgain() throws Exception {
		TLObject open = chat("already open");
		display();
		channel().set(open);
		_writes.clear();

		_component.setModel(open);

		assertEquals(List.of(), _writes);
	}

	/** A listener of the channel that answers with a value of its own wins, also for the model. */
	public void testAListenerThatCorrectsTheValueWins() throws Exception {
		TLObject own = chat("the page's own");
		display();
		channel().addListener((sender, oldValue, newValue) -> {
			if (newValue != null && newValue != own) {
				sender.set(own);
			}
		});

		_component.setModel(chat("given by the classic UI"));

		assertSame(own, channel().get());
		assertSame(own, model());
	}

	/** A view with unsaved changes keeps what it shows and asks the user; the model stays with it. */
	public void testUnsavedChangesKeepTheView() throws Exception {
		TLObject open = chat("with unsaved changes");
		display();
		channel().set(open);
		UnsavedChanges changes = new UnsavedChanges();
		channel().addVetoListener((sender, oldValue, newValue) -> changes.isDirty() ? List.of(changes) : List.of());
		_writes.clear();

		_component.setModel(chat("given by the classic UI"));

		assertSame(open, channel().get());
		assertSame(open, model());
		assertEquals(List.of(), _writes);
		assertTrue("The user is asked.", isDialogOpen());
	}

	/**
	 * A conversation started by a command of the classic UI opens in the chat when the command
	 * shows it in the component, as {@code <showComponent><input/>} does by setting the model.
	 */
	public void testAStartedConversationIsOpened() throws Exception {
		display();
		TLObject subject = chat("what the started chat is about");

		TLObject started = ChatStart.start(TLContextManager.getSubSession(), anna, subject, "Hello");
		_started.add(started);
		_component.setModel(started);

		assertEquals(List.of(started), _writes);
		assertSame(started, channel().get());
	}

	/** A view displayed again without a change keeps its channel as the user left it. */
	public void testADisplayWithoutChangeKeepsTheChannel() throws Exception {
		display();
		_component.setModel(chat("shown"));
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
		TLObject chat = chat("given");

		_component.setModel(chat);

		assertEquals(List.of(chat), _writes);
	}

	/** A view the component has replaced by another one is no longer written, the other one is. */
	public void testAReplacedViewIsNotWritten() throws Exception {
		display();
		ViewChannel replaced = channel();
		_registry.getWindow(_view.getWindowName()).requestRebuild();
		display();
		assertNotSame(replaced, channel());
		TLObject chat = chat("given");

		_component.setModel(chat);

		assertNull(replaced.get());
		assertEquals(List.of(chat), _writes);
	}

	/** The view of a closed window is no longer written. */
	public void testTheViewOfAClosedWindowIsNotWritten() throws Exception {
		display();

		_component.notifyRemoveFromMainLayout();
		_component.setModel(chat("given"));

		assertEquals(List.of(), _writes);
	}

	/** The channel is written while no other thread works with the controls of the session. */
	public void testTheChannelIsWrittenWithinAnInteraction() throws Exception {
		display();
		AtomicReference<Boolean> free = new AtomicReference<>();
		channel().addListener((sender, oldValue, newValue) -> free.set(anotherThreadGetsAnInteraction()));

		_component.setModel(chat("given"));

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

		static TestModelChannelBinding test;

		@Override
		public Registration bind(LayoutComponent component, ViewContext context) {
			TestModelChannelBinding current = test;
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
				+ " name='modelChannel' view='test-model-channel/chat.view.xml'>"
				+ "<view-bindings>"
				+ "<view-binding class='" + Recorder.class.getName() + "'/>"
				+ "<model-channel channel='" + CHANNEL + "'/>"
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

	/** The model of the component, as its model channel holds it. */
	private Object model() {
		return _component.modelChannel().get();
	}

	private boolean isDialogOpen() {
		return !((ReactControl) _view.getDialogManager()).scriptingChildren().isEmpty();
	}

	private static TLObject chat(String title) {
		TLObject session = ChatHistoryService.createSession(title, anna);
		HistoryUtils.updateSessionRevision();
		return session;
	}

	/** Waits until no run of the conversation is in flight, so that none outlives its test. */
	private static void awaitIdle(TLObject session) throws InterruptedException {
		ConversationRuntime runtime = ConversationRuntimes.of(session);
		long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS);
		while (runtime.isBusy()) {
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
			String runId = "model-channel-" + System.nanoTime();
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
				new TestSuite(TestModelChannelBinding.class),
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
