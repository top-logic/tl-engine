/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.chat.view.ChatScopeElement;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.mig.html.layout.LayoutStorage;

/**
 * The Albert tab opens the chats started for the chat its view shows, on the channel its view
 * declares: the layout of the tab and the view name the same chat and channel.
 *
 * @see TestFollowChatBinding
 */
public class TestAlbertTabFollowsChats extends BasicTestCase {

	/** The layout of the tab names the chat and a channel of the view it displays. */
	public void testLayoutMatchesView() throws Exception {
		ReactViewComponent.Config component = (ReactViewComponent.Config) LayoutStorage.getInstance()
			.getOrCreateLayoutConfig(ThemeFactory.getTheme(), null, "tl-chat/chat/agent.xml");
		List<FollowChatBinding.Config> bindings = component.getViewBindings().stream()
			.filter(FollowChatBinding.Config.class::isInstance)
			.map(FollowChatBinding.Config.class::cast)
			.toList();
		assertEquals(1, bindings.size());
		FollowChatBinding.Config binding = bindings.get(0);

		ViewElement.Config view = ViewLoader.loadConfig(component.getView().fullPath());
		assertEquals(((ChatScopeElement.Config) view.getContent()).getChatId(), binding.getChatId());
		String channel = binding.getChannel().getChannelName();
		assertTrue("No channel '" + channel + "' in the view.",
			view.getChannels().stream().anyMatch(declared -> channel.equals(declared.getName())));
	}

	/**
	 * The test with the services that load layouts.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestAlbertTabFollowsChats.class, LayoutStorage.Module.INSTANCE));
	}
}
