/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic.contextmenu;

import java.util.Collections;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.layout.basic.ResourceRenderer;
import com.top_logic.layout.basic.contextmenu.config.ContextMenuCommandsProvider;
import com.top_logic.layout.basic.contextmenu.config.ContextMenuService;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.CommandHandlerFactory;

/**
 * Test for {@link ContextMenuService}.
 */
@SuppressWarnings("javadoc")
public class TestContextMenuService extends TestCase {

	private static final String CONTEXT_MENUS =
		"<context-menus>"
			+ "<context-menu kind='CODE' type='java.lang.Number'>"
			+ "<command id='testContextMenu' class='com.top_logic.tool.boundsec.commandhandlers.GotoHandler'/>"
			+ "</context-menu>"
			+ "</context-menus>";

	/** The commands are found for subclasses of the configured type. */
	public void testCommands() throws ConfigurationException {
		InstantiationContext context = new DefaultInstantiationContext(TestContextMenuService.class);
		ContextMenuService.Config config = read(ContextMenuService.Config.class, context, "");
		context.checkErrors();

		ContextMenuCommandsProvider service = new ContextMenuService(context, config);
		context.checkErrors();

		List<CommandHandler> commands = service.getContextCommands(Integer.valueOf(42));
		assertEquals(1, commands.size());
		assertEquals("testContextMenu", commands.get(0).getID());
		assertTrue(service.hasContextMenuCommands(Integer.valueOf(42)));

		assertFalse(service.hasContextMenuCommands("other"));
		assertFalse(service.hasContextMenuCommands(null));
	}

	/** Context menus configured at the wrong service are reported when reading the configuration. */
	public void testErrorForContextMenusAtLabelProviderService() {
		BufferingProtocol log = new BufferingProtocol();
		String message;
		try {
			read(LabelProviderService.Config.class, new DefaultInstantiationContext(log),
				"<default-provider class='com.top_logic.mig.html.DefaultResourceProvider'/>");
			message = String.join("\n", log.getErrors());
		} catch (ConfigurationException | RuntimeException ex) {
			message = ex.getMessage() + log.getErrors();
		}
		assertTrue(message, message.contains("context-menus"));
		assertTrue(message, message.contains(LabelProviderService.class.getName()));
	}

	/** The classic UI displays an object with its link and context menu. */
	public void testDefaultRenderer() {
		assertEquals(ResourceRenderer.class, LabelProviderService.getInstance().getRenderer(new Object()).getClass());
	}

	private <T extends ConfigurationItem> T read(Class<T> type,
			InstantiationContext context, String other) throws ConfigurationException {
		@SuppressWarnings("unchecked")
		T result = (T) new ConfigurationReader(context,
			Collections.singletonMap("config", TypedConfiguration.getConfigurationDescriptor(type)))
				.setSource(CharacterContents.newContent("<config>" + other + CONTEXT_MENUS + "</config>"))
				.read();
		return result;
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestContextMenuService.class,
			LabelProviderService.Module.INSTANCE, CommandHandlerFactory.Module.INSTANCE));
	}

}
