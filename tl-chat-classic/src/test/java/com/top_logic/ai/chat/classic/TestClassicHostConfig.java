/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import java.util.Map;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.gui.JSFileCompiler;
import com.top_logic.layout.react.resource.ClientResources;
import com.top_logic.layout.react.resource.ModuleScriptConfig;
import com.top_logic.layout.react.resource.ResourceConfig;
import com.top_logic.layout.react.resource.StyleSheetConfig;

/**
 * What a classic application gets from this module with no configuration of its own: the
 * configuration of this module and of everything below it, as a host that only adds the
 * dependency loads it.
 */
public class TestClassicHostConfig extends TestCase {

	private static final String LAYOUT_SERVLET = "/servlet/LayoutServlet";

	/**
	 * The start and login pages are the classic ones of tl-core, not the {@code /view/} pages
	 * tl-layout-view sets (workaround E5).
	 */
	public void testClassicApplicationPages() {
		ApplicationPages.Config pages = ApplicationPages.getInstance();

		assertEquals(LAYOUT_SERVLET, pages.getStartPage());
		assertEquals(LAYOUT_SERVLET, pages.getLoginPage());
		assertEquals(LAYOUT_SERVLET, pages.getLoginRetrySSOPage());
		assertEquals(LAYOUT_SERVLET, pages.getLogoutPage());
		assertEquals("/jsp/main/LoginErrorPage_unknownAccount.jsp", pages.getUnknownAccountPage());
	}

	/**
	 * The client bundle of the chat is registered by tl-chat, so the Albert tab can render its
	 * controls.
	 */
	public void testChatBundleRegistered() throws Exception {
		ClientResources.Config config = (ClientResources.Config) ApplicationConfig.getInstance()
			.getServiceConfiguration(ClientResources.class);
		Map<String, ResourceConfig> byName = config.getResources().stream()
			.collect(Collectors.toMap(ResourceConfig::getName, r -> r));

		ResourceConfig script = byName.get("tl-react-agent-chat");
		assertTrue("chat bundle not registered: " + byName.keySet(), script instanceof ModuleScriptConfig);
		assertEquals("/script/tl-chat-ui.js", ((ModuleScriptConfig) script).getResource());

		ResourceConfig css = byName.get("tl-react-agent-chat-css");
		assertTrue("chat stylesheet not registered: " + byName.keySet(), css instanceof StyleSheetConfig);
		assertEquals("/script/tl-chat-ui.css", ((StyleSheetConfig) css).getResource());
	}

	/**
	 * The import map entries of the React view layer are contributed to the import map of the
	 * classic page (workaround E3), since Firefox ignores an import map the bridge adds later
	 * (#30508).
	 */
	public void testReactImportMapContributed() throws Exception {
		// The service configuration is typed by FileCompiler, the super class of JSFileCompiler.
		ConfigurationItem item = ApplicationConfig.getInstance().getServiceConfiguration(JSFileCompiler.class);
		JSFileCompiler.Config config = (JSFileCompiler.Config) item;

		assertTrue("React import map not contributed: " + config.getImportMapContributions(),
			config.getImportMapContributions().stream()
				.map(PolymorphicConfiguration::getImplementationClass)
				.anyMatch(ReactImportMapContribution.class::equals));
	}

	/** Loads the module's assembled configuration around the test. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestClassicHostConfig.class);
	}
}
