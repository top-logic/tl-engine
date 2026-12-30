/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import java.io.IOException;
import java.io.StringWriter;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import junit.framework.AssertionFailedError;
import junit.framework.Test;

import test.com.top_logic.ComponentTestUtils;
import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.base.services.simpleajax.RequestLockFactory;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.dsa.util.MimeTypes;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.UpdateWriter;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.form.component.PostCreateAction;
import com.top_logic.layout.internal.SubsessionHandler;
import com.top_logic.layout.internal.WindowId;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.resource.ClientResources;
import com.top_logic.layout.react.theme.UIThemeService;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.RebuildHold;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.structure.BrowserWindowControl;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.layout.view.RenderedView;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.LanguageCommands;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutConstants;
import com.top_logic.mig.html.layout.LayoutStorage;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.mig.html.layout.RevalidationVisitor;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.SecurityObjectProviderManager;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.SecurityComponentCache;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The {@link ReactViewComponent} of the shipped Albert tab builds its control tree in the
 * validation of the layout, so that the rendering of the tab changes no state.
 *
 * <p>
 * Each test runs the two phases of a request on a real {@link MainLayout}: the
 * {@link MainLayout#globallyValidateModel(com.top_logic.layout.DisplayContext) validation} with
 * updates enabled and the rendering of the window with updates disabled. A state modification during
 * rendering, which the {@link SubsessionHandler} of an application only logs, fails the test.
 * </p>
 *
 * @see TestModelChannelBinding
 */
public class TestReactViewComponentValidation extends BasicTestCase {

	private static final String MAIN_LAYOUT = "test-model-channel/main.layout.xml";

	private static final ComponentName AGENT_CONTENT = ComponentName.newName("tl-chat/chat/agent.xml", "AgentContent");

	/** The channel of the shipped view that holds the open chat. */
	private static final String CHANNEL = "chatSession";

	/** The action of a command that shows its result in the Albert tab. */
	private static final String SHOW_CHAT = "<showComponent"
		+ " xmlns:config='http://www.top-logic.com/ns/config/6.0'"
		+ " config:interface='" + PostCreateAction.ShowComponent.Config.class.getName() + "'>"
		+ "<input/>"
		+ "<global-target name='" + AGENT_CONTENT + "'/>"
		+ "</showComponent>";

	private static int windows;

	private final HttpSession _session = session();

	/** The state modifications reported during rendering. */
	private final List<Throwable> _illegalModifications = new ArrayList<>();

	private DefaultDisplayContext _context;

	private SubsessionHandler _layoutContext;

	private MainLayout _main;

	private BrowserWindowControl _window;

	private LayoutComponent _start;

	private ReactViewComponent _agent;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		TLSubSessionContext subSession = ComponentTestUtils.newSubSession();
		subSession.setContextId(ThreadContextManager.systemContextId(getClass()));
		subSession.setPerson(PersonManager.getManager().getRoot());
		WindowId windowId = new WindowId("albertTabWindow" + windows++);
		_layoutContext = new SubsessionHandler(new ContentHandlersRegistry(), windowId, null, null) {
			@Override
			protected void errorStateModification() {
				// Recorded, since the rendering of a control handles whatever is thrown in it.
				_illegalModifications.add(new AssertionError("State modification during rendering."));
			}
		};
		TLContextManager.initLayoutContext(subSession, _layoutContext);

		_context = new DefaultDisplayContext(null, request(_session), null);
		DefaultDisplayContext.setupDisplayContext(null, _context);
		_context.installSubSessionContext(subSession);
		TLContextManager.getManager().registerSubSessionInSessionForInteraction(_context);

		_main = ComponentTestUtils.createMainLayout(MAIN_LAYOUT);
		_main.getEnclosingFrameScope().setUrlContext(_layoutContext);
		_context.initScope(_main.getControlScope());
		_window = _main.getLayoutControl();
		_start = _main.getComponentByName(ComponentName.newName(MAIN_LAYOUT, "start"));
		_agent = (ReactViewComponent) _main.getComponentByName(AGENT_CONTENT);

		// The window displays the first tab.
		_layoutContext.enableUpdate(true);
		validate();
		render();
		assertTrue(_start.isVisible());
		assertFalse(_agent.isVisible());
	}

	@Override
	protected void tearDown() throws Exception {
		if (_agent != null) {
			_agent.notifyRemoveFromMainLayout();
		}
		DefaultDisplayContext.teardownDisplayContext(null);
		super.tearDown();
	}

	/** Opening the tab makes the new conversation of the view the model, before the rendering. */
	public void testFirstOpening() throws Exception {
		_agent.makeVisible();
		assertNull(_agent.getModel());

		validate();

		assertNotNull("The view opens with a new conversation.", channelValue());
		assertSame(channelValue(), _agent.getModel());
		ReactControl root = root();
		assertRendered(root, render());
		assertSame("The rendering writes the validated tree.", root, root());
	}

	/** A requested rebuild of the visible tab replaces the tree and repaints the component. */
	public void testRequestedRebuild() throws Exception {
		_agent.makeVisible();
		validate();
		render();
		ReactControl replaced = root();
		Object chat = _agent.getModel();
		validate();
		assertFalse("A validation that finds the tree repaints nothing.", _agent.isInvalid());
		assertSame(replaced, root());

		window().requestRebuild();
		validate();

		ReactControl root = root();
		assertNotSame(replaced, root);
		assertTrue(replaced.isDisposed());
		assertTrue("The component is repainted.", _agent.isInvalid());
		assertSame("The open conversation is kept.", chat, _agent.getModel());
		assertSame(chat, channelValue());
		assertRendered(root, render());
		assertSame(root, root());
		assertFalse(_agent.isInvalid());
	}

	/**
	 * A tree holding unsaved changes is kept where the rebuild is one that asks about them - the
	 * language has changed in another window -, and is replaced once they are settled.
	 */
	public void testRebuildKeepsUnsavedChanges() throws Exception {
		_agent.makeVisible();
		validate();
		render();
		ReactControl kept = root();
		DirtyChannel dirtyChannel = RenderedView.lookup(TLContextManager.getSubSession()).dirtyChannel();
		StateHandler form = new UnsavedForm();
		dirtyChannel.updateState(form, true);

		window().requestRebuildKeepingUnsaved();
		validate();
		assertSame("The unsaved changes are kept.", kept, root());
		assertFalse(kept.isDisposed());

		dirtyChannel.updateState(form, false);
		validate();
		assertNotSame("The tree is built anew once nothing is lost.", kept, root());
		assertTrue(kept.isDisposed());

		ReactControl replaced = root();
		RenderedView.lookup(TLContextManager.getSubSession()).dirtyChannel().updateState(form, true);
		window().requestRebuild();
		validate();
		assertNotSame("A tree whose source is gone is replaced whatever it holds.", replaced, root());
	}

	/**
	 * The tree is built anew although the one it replaces fails to be disposed.
	 */
	public void testRebuildDespiteFailingDisposal() throws Exception {
		_agent.makeVisible();
		validate();
		render();
		ReactControl replaced = root();
		replaced.addCleanupAction(() -> {
			throw new IllegalStateException("Failure provoked by the test.");
		});

		window().requestRebuildKeepingUnsaved();
		validate();

		assertNotSame(replaced, root());
		assertTrue(replaced.isDisposed());
		assertFalse(root().isDisposed());
	}

	/**
	 * A tree showing a running job is kept until the job no longer needs it, and is replaced at once
	 * where what it was built from is gone.
	 */
	public void testRebuildWaitsForJob() throws Exception {
		_agent.makeVisible();
		validate();
		render();
		ReactControl kept = root();
		RebuildHold job = ReactWindowRegistry.forSession(_session).holdRebuild(window().getWindowId());

		window().requestRebuildKeepingUnsaved();
		validate();
		assertSame("The job is still shown.", kept, root());

		job.release();
		validate();
		assertNotSame(kept, root());

		ReactControl replaced = root();
		ReactWindowRegistry.forSession(_session).holdRebuild(window().getWindowId());
		window().requestRebuild();
		validate();
		assertNotSame(replaced, root());
	}

	/** A language command in the view switches the classic window and builds the tree anew. */
	public void testLanguageCommandInTheView() throws Exception {
		_agent.makeVisible();
		validate();
		render();
		ReactControl replaced = root();
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		// As the application registers the sub-session of a classic window.
		subSession.getSessionContext().setIfAbsent(window().getWindowId(), subSession);
		Locale former = subSession.getCurrentLocale();
		Locale target = ResourcesModule.getInstance().getSupportedLocales().stream()
			.filter(locale -> !locale.getLanguage().equals(former.getLanguage()))
			.findFirst()
			.orElseThrow();
		Person account = subSession.getPerson();
		Locale accountLanguage = account.getLanguage();
		int events = window().getQueue().pendingEventCount();
		try {
			ReactControl content = (ReactControl) replaced.scriptingChildren().iterator().next();
			LanguageCommands.applyLanguage(content.getReactContext(), target);

			assertEquals(target.getLanguage(), subSession.getCurrentLocale().getLanguage());
			assertEquals("The classic page is loaded again.", events + 1, window().getQueue().pendingEventCount());
			validate();
			assertNotSame(replaced, root());
			assertTrue(replaced.isDisposed());
		} finally {
			KBUtils.inTransaction(() -> account.setLanguage(accountLanguage));
			subSession.getSessionContext().removeSubSession(_layoutContext.getWindowId().getWindowName());
		}
	}

	/** A form with unsaved changes. */
	private static final class UnsavedForm implements StateHandler {

		UnsavedForm() {
			super();
		}

		@Override
		public boolean isDirty() {
			return true;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			// Not exercised.
		}

		@Override
		public void executeDiscard() {
			// Not exercised.
		}

		@Override
		public String getDescription() {
			return "form";
		}
	}

	/** A conversation a command shows in a tab never opened is the one the view opens with. */
	public void testShowComponentWithConversation() throws Exception {
		TLObject chat = chat("Started by a command");
		PostCreateAction showChat = TypedConfigUtil.createInstance(
			(PostCreateAction.ShowComponent.Config) TypedConfiguration.parse(CharacterContents.newContent(SHOW_CHAT)));

		showChat.handleNew(_start, chat);
		assertTrue(_agent.isVisible());
		validate();

		assertSame(chat, _agent.getModel());
		assertSame(chat, channelValue());
		ReactControl root = root();
		assertRendered(root, render());
		assertSame(root, root());
		assertSame(chat, _agent.getModel());
	}

	/** A chat the view opens becomes the model, and the component keeps what it displays. */
	public void testChatOpenedInTheView() throws Exception {
		ReactControl root = open();
		TLObject chat = chat("Opened in the view");

		try (Interaction interaction = registry().beginInteraction()) {
			channel().set(chat);
		}

		assertSame(chat, _agent.getModel());
		assertNotRepainted(root);
		assertSame(chat, channelValue());
	}

	/** A model the classic UI sets is opened by the view, and the component keeps what it displays. */
	public void testModelSetWhileVisible() throws Exception {
		ReactControl root = open();
		TLObject chat = chat("Given by the classic UI");

		_agent.setModel(chat);

		assertSame(chat, channelValue());
		assertNotRepainted(root);
		assertSame(chat, _agent.getModel());
	}

	/** A committed change of the open chat does not repaint the component. */
	public void testChangeOfTheModelObject() throws Exception {
		TLObject chat = chat("Before the change");
		_agent.setModel(chat);
		ReactControl root = open();
		assertSame(chat, _agent.getModel());

		ChatHistoryService.updateTitle(chat, "After the change");
		HistoryUtils.updateSessionRevision();

		assertNotRepainted(root);
		assertSame(chat, _agent.getModel());
	}

	/** The deletion of the open chat empties model and channel without repainting the component. */
	public void testDeletionOfTheModelObject() throws Exception {
		TLObject chat = chat("To be deleted");
		_agent.setModel(chat);
		ReactControl root = open();
		assertSame(chat, _agent.getModel());

		ChatHistoryService.deleteSession(chat);
		HistoryUtils.updateSessionRevision();

		assertNotRepainted(root);
		assertNull(_agent.getModel());
		assertNull(channelValue());
	}

	/** A tab hidden while its model changes shows the changed model when it is shown again. */
	public void testModelSetWhileHidden() throws Exception {
		ReactControl root = open();
		_start.makeVisible();
		validate();
		assertFalse(_agent.isVisible());
		assertNotRendered(root, update());
		TLObject chat = chat("Given while hidden");

		_agent.setModel(chat);
		assertSame(chat, channelValue());
		_agent.makeVisible();
		validate();

		assertRendered(root, update());
		assertSame(root, root());
		assertSame(chat, _agent.getModel());
		assertSame(chat, channelValue());
	}

	/** A hidden tab builds no tree. */
	public void testHiddenTabBuildsNoTree() throws Exception {
		_start.invalidate();

		validate();
		render();

		assertFalse(_agent.isVisible());
		assertNull("No React window exists.", window());
		assertNull(_agent.getModel());
	}

	/** Opens the tab, and returns the control tree the browser displays. */
	private ReactControl open() throws Exception {
		_agent.makeVisible();
		validate();
		assertRendered(root(), render());
		assertFalse(_agent.isInvalid());
		return root();
	}

	/** Checks that the browser keeps the given tree, before and after the end of the command phase. */
	private void assertNotRepainted(ReactControl displayed) throws Exception {
		assertFalse("The component is not repainted.", _agent.isInvalid());
		validate();
		assertFalse("The validation does not repaint the component.", _agent.isInvalid());
		assertSame(displayed, root());
		assertNotRendered(displayed, update());
	}

	private static TLObject chat(String title) {
		TLObject chat = ChatHistoryService.createSession(title, PersonManager.getManager().getRoot());
		HistoryUtils.updateSessionRevision();
		return chat;
	}

	/** Validates the layout, as at the end of the command phase of a request. */
	private void validate() {
		_main.globallyValidateModel(_context);
	}

	/** Renders the window with updates disabled, and returns the page. */
	private String render() throws Exception {
		return withoutUpdates(out -> _window.write(_context, out));
	}

	/** Computes the updates of the displayed page with updates disabled, and returns them. */
	private String update() throws Exception {
		return withoutUpdates(out -> {
			UpdateWriter updates = new UpdateWriter(_context, out, LayoutConstants.UTF_8, Integer.valueOf(1));
			RevalidationVisitor.runValidation(_main, updates);
			updates.endResponse();
		});
	}

	private String withoutUpdates(Rendering rendering) throws Exception {
		StringWriter page = new StringWriter();
		boolean before = _layoutContext.enableUpdate(false);
		assertTrue("Updates are enabled in the command phase.", before);
		try (TagWriter out = new TagWriter(page)) {
			rendering.write(out);
		} finally {
			_layoutContext.enableUpdate(before);
		}
		if (!_illegalModifications.isEmpty()) {
			throw (AssertionFailedError) new AssertionFailedError("State modification during rendering.")
				.initCause(_illegalModifications.get(0));
		}
		return page.toString();
	}

	/** Writes a response to the browser. */
	private interface Rendering {
		void write(TagWriter out) throws IOException;
	}

	private static void assertRendered(ReactControl root, String page) {
		assertTrue("The control tree is written.", isRendered(root, page));
	}

	private static void assertNotRendered(ReactControl root, String page) {
		assertFalse("The control tree is not written.", isRendered(root, page));
	}

	private static boolean isRendered(ReactControl root, String page) {
		return page.contains(ReactControl.MOUNT_ATTRIBUTE + "=\"" + root.getID() + "\"");
	}

	/** The React window of the classic window, <code>null</code> before a tree was built. */
	private WindowEntry window() {
		return registry().getWindow(_layoutContext.getWindowId().getWindowName());
	}

	private ReactWindowRegistry registry() {
		return ReactWindowRegistry.forSession(_session);
	}

	/** The control tree the React window displays. */
	private ReactControl root() {
		assertNotNull("The validation has built the control tree.", window());
		return window().getRootControl();
	}

	/** The open chat of the displayed view. */
	private Object channelValue() {
		return channel().get();
	}

	/** The channel of the displayed view that holds the open chat. */
	private ViewChannel channel() {
		ReactControl content = (ReactControl) root().scriptingChildren().iterator().next();
		return ((ViewContext) content.getReactContext()).resolveChannel(new ChannelRef(CHANNEL));
	}

	/** A session that stores its attributes. */
	private static HttpSession session() {
		Map<Object, Object> attributes = new HashMap<>();
		return proxy(HttpSession.class, (proxy, method, args) -> switch (method.getName()) {
			case "getId" -> "react-view-component-session";
			case "getAttribute" -> attributes.get(args[0]);
			case "setAttribute" -> {
				attributes.put(args[0], args[1]);
				yield null;
			}
			default -> defaultValue(method.getReturnType());
		});
	}

	/** A request of the given session. */
	private static HttpServletRequest request(HttpSession session) {
		return proxy(HttpServletRequest.class, (proxy, method, args) -> switch (method.getName()) {
			case "getSession" -> session;
			default -> defaultValue(method.getReturnType());
		});
	}

	private static <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler));
	}

	private static Object defaultValue(Class<?> type) {
		if (type == boolean.class) {
			return Boolean.FALSE;
		}
		if (type == int.class) {
			return Integer.valueOf(0);
		}
		if (type == long.class) {
			return Long.valueOf(0);
		}
		return null;
	}

	/** The suite, on the services the layout, its rendering and the view of the tab need. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(TestReactViewComponentValidation.class,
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
				ChatThreads.Module.INSTANCE,
				SecurityObjectProviderManager.Module.INSTANCE,
				CommandHandlerFactory.Module.INSTANCE,
				RequestLockFactory.Module.INSTANCE,
				SecurityComponentCache.Module.INSTANCE,
				BoundHelper.Module.INSTANCE,
				LayoutStorage.Module.INSTANCE,
				MimeTypes.Module.INSTANCE,
				TableConfigurationFactory.Module.INSTANCE,
				SafeHTML.Module.INSTANCE,
				UIThemeService.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE,
				ClientResources.Module.INSTANCE));
	}

}
