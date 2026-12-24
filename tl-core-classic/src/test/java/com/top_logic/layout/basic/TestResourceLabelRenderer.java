/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.Renderer;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.mig.html.HTMLConstants;

/**
 * Test for {@link ResourceLabelRenderer}.
 */
@SuppressWarnings("javadoc")
public class TestResourceLabelRenderer extends TestCase {

	public void testLabel() throws IOException {
		assertSameOutput("a < b");
		assertSameOutput(Integer.valueOf(42));
		assertEquals("a &lt; b", render(ResourceLabelRenderer.INSTANCE, "a < b"));
	}

	public void testEmpty() throws IOException {
		assertEquals("", render(ResourceLabelRenderer.INSTANCE, null));
		assertSameOutput("");
		assertSameOutput(Collections.emptyList());
	}

	public void testCollection() throws IOException {
		assertSameOutput(Arrays.asList("a", "b", Integer.valueOf(3)));
	}

	public void testFragment() throws IOException {
		HTMLFragment fragment = (context, out) -> {
			out.beginTag(HTMLConstants.BOLD);
			out.writeText("x");
			out.endTag(HTMLConstants.BOLD);
		};
		assertEquals("<b>x</b>", render(ResourceLabelRenderer.INSTANCE, fragment));
	}

	/** Without link and context menu, the output is the one of the {@link ResourceRenderer}. */
	private void assertSameOutput(Object value) throws IOException {
		assertEquals(render(ResourceRenderer.NO_LINK_INSTANCE, value), render(ResourceLabelRenderer.INSTANCE, value));
	}

	private static String render(Renderer<Object> renderer, Object value) throws IOException {
		TagWriter out = new TagWriter();
		renderer.write(DummyDisplayContext.newInstance(), out, value);
		return out.toString();
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestResourceLabelRenderer.class,
			LabelProviderService.Module.INSTANCE, ThemeFactory.Module.INSTANCE));
	}

}
