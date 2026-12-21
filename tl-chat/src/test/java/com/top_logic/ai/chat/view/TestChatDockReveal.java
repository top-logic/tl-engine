/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelConfig;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.element.SidebarElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.navigation.Binding;
import com.top_logic.layout.view.navigation.DisplayTarget;
import com.top_logic.layout.view.navigation.DisplayTargetService;
import com.top_logic.layout.view.navigation.DisplayTargets;
import com.top_logic.layout.view.navigation.MountPath;
import com.top_logic.layout.view.navigation.MountStep;
import com.top_logic.layout.view.navigation.ObjectNavigation;
import com.top_logic.layout.view.navigation.RevealPath;
import com.top_logic.layout.view.navigation.ShowStep;
import com.top_logic.layout.view.navigation.ViewMounts;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The content of a {@code <chat-dock>} is a place of the window: displaying an object whose view
 * lives in the dock opens the dock on top of the page.
 *
 * <p>
 * The views of the scenarios are in {@code WEB-INF/views/test-dock/} of the test webapp.
 * </p>
 */
public class TestChatDockReveal extends BasicTestCase {

	/** A view receiving the displayed object in its {@link #ITEM_CHANNEL}. */
	private static final String ITEM_VIEW = "test-dock/item.view.xml";

	/** A window showing the {@link #ITEM_VIEW} as a sidebar page and in a dock. */
	private static final String PAGE_AND_DOCK_VIEW = "test-dock/page-and-dock.view.xml";

	/** A window showing the {@link #ITEM_VIEW} in a dock only. */
	private static final String DOCK_ONLY_VIEW = "test-dock/dock-only.view.xml";

	/** An application shell with the dock in its footer, behind a switch. */
	private static final String SHELL_VIEW = "test-dock/shell.view.xml";

	/** The channel of the {@link #ITEM_VIEW} receiving the displayed object. */
	private static final String ITEM_CHANNEL = "item";

	/** The channel of the window following whether the dock is open. */
	private static final String OPEN_CHANNEL = "dockOpen";

	/** The sidebar item displaying another view. */
	private static final String ITEM_OTHER = "other";

	/** The sidebar item displaying the {@link #ITEM_VIEW}. */
	private static final String ITEM_CHAT = "chat";

	/** The view the shipped display target of a conversation shows. */
	private static final String CHAT_PAGE = "tl-chat/albert.view.xml";

	/** The channel of the {@link #CHAT_PAGE} holding the open conversation. */
	private static final String CHAT_SESSION_CHANNEL = "chatSession";

	private static Person user;

	private LiveWindow _window;

	private Person _previousAccount;

	private TLClass _type;

	private final List<Runnable> _cleanups = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_previousAccount = subSession().getPerson();
		subSession().setPerson(PersonManager.getManager().getRoot());
		if (user == null) {
			user = TestPerson.createPerson("revealer");
		}
		_window = LiveWindow.open(user, "revealWindow", subSession());

