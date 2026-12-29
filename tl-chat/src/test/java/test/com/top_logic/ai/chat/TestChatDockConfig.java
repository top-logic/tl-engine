/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.chat.view.ChatDockElement.Config;
import com.top_logic.layout.view.list.DataListElement;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * The configuration surface of {@code <chat-dock/>}: its defaults and the content it frames.
 */
public class TestChatDockConfig extends TestCase {

	/** Unconfigured: a closed launcher with the chat glyph, observing no conversation yet. */
	public void testDefaults() {
		Config config = TypedConfiguration.newConfigItem(Config.class);
		assertNull("The conversation a dock observes is the page's to name.", config.getInput());
		assertTrue("The dock is a frame; it ships no content of its own.", config.getContent().isEmpty());
		assertNotNull("The launcher always has a glyph, configured or not.", config.getIcon());
		assertEquals("css:bi bi-chat-dots", config.getIcon().toEncodedForm());
		assertNull("Without a label the browser names the assistant itself.", config.getLabel());
		assertFalse("A dock starts closed: it exists so that the page stays visible.", config.getOpen());
		assertEquals("TLChatDock", config.getReactElement());
		assertNull("Without a width the panel takes the stylesheet's.", config.getWidth());
		assertNull("Without a height the panel takes the stylesheet's.", config.getHeight());
	}

	/** The size of the panel, in pixels or in percent of the browser window. */
	public void testSizeParses() throws Exception {
		Config config = parse("<chat-dock %s width='800px' height='70%%'/>");
		assertEquals("800px", config.getWidth().toString());
		assertEquals("70%", config.getHeight().toString());
	}

	/** An empty dock is a legitimate configuration, not a parse failure. */
	public void testEmptyDockParses() throws Exception {
		Config config = parse("<chat-dock %s/>");
		assertTrue(config.getContent().isEmpty());
		assertNull(config.getInput());
	}

	/**
	 * The dock reads the conversation it holds from its {@code input} channel, the channel the
	 * conversation inside it shows.
	 */
	public void testNestedChatParses() throws Exception {
		Config config = parse("<chat-dock %s input='dockSession' icon='css:bi bi-stars' open='true'>"
			+ "<label>Albert</label>"
			+ "<data-list selection='dockSession'><rows>all(`tl.ai.execution:AgentSession`)</rows></data-list>"
			+ "</chat-dock>");

		assertEquals("dockSession", config.getInput().getChannelName());
		assertEquals("css:bi bi-stars", config.getIcon().toEncodedForm());
		assertNotNull(config.getLabel());
		assertTrue(config.getOpen());
		assertEquals(1, config.getContent().size());
		assertEquals(DataListElement.class, config.getContent().get(0).getImplementationClass());
	}

	/** The content is the default container, so any element is written as a plain child. */
	public void testAnyElementIsContent() throws Exception {
		Config config = parse("<chat-dock %s>"
			+ "<data-list><rows>all(`tl.ai.execution:AgentSession`)</rows></data-list>"
			+ "</chat-dock>");
		assertEquals(DataListElement.class, config.getContent().get(0).getImplementationClass());
	}

	private static Config parse(String xml) throws Exception {
		String attributes = "xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + Config.class.getName() + "'";
		return (Config) TypedConfiguration.parse(CharacterContents.newContent(String.format(xml, attributes)));
	}

	/** Boots the module system so typed configuration resolves the nested element tags. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestChatDockConfig.class));
	}
}
