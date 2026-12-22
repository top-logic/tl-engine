/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.util;

import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.I18NConstants;

/**
 * Tests which messages {@link DistinctMessages} considers redundant.
 */
public class TestDistinctMessages extends TestCase {

	private static final ResKey REASON = ResKey.text("File not found.");

	/** A message with one argument. */
	private static final ResKey1 FAILED = literal("Import failed: {0}").asResKey1();

	private final DistinctMessages _messages =
		new DistinctMessages(key -> ResKeyUtil.getTranslation(key, Locale.ENGLISH));

	/** The same text is given once. */
	public void testSameText() {
		assertTrue(_messages.add(REASON));
		assertFalse(_messages.add(ResKey.text("File not found.")));
	}

	/** A message filled into one before it is redundant, whether as key or as text. */
	public void testArgument() {
		assertTrue(_messages.add(FAILED.fill(REASON)));
		assertFalse(_messages.add(REASON));

		assertTrue(_messages.add(FAILED.fill("No access.")));
		assertFalse(_messages.add(ResKey.text("No access.")));
	}

	/** The arguments of an argument, and the elements of a list, are redundant, too. */
	public void testNestedArgument() {
		ResKey inner = I18NConstants.JOIN__A_B.fill(REASON, ResKey.text("Try again."));
		assertTrue(_messages.add(FAILED.fill(inner)));
		assertFalse(_messages.add(inner));
		assertFalse(_messages.add(REASON));
		assertFalse(_messages.add(ResKey.text("Try again.")));

		assertTrue(_messages.add(FAILED.fill(List.of(ResKey.text("First."), ResKey.text("Second.")))));
		assertFalse(_messages.add(ResKey.text("Second.")));
	}

	/** A message whose text only happens to occur in another one is given. */
	public void testPartOfTheTextIsNoArgument() {
		assertTrue(_messages.add(ResKey.text("Import failed: File not found.")));
		assertTrue(_messages.add(REASON));
	}

	/** An argument the translation leaves out was not given. */
	public void testArgumentMissingInTheText() {
		assertTrue(_messages.add(literal("Import failed.").asResKey1().fill(REASON)));
		assertTrue(_messages.add(REASON));
	}

	/** A cause in front of the message naming it does not hide that message. */
	public void testOuterMessageAfterReason() {
		assertTrue(_messages.add(REASON));
		assertTrue(_messages.add(FAILED.fill(REASON)));
	}

	private static ResKey literal(String pattern) {
		return ResKey.builder().add(Locale.ENGLISH, pattern).build();
	}

	/** Suite providing the resources that fill the arguments into the messages. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestDistinctMessages.class, ResourcesModule.Module.INSTANCE));
	}

}
