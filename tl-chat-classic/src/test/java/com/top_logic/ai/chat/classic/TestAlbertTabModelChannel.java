/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.chat.view.ChatConversationElement;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.mig.html.layout.LayoutStorage;

/**
 * The Albert tab connects the model of its component with the channel its view shows the open chat
 * on: the layout of the tab and the view name the same channel.
 *
 * @see TestModelChannelBinding
 */
public class TestAlbertTabModelChannel extends BasicTestCase {

	/** The layout of the tab names a channel of the view that a conversation of the view shows. */
	public void testLayoutMatchesView() throws Exception {
		ReactViewComponent.Config component = (ReactViewComponent.Config) LayoutStorage.getInstance()
			.getOrCreateLayoutConfig(ThemeFactory.getTheme(), null, "tl-chat/chat/agent.xml");
		List<ModelChannelBinding.Config> bindings = component.getViewBindings().stream()
			.filter(ModelChannelBinding.Config.class::isInstance)
			.map(ModelChannelBinding.Config.class::cast)
			.toList();
		assertEquals(1, bindings.size());
		String channel = bindings.get(0).getChannel().getChannelName();

		ViewElement.Config view = ViewLoader.loadConfig(component.getView().fullPath());
		assertTrue("No channel '" + channel + "' in the view.",
			view.getChannels().stream().anyMatch(declared -> channel.equals(declared.getName())));
		assertTrue("No conversation of the view shows the channel '" + channel + "'.",
			showsChannel(view.getContent(), channel));
	}

	private static boolean showsChannel(Object config, String channel) {
		if (config instanceof ChatConversationElement.Config conversation) {
			return channel.equals(conversation.getInput().getChannelName());
		}
		if (config instanceof ConfigurationItem item) {
			for (PropertyDescriptor property : item.descriptor().getProperties()) {
				Object value = item.value(property);
				Collection<?> values = value instanceof Collection<?> list ? list : Collections.singleton(value);
				for (Object entry : values) {
					if (entry instanceof ConfigurationItem && showsChannel(entry, channel)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/**
	 * The test with the services that load layouts.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestAlbertTabModelChannel.class, LayoutStorage.Module.INSTANCE));
	}
}