		TLModelImpl model = new TLModelImpl();
		model.addCoreModule();
		TLModule module = TLModelUtil.addModule(model, "test.dockReveal");
		_type = TLModelUtil.addClass(module, "Shown");
	}

	@Override
	protected void tearDown() throws Exception {
		_cleanups.forEach(Runnable::run);
		_cleanups.clear();
		if (_window != null) {
			_window.close();
			_window = null;
		}
		subSession().setPerson(_previousAccount);
		super.tearDown();
	}

	/**
	 * The content of a dock is a mount place, also behind the unkeyed footer of an application shell
	 * and a switch, and it shows on top of the page.
	 */
	public void testDockContentIsAMountPlace() {
		List<MountPath> mounts = ViewMounts.forRootView(SHELL_VIEW).getMounts(ITEM_VIEW);

		assertEquals(mounts.toString(), 1, mounts.size());
		List<MountStep> steps = mounts.get(0).steps();
		assertEquals(steps.toString(), 1, steps.size());
		MountStep step = steps.get(0);
		assertTrue(step.container() instanceof ChatDockElement);
		assertEquals(ChatDockElement.CONTENT_KEY, step.key());
		assertTrue("The dock shows its content on top of the page.", step.overlay());
	}

	/**
	 * Displaying an object whose view lives only in a closed dock opens the dock and writes the
	 * object into the view there.
	 */
	public void testShowingOpensTheDock() throws Exception {
		Scenario scenario = new Scenario(DOCK_ONLY_VIEW);
		assertEquals("The dock starts closed.", Boolean.FALSE, scenario.channel(OPEN_CHANNEL));

		TLObject object = newObject();
		Recorder chain = new Recorder();
		ObjectNavigation.show(scenario.at(ITEM_OTHER), scenario._targets, object, chain);

		assertEquals("The dock opened.", Boolean.TRUE, scenario.channel(OPEN_CHANNEL));
		assertSame(object, scenario.itemInDock());
		assertEquals(ITEM_OTHER, scenario._sidebar.getActiveItemId());
		assertEquals(List.of(object), chain._resumed);
	}

	/**
	 * A view mounted both as a page and in the dock opens in the dock when the request comes from
	 * another page: the page the user is on stays.
	 */
	public void testDockWinsFromAnotherPage() throws Exception {
		Scenario scenario = new Scenario(PAGE_AND_DOCK_VIEW);

		TLObject object = newObject();
		ObjectNavigation.show(scenario.at(ITEM_OTHER), scenario._targets, object, new Recorder());

		assertEquals("The page the user is on stays displayed.", ITEM_OTHER, scenario._sidebar.getActiveItemId());
		assertEquals(Boolean.TRUE, scenario.channel(OPEN_CHANNEL));
		assertSame(object, scenario.itemInDock());
		assertNull("The page holding the view was not opened.", scenario.pageInstance());
	}

	/**
	 * A request coming from the page that holds the view displays the object there and leaves the
	 * dock closed.
	 */
	public void testPageWinsFromItself() throws Exception {
		Scenario scenario = new Scenario(PAGE_AND_DOCK_VIEW);
		scenario._sidebar.selectItem(ITEM_CHAT);

		TLObject object = newObject();
		ObjectNavigation.show(scenario.at(ITEM_CHAT), scenario._targets, object, new Recorder());

		assertEquals(ITEM_CHAT, scenario._sidebar.getActiveItemId());
		ViewContext page = scenario.pageInstance();
		assertNotNull(page);
		assertSame(object, page.resolveChannel(new ChannelRef(ITEM_CHANNEL)).get());
		assertEquals("The dock stays closed.", Boolean.FALSE, scenario.channel(OPEN_CHANNEL));
		assertNull(scenario.itemInDock());
	}

	/**
	 * The shipped display target of a conversation shows the chat page and writes the conversation
	 * into a channel the page declares.
	 */
	public void testShippedConversationTarget() throws Exception {
		TLType sessionType = TLModelUtil.findType("tl.ai.execution:AgentSession");
		DisplayTargets targets = DisplayTargetService.getInstance().getTargets();

		assertTrue("A conversation is displayable.", targets.hasTarget(sessionType));
		List<ShowStep> shows = targets.resolveBest(sessionType, null).shows();
		assertEquals(1, shows.size());
		ShowStep show = shows.get(0);
		assertEquals(CHAT_PAGE, show.viewRef());
		assertEquals(List.of(CHAT_SESSION_CHANNEL), show.bindings().stream().map(Binding::channel).toList());

		BufferingProtocol log = new BufferingProtocol();
		targets.checkBindings(log, TestChatDockReveal::declaredChannels);
		assertEquals(List.of(), log.getErrors());
		assertTrue(declaredChannels(CHAT_PAGE).contains(CHAT_SESSION_CHANNEL));
	}

	private static Set<String> declaredChannels(String viewRef) {
		try {
			Set<String> result = new LinkedHashSet<>();
			for (ChannelConfig channel : ViewLoader.getOrLoadConfig(ViewLoader.fullPath(viewRef)).getChannels()) {
				result.add(channel.getName());
			}
			return result;
		} catch (ConfigurationException ex) {
			throw new AssertionError("View '" + viewRef + "' cannot be read.", ex);
		}
	}

	private TLObject newObject() {
		return TransientObjectFactory.INSTANCE.createObject(_type, null);
	}

	/**
	 * The given window view, displayed in the live window.
	 */
	private final class Scenario {

		final ViewContext _view;

		final SidebarElement _sidebarElement;

		final ReactSidebarControl _sidebar;

		final ChatDockElement _dock;

		final DisplayTargets _targets;

		Scenario(String rootView) throws Exception {
			ReactWindowRegistry registry = _window.registry();
			String window = _window.windowName();
			ViewElement view = ViewLoader.getOrLoadView(ViewLoader.fullPath(rootView));
			_view = new DefaultViewContext(
				new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry), rootView);
			IReactControl control = view.createControl(_view);
			_cleanups.add(() -> ((ReactControl) control).cleanupTree());

			UIElement stack = ((ChildGroup.Elements) view.getChildGroups().get(0)).children().get(0);
			List<UIElement> children = ((ChildGroup.Elements) stack.getChildGroups().get(0)).children();
			_sidebarElement = (SidebarElement) children.get(0);
			_dock = (ChatDockElement) children.get(1);
			_sidebar = (ReactSidebarControl) _view.getRevealRegistry().getContainer(_sidebarElement, RevealPath.ROOT);

			ViewMounts mounts = ViewMounts.forRootView(rootView);
			DisplayTarget target = new DisplayTarget(_type, false,
				List.of(new ShowStep(ITEM_VIEW, false, null, null, List.of(new Binding(ITEM_CHANNEL, null)))));
			_targets = new DisplayTargets(List.of(target), () -> mounts);
		}

		/** A request coming from the given sidebar page. */
		ViewContext at(String item) {
			return _view.withScope(RevealPath.class, RevealPath.ROOT.append(_sidebarElement, item));
		}

		/** The value of the given channel of the window view. */
		Object channel(String name) {
			return _view.resolveChannel(new ChannelRef(name)).get();
		}

		/** The object the item view in the dock holds. */
		Object itemInDock() {
			ViewContext instance = _view.getRevealRegistry().getView(ITEM_VIEW,
				RevealPath.ROOT.append(_dock, ChatDockElement.CONTENT_KEY));
			assertNotNull("The dock's content is displayed although the dock was never opened.", instance);
			return instance.resolveChannel(new ChannelRef(ITEM_CHANNEL)).get();
		}

		/** The item view on its sidebar page, {@code null} while that page was never opened. */
		ViewContext pageInstance() {
			return _view.getRevealRegistry().getView(ITEM_VIEW, RevealPath.ROOT.append(_sidebarElement, ITEM_CHAT));
		}
	}

	/**
	 * The {@link Continuation} of a command chain, recording what the display request did with it.
	 */
	private static final class Recorder implements Continuation {

		final List<Object> _resumed = new ArrayList<>();

		@Override
		public void resume(Object value) {
			_resumed.add(value);
		}

		@Override
		public void abort() {
			fail("The display was given up.");
		}

		@Override
		public void onAbort(Runnable compensation) {
			// Nothing to compensate in a test.
		}
	}

	private static TLSubSessionContext subSession() {
		return TLContextManager.getSubSession();
	}

	/**
	 * The services a chat dock needs, with a person manager for the window's login, and the display
	 * targets of the application.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatDockReveal.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ChatWindowService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				DisplayTargetService.Module.INSTANCE));
	}
}
