/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.form.TextInputControlProvider;

/**
 * The names of the chats in the view "Sessions" of the administration.
 *
 * <p>
 * The name of a chat is the text of its user or of a model: the view names its invisible characters, so
 * that a name cannot pretend to be another one.
 * </p>
 */
public class TestSessionsView extends TestCase {

	private static final String VIEW = "/WEB-INF/views/tl-ai-core/admin/activity/sessions.view.xml";

	/** Name and title in the table, and the name in the detail. */
	public void testNamesMarkInvisibleCharacters() throws Exception {
		ConfigurationItem view = ViewLoader.loadConfig(VIEW);
		assertNotNull(view);

		Element root = DOMUtil.parseStripped(FileManager.getInstance().getStream(VIEW)).getDocumentElement();
		Element table = (Element) root.getElementsByTagName("table").item(0);
		assertEquals(List.of("displayName", "title"), marked(table, "column"));
		assertEquals(List.of("displayName"), marked(root, "field"));
	}

	/** The attributes shown by elements of the given tag that name the invisible characters. */
	private static List<String> marked(Element parent, String tag) {
		List<String> result = new ArrayList<>();
		NodeList elements = parent.getElementsByTagName(tag);
		for (int n = 0; n < elements.getLength(); n++) {
			Element element = (Element) elements.item(n);
			NodeList content = element.getElementsByTagName("*");
			for (int i = 0; i < content.getLength(); i++) {
				String mark = ((Element) content.item(i)).getAttribute(TextInputControlProvider.Config.MARK_INVISIBLE);
				if (Boolean.parseBoolean(mark)) {
					result.add(element.getAttribute("attribute"));
				}
			}
		}
		return result;
	}

	/** Boots the module system so that the view is loaded with the overlays of every module. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestSessionsView.class);
	}
}
