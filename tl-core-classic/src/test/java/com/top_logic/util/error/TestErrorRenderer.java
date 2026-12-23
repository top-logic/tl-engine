/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.error;

import java.io.IOException;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.I18NConstants;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DummyControlScope;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Tests which causes the {@link ErrorRenderer} lists in the error dialog, whose title is the message
 * of the failure itself.
 */
public class TestErrorRenderer extends TestCase {

	/** A cause the title does not name is listed. */
	public void testCauseIsListed() throws IOException {
		String html = render(new TopLogicException(ResKey.text("Import failed."),
			new TopLogicException(ResKey.text("First problem."))));

		assertTrue(html, html.contains("First problem."));
	}

	/** A cause the title names is not listed, a further one is. */
	public void testReasonInTitleIsNotRepeated() throws IOException {
		TopLogicException reason = new TopLogicException(ResKey.text("First problem."),
			new IllegalStateException("Second problem."));
		String html = render(new TopLogicException(
			I18NConstants.JOIN__A_B.fill(ResKey.text("Import failed."), reason.getErrorKey()), reason));

		assertFalse(html, html.contains("First problem."));
		assertTrue(html, html.contains("Second problem."));
	}

	private static String render(TopLogicException failure) throws IOException {
		TagWriter out = new TagWriter();
		new ErrorRenderer(null, null).write(DummyDisplayContext.forScope(new DummyControlScope()), out,
			HandlerResult.error(failure));
		return out.toString();
	}

	/** Suite providing the resources the messages are resolved with. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestErrorRenderer.class, ResourcesModule.Module.INSTANCE));
	}

}
