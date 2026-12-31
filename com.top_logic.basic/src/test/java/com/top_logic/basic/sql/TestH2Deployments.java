/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sql;

import java.io.FileInputStream;
import java.io.InputStream;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import junit.framework.TestCase;

import com.top_logic.basic.core.workspace.ModuleLayoutConstants;
import com.top_logic.basic.xml.DOMUtil;

/**
 * Test of the shipped configurations opening an H2 database: a database file can be moved between
 * an installation (<code>db-h2.xml</code>) and a development deployment
 * (<code>devel-h2.xml</code>), because both open it as the same user.
 */
public class TestH2Deployments extends TestCase {

	private static final String H2_USER = "%H2_USER%";

	/** H2 stores the user in the database file, so both files must have the same default. */
	public void testSameUser() throws Exception {
		String expected = "${env:h2_user:toplogic}";
		assertEquals(expected, alias("db-h2.xml", H2_USER));
		assertEquals(expected, alias("devel-h2.xml", H2_USER));
	}

	private static String alias(String configFile, String name) throws Exception {
		Document document;
		try (InputStream in = new FileInputStream(ModuleLayoutConstants.WEBAPP_DIR + "/WEB-INF/conf/" + configFile)) {
			document = DOMUtil.parseStripped(in);
		}
		NodeList entries = document.getElementsByTagName("entry");
		for (int n = 0; n < entries.getLength(); n++) {
			Element entry = (Element) entries.item(n);
			if (name.equals(entry.getAttribute("name"))) {
				return entry.getAttribute("value");
			}
		}
		fail("No alias '" + name + "' in '" + configFile + "'.");
		return null;
	}

}
