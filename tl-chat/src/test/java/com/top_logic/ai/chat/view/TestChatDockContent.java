/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.state.Badge;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * A conversation in a closed {@code <chat-dock>} offers the agent nothing, although the dock keeps
 * it displayed: the registrations of one conversation are those of the place the user sees it in.
 *
 * <p>
 * The dock and a page each offer a channel of their own under the name {@link #PANE}, the way a
 * dock embedding the shipped chat page and that page have.
 * </p>
 */
public class TestChatDockContent extends BasicTestCase {

	/** The channel both conversations offer to the agent. */
	private static final String PANE = "paneObject";

	private static Person user;

	private LiveWindow _window;

	private Person _previousAccount;

	private ViewChannel _pageChannel;

	private ViewChannel _dockChannel;

	private ChatConversationControl _page;

	private ChatDockControl _dock;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_previousAccount = subSession().getPerson();
		subSession().setPerson(PersonManager.getManager().getRoot());
		if (user == null) {
			user = TestPerson.createPerson("docker");
		}
		String window = "dockWindow";
		_window = LiveWindow.open(user, window, subSession());
		ReactWindowRegistry registry = _window.registry();

		DefaultViewContext pageView = new DefaultViewContext(
			new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry));
		_pageChannel = new DefaultViewChannel(PANE);
		pageView.registerChannel(PANE, _pageChannel);
		_page = new ChatConversationControl(pageView, (ChatConversationElement.Config) parse(
			"<chat-conversation xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + ChatConversationElement.Config.class.getName() + "'"
				+ " present='" + PANE + "' " + ChatCommandDriver.ownInput(pageView) + "/>"));

		// The dock's channels are its own, as those of a view embedded with <view-ref>.
		DefaultViewContext dockView = new DefaultViewContext(
			new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry));
		_dockChannel = new DefaultViewChannel(PANE);
		dockView.registerChannel(PANE, _dockChannel);
		UIElement dockElement = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(
			(ChatDockElement.Config) parse(
				"<chat-dock xmlns:config='http://www.top-logic.com/ns/config/6.0'"
					+ " config:interface='" + ChatDockElement.Config.class.getName() + "'>"
					+ "<chat-conversation present='" + PANE + "' " + ChatCommandDriver.ownInput(dockView) + "/>"
					+ "</chat-dock>"));
		_dock = (ChatDockControl) dockElement.createControl(dockView);
	}

	@Override
	protected void tearDown() throws Exception {
		_page.cleanupTree();
		_dock.cleanupTree();
		if (_window != null) {
			_window.close();
			_window = null;
		}
		subSession().setPerson(_previousAccount);
		super.tearDown();
	}

	/**
	 * The launcher shows the badge of its channel, and the open channel follows the panel and opens
	 * and closes it when written.
	 */
	public void testBadgeAndOpenChannel() throws Exception {
		ReactWindowRegistry registry = _window.registry();
		String window = "dockWindow";
		DefaultViewContext view = new DefaultViewContext(
			new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry));
		ViewChannel count = new DefaultViewChannel("count");
		view.registerChannel("count", count);
		ViewChannel open = new DefaultViewChannel("dockOpen");
		view.registerChannel("dockOpen", open);
		UIElement element = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(
			(ChatDockElement.Config) parse(
				"<chat-dock xmlns:config='http://www.top-logic.com/ns/config/6.0'"
					+ " config:interface='" + ChatDockElement.Config.class.getName() + "'"
					+ " badge='count' open-channel='dockOpen'/>"));
		ChatDockControl dock = (ChatDockControl) element.createControl(view);
		try {
			dock.attach();
			assertEquals("The channel starts with the state of the panel.", Boolean.FALSE, open.get());
			assertNull(state(dock).get(ChatDockControl.STATE_BADGE));

			count.set(Integer.valueOf(3));
			assertEquals("3", ((Map<?, ?>) state(dock).get(ChatDockControl.STATE_BADGE)).get(Badge.CONTENT__PROP));

			dock.setPanelOpen(true);
			assertEquals(Boolean.TRUE, open.get());

			open.set(Boolean.FALSE);
			assertFalse("Writing the channel closes the panel.", dock.isOpen());
		} finally {
			dock.cleanupTree();
		}
	}

	private static Map<?, ?> state(ChatDockControl dock) throws Exception {
		return (Map<?, ?>) JSON.fromString(dock.stateAsJSON());
	}

	/**
	 * A page showing the conversation beside a closed dock: the agent presents on the page's
	 * channel, and the dock's conversation offers nothing although it is displayed.
	 */
	public void testAClosedDockOffersNothing() {
		assertFalse("A dock is closed unless configured open.", _dock.isOpen());
		_dock.attach();
		assertTrue("The closed dock's content stays displayed.", dockConversation().isAttached());
		assertEquals("A conversation in a closed dock offers nothing.", Set.of(), presentableNames());

		_page.attach();
		assertSame("The page is where the agent presents.", _pageChannel, ChatWindowOffers.presentable(subSession(), PANE, account()));

		_page.detach();
		assertEquals("A closed dock on another page offers nothing either.", Set.of(), presentableNames());
	}

	/**
	 * A dock opened on a page that does not show the conversation offers what its conversation
	 * offers, and closing it withdraws that again.
	 */
	public void testOpeningTheDockOffersItsConversation() {
		_dock.attach();

		_dock.setOpen(Map.of(ChatDockControl.ARG_OPEN, Boolean.TRUE));
		assertTrue(_dock.isOpen());
		assertSame("The open dock is where the agent presents.", _dockChannel, ChatWindowOffers.presentable(subSession(), PANE, account()));

		_dock.setOpen(Map.of(ChatDockControl.ARG_OPEN, Boolean.FALSE));
		assertFalse(_dock.isOpen());
		assertTrue("Closing hides the content, it does not drop it.", dockConversation().isAttached());
		assertEquals("Closing the dock withdraws what its conversation offers.", Set.of(), presentableNames());

		_dock.setOpen(Map.of(ChatDockControl.ARG_OPEN, Boolean.TRUE));
		assertSame("Opened again.", _dockChannel, ChatWindowOffers.presentable(subSession(), PANE, account()));

		_dock.detach();
		assertEquals("An open dock that is not displayed offers nothing.", Set.of(), presentableNames());
	}

	/**
	 * The content of a dock that fills the browser window is laid out as on a phone, whatever the
	 * window is, and otherwise as the window. The page behind follows the window in both cases, and so
	 * does a dialog opened from the dock.
	 */
	public void testDisplayClassOfContent() throws Exception {
		ReactWindowRegistry registry = _window.registry();
		String window = "dockWindow";
		DefaultViewContext page = new DefaultViewContext(
			new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry));
		DisplayClassModel windowDisplay = page.getDisplayClassModel();
		DisplayClass before = windowDisplay.getDisplayClass();
		List<ViewContext> contexts = new ArrayList<>();
		UIElement content = context -> {
			contexts.add(context);
			return new ReactControl(context, null, "TLText");
		};
		windowDisplay.setDisplayClass(DisplayClass.REGULAR);
		ChatDockControl dock = new ChatDockControl(page, page, (ChatDockElement.Config) parse(
			"<chat-dock xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + ChatDockElement.Config.class.getName() + "'/>"),
			List.of(content));
		try {
			dock.attach();
			ViewContext inDock = contexts.get(0);
			DisplayClassModel contentDisplay = inDock.getDisplayClassModel();
			assertEquals(DisplayClass.REGULAR, contentDisplay.getDisplayClass());

			dock.setFilling(Map.of(ChatDockControl.ARG_FILLING, Boolean.TRUE));
			assertEquals("The content of a dock filling the window.", DisplayClass.COMPACT,
				contentDisplay.getDisplayClass());
			assertEquals("The page behind it.", DisplayClass.REGULAR, page.getDisplayClassModel().getDisplayClass());
			assertSame("A context created within the dock, e.g. the frame of a tile stack.", contentDisplay,
				new DefaultViewContext(inDock).getDisplayClassModel());
			assertSame("A dialog opened from the dock lies over the window.", windowDisplay,
				new DefaultViewContext(inDock).withScope(DisplayClassModel.class, null).getDisplayClassModel());
			assertSame("What is shown in a window of its own.", windowDisplay,
				inDock.inWindow(page).getDisplayClassModel());

			dock.setFilling(Map.of(ChatDockControl.ARG_FILLING, Boolean.FALSE));
			assertEquals("The content of a card.", DisplayClass.REGULAR, contentDisplay.getDisplayClass());

			windowDisplay.setDisplayClass(DisplayClass.COMPACT);
			assertEquals("The content follows the window.", DisplayClass.COMPACT, contentDisplay.getDisplayClass());

			dock.detach();
			windowDisplay.setDisplayClass(DisplayClass.REGULAR);
			dock.attach();
			assertEquals("The window changed while the dock was not displayed.", DisplayClass.REGULAR,
				contentDisplay.getDisplayClass());
		} finally {
			dock.cleanupTree();
			windowDisplay.setDisplayClass(before);
		}
	}

	/** The conversation the dock frames. */
	private ChatConversationControl dockConversation() {
		List<ReactControl> children = _dock.displayedChildren();
		assertEquals(1, children.size());
		assertTrue("The dock's content is its conversation: " + children,
			children.get(0) instanceof ChatConversationControl);
		return (ChatConversationControl) children.get(0);
	}

	/** The account the conversations were built for, whose offers a run of that account reads. */
	private static Person account() {
		return PersonManager.getManager().getRoot();
	}

	private static Set<String> presentableNames() {
		return ChatWindowOffers.presentableNames(subSession(), account());
	}

	private static ConfigurationItem parse(String xml) throws Exception {
		return TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	private static TLSubSessionContext subSession() {
		return TLContextManager.getSubSession();
	}

	/**
	 * The services a chat conversation control needs, with a person manager for the window's login.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatDockContent.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ChatWindowService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE));
	}
}
