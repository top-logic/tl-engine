/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.util.Resources;

/**
 * Test of {@link ChatTitles}.
 */
public class TestChatTitles extends TestCase {

	/** A chat is named after the start of its first message, in one line. */
	public void testProvisional() {
		assertEquals("a b c", ChatTitles.provisional(" a\n b \t c "));
		assertEquals("x".repeat(72), ChatTitles.provisional("x".repeat(72)));
		assertEquals("x".repeat(72) + "\u2026", ChatTitles.provisional("x".repeat(100)));
	}

	/** A character of two code units is not cut in the middle. */
	public void testProvisionalKeepsCharactersWhole() {
		assertEquals("x".repeat(71) + "\u2026", ChatTitles.provisional("x".repeat(71) + "\ud83d\ude00" + "y"));
	}

	/** A reference stands as the name of its source, not as the element it travels as. */
	public void testProvisionalNamesReferences() {
		assertEquals("Shorten Terms & \"More\" 2.1 please",
			ChatTitles.provisional("Shorten <quote label=\"Terms &amp; &quot;More&quot;\" ref=\"T:1\" location=\"2.1\">"
				+ "A long\npassage</quote> please"));
		assertEquals("T:$1", ChatTitles.provisional("<quote ref=\"T:$1\">passage</quote>"));
	}

	/** What a page puts in front of the message is not what the user said. */
	public void testProvisionalLeavesOutTheContext() {
		assertEquals("Hello", ChatTitles.provisional("<context>page 3\nrow 4</context>\nHello"));
	}

	/** A message without words is named by what it has. */
	public void testProvisionalOfFilesOnly() {
		String label = Resources.getInstance().getString(I18NConstants.TITLE_ATTACHMENT_ONLY);
		assertEquals(label, ChatTitles.provisional(""));
		assertEquals(label, ChatTitles.provisional(null));
	}

	/** Of the answer of a model, the bare title is left. */
	public void testFormulated() {
		assertEquals("Open invoices", ChatTitles.formulated("Open invoices"));
		assertEquals("Open invoices", ChatTitles.formulated("  \"Open invoices.\"\n"));
		assertEquals("Open invoices", ChatTitles.formulated("\u00bbOpen invoices\u00ab."));
		assertEquals("Open invoices", ChatTitles.formulated("# **Open invoices**"));
		assertEquals("Open invoices", ChatTitles.formulated("Here is the title:\n\n`Open  invoices`"));
		assertEquals("Open invoices", ChatTitles.formulated("Open invoices\n\nI chose this because ..."));
		assertEquals("Why is \"foo\" slow?", ChatTitles.formulated("Why is \"foo\" slow?"));
	}

	/** What cannot be a title is none. */
	public void testNotFormulated() {
		assertNull(ChatTitles.formulated(null));
		assertNull(ChatTitles.formulated(" \n "));
		assertNull(ChatTitles.formulated("\"\""));
		assertNull(ChatTitles.formulated("..."));
		assertNull(ChatTitles.formulated("Title:\nOpen invoices"));
		assertNull(ChatTitles.formulated("There are three open invoices, and two of them have been overdue since March."
			+ " Shall I go on?"));
	}

	/** The suite, with the texts of the application. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestChatTitles.class, ResourcesModule.Module.INSTANCE));
	}

}
