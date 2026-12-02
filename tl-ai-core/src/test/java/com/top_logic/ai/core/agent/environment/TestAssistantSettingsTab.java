/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.layout.view.ReferenceElement;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.element.TabBarElement;

/**
 * The settings dialog of an application with this module has the tab "Assistant", which edits the
 * {@link UserPreferences preferences} of the signed-in account.
 *
 * <p>
 * Reads the dialog's tabs and the tab's view the way the application does
 * ({@link ViewLoader#loadConfig(String)}), so the test also fails when the overlay stops merging
 * onto the tabs tl-layout-view ships.
 * </p>
 */
public class TestAssistantSettingsTab extends TestCase {

	/** The tabs of the settings dialog, with the overlays of every module. */
	private static final String SETTINGS_TABS = "/WEB-INF/views/settings-tabs.view.xml";

	/** The ID of the tab this module adds. */
	private static final String ASSISTANT = "assistant";

	/** The ID of the tab of tl-layout-view the assistant tab stands before. */
	private static final String CONNECTIONS = "connections";

	/** The tab stands after the account's own tabs and before the connected applications. */
	public void testTabIsContributed() throws Exception {
		List<String> ids = tabs().getTabs().stream().map(TabBarElement.TabConfig::getId).toList();

		assertTrue(ids.toString(), ids.contains(ASSISTANT));
		assertEquals(ids.toString(), ids.indexOf(CONNECTIONS) - 1, ids.indexOf(ASSISTANT));
		assertTrue(ids.toString(), ids.indexOf("account") < ids.indexOf(ASSISTANT));
	}

	/** The tab holds a form on the account with the preferences field and the dialog's Save. */
	public void testTabEditsThePreferences() throws Exception {
		TabBarElement.TabConfig tab = tabs().getTabs().stream()
			.filter(t -> ASSISTANT.equals(t.getId())).findFirst().orElseThrow();
		ReferenceElement.Config ref = search(tab, ReferenceElement.Config.class);
		assertNotNull("The tab embeds its view.", ref);

		ViewElement.Config view = ViewLoader.loadConfig(ref.getView().fullPath());
		FormElement.Config form = search(view, FormElement.Config.class);
		assertNotNull("The tab holds a form.", form);
		assertEquals("account", form.getInput().getChannelName());
		FieldElement.Config field = search(form, FieldElement.Config.class);
		assertEquals(UserPreferences.ATTRIBUTE, field.getAttribute());
		assertFalse("Save is the form's command.", form.getCommands().isEmpty());
	}

	private static TabBarElement.Config tabs() throws Exception {
		TabBarElement.Config tabs = search(ViewLoader.loadConfig(SETTINGS_TABS), TabBarElement.Config.class);
		assertNotNull("The settings dialog has its tab bar.", tabs);
		return tabs;
	}

	/**
	 * The first configuration of the given type in the tree below the given one, following only the
	 * properties that hold configurations.
	 */
	private static <T extends ConfigurationItem> T search(ConfigurationItem root, Class<T> type) {
		if (type.isInstance(root)) {
			return type.cast(root);
		}
		for (PropertyDescriptor property : root.descriptor().getProperties()) {
			switch (property.kind()) {
				case ITEM:
				case LIST:
				case ARRAY:
				case MAP: {
					T found = searchIn(root.value(property), type);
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

	private static <T extends ConfigurationItem> T searchIn(Object value, Class<T> type) {
		if (value instanceof ConfigurationItem item) {
			return search(item, type);
		}
		Collection<?> entries = value instanceof Map<?, ?> map ? map.values()
			: value instanceof Collection<?> collection ? collection : List.of();
		for (Object entry : entries) {
			T found = searchIn(entry, type);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** Boots the module system so that the views of every module on the class path are read. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestAssistantSettingsTab.class);
	}
}
