/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import junit.framework.Test;

import test.com.top_logic.ComponentTestUtils;
import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.base.services.simpleajax.RequestLockFactory;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.form.component.PostCreateAction;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutStorage;
import com.top_logic.mig.html.layout.MainLayout;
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
 * A command of the classic UI shows a chat in the Albert tab: the {@code <showComponent>} action
 * that a command starting a chat with {@code chatStart} runs, targeting the shipped component
 * {@code tl-chat/chat/agent.xml#AgentContent}, gives the component the chat as its model and switches
 * to the tab.
 *
 * <p>
 * The component is a {@link ReactViewComponent}, which has no security of its own: the tab it lies
 * in decides whether it may show the chat. Its {@code <model-channel>} hands the model to the view,
 * see {@link TestModelChannelBinding}.
 * </p>
 */
public class TestAlbertTabShowsAChat extends BasicTestCase {

	private static final String MAIN_LAYOUT = "test-model-channel/main.layout.xml";

	private static final ComponentName AGENT_CONTENT = ComponentName.newName("tl-chat/chat/agent.xml", "AgentContent");

	/** The action of the command that starts a chat, as an application configures it. */
	private static final String SHOW_CHAT = "<showComponent"
		+ " xmlns:config='http://www.top-logic.com/ns/config/6.0'"
		+ " config:interface='" + PostCreateAction.ShowComponent.Config.class.getName() + "'>"
		+ "<input/>"
		+ "<global-target name='" + AGENT_CONTENT + "'/>"
		+ "</showComponent>";

	private Person _previous;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_previous = TLContextManager.getSubSession().getPerson();
		TLContextManager.getSubSession().setPerson(PersonManager.getManager().getRoot());
	}

	@Override
	protected void tearDown() throws Exception {
		TLContextManager.getSubSession().setPerson(_previous);
		super.tearDown();
	}

	/**
	 * The action run on another tab with a started chat shows the Albert tab with that chat.
	 */
	public void testShowComponentOpensTheTabWithTheChat() throws Exception {
		MainLayout main = ComponentTestUtils.createMainLayout(MAIN_LAYOUT);
		LayoutComponent start = main.getComponentByName(ComponentName.newName(MAIN_LAYOUT, "start"));
		LayoutComponent agent = main.getComponentByName(AGENT_CONTENT);
		assertNotNull(start);
		assertTrue(agent instanceof ReactViewComponent);
		assertTrue("The first tab is shown.", start.isVisible());
		assertFalse("The Albert tab is not shown.", agent.isVisible());

		TLObject chat = ChatHistoryService.createSession("Started by a command", PersonManager.getManager().getRoot());
		HistoryUtils.updateSessionRevision();
		PostCreateAction showChat = TypedConfigUtil.createInstance(
			(PostCreateAction.ShowComponent.Config) TypedConfiguration.parse(CharacterContents.newContent(SHOW_CHAT)));

		showChat.handleNew(start, chat);

		assertSame("The component shows the chat.", chat, agent.getModel());
		assertTrue("The Albert tab is shown.", agent.isVisible());
		assertFalse(start.isVisible());
	}

	/** The suite, on the services a layout and a stored chat need. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(TestAlbertTabShowsAChat.class,
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				SecurityObjectProviderManager.Module.INSTANCE,
				CommandHandlerFactory.Module.INSTANCE,
				RequestLockFactory.Module.INSTANCE,
				SecurityComponentCache.Module.INSTANCE,
				BoundHelper.Module.INSTANCE,
				LayoutStorage.Module.INSTANCE));
	}
}
