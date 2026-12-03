/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.layout.view.ReferenceElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.element.PanelElement;
import com.top_logic.layout.view.element.TabBarElement;

/**
 * The overlays of this module put the sign-in at MCP servers into the views of tl-layout-view: the
 * command "Sign in to service" beside "New token" in the connected applications, and the section
 * of the sign-ins in the administration. The dialog of the command loads.
 *
 * <p>
 * Reads the views the way the application does ({@link ViewLoader#loadConfig(String)}), so the test
 * fails when an overlay stops merging onto the ids tl-layout-view ships.
 * </p>
 */
public class TestMcpSignInViews extends TestCase {

	/** The connected applications in the settings dialog. */
	private static final String CONNECTIONS = "/WEB-INF/views/connections.view.xml";

	/** The administration. */
	private static final String ADMIN = "/WEB-INF/views/admin/admin.view.xml";

	/** The dialog of the command "Sign in to service". */
	private static final String SIGN_IN_DIALOG = "/WEB-INF/views/tl-ai-core/mcp-sign-in.view.xml";

	/** The command of the sign-in stands right after "New token", and "Revoke" stays. */
	public void testSignInCommandStandsBesideNewToken() throws Exception {
		PanelElement.Config panel = search(ViewLoader.loadConfig(CONNECTIONS), PanelElement.Config.class,
			p -> "connections".equals(p.getId()));
		assertNotNull("The connected applications have their panel.", panel);
		List<String> names = panel.getCommands().stream().map(ViewCommand.Config::getName).toList();

		assertEquals(names.toString(), names.indexOf("new-token") + 1, names.indexOf("sign-in-service"));
		assertTrue(names.toString(), names.contains("revoke"));
	}

	/**
	 * The dialog loads with the overlays of every module, and the token is a field of its form, so
	 * the token goes through the form object only.
	 */
	public void testDialogLoads() throws Exception {
		ConfigurationItem dialog = ViewLoader.loadConfig(SIGN_IN_DIALOG);
		FormElement.Config form = search(dialog, FormElement.Config.class, f -> true);
		assertNotNull("The dialog has a form.", form);
		assertNotNull("The token is a field of the form.",
			search(form, FieldElement.Config.class, f -> McpSignInWithTokenAction.TOKEN_ATTR.equals(f.getAttribute())));
	}

	/** The administration has the section of the sign-ins, and its view is a table of them. */
	public void testAdministrationHasTheSection() throws Exception {
		TabBarElement.Config sections = search(ViewLoader.loadConfig(ADMIN), TabBarElement.Config.class,
			t -> "sections".equals(t.getId()));
		assertNotNull("The administration has its sections.", sections);
		TabBarElement.TabConfig section = sections.getTabs().stream()
			.filter(tab -> "mcp-sign-ins".equals(tab.getId())).findFirst().orElse(null);
		assertNotNull("The section of the sign-ins is contributed.", section);

		ReferenceElement.Config ref = search(section, ReferenceElement.Config.class, r -> true);
		assertNotNull("The section embeds its view.", ref);
		assertNotNull(ViewLoader.loadConfig(ref.getView().fullPath()));
	}

	/**
	 * The first configuration of the given type in the tree below the given one that the given
	 * test accepts, following only the properties that hold configurations.
	 */
	private static <T extends ConfigurationItem> T search(ConfigurationItem root, Class<T> type,
			Predicate<? super T> test) {
		if (type.isInstance(root) && test.test(type.cast(root))) {
			return type.cast(root);
		}
		for (PropertyDescriptor property : root.descriptor().getProperties()) {
			switch (property.kind()) {
				case ITEM:
				case LIST:
				case ARRAY:
				case MAP: {
					T found = searchIn(root.value(property), type, test);
					if (found != null) {
						return found;
					}
					break;
				}
				default:
					break;
			}
		}
		return null;
	}

	private static <T extends ConfigurationItem> T searchIn(Object value, Class<T> type, Predicate<? super T> test) {
		if (value instanceof ConfigurationItem item) {
			return search(item, type, test);
		}
		Collection<?> entries = value instanceof Map<?, ?> map ? map.values()
			: value instanceof Collection<?> collection ? collection : List.of();
		for (Object entry : entries) {
			T found = searchIn(entry, type, test);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** Boots the module system so that the views of every module on the class path are read. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestMcpSignInViews.class);
	}
}
