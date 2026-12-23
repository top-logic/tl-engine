/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.base.services.simpleajax.AbstractCssClassUpdate;
import com.top_logic.base.services.simpleajax.ClientAction;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.react.protocol.CssClassUpdate;
import com.top_logic.layout.react.protocol.SSEEvent;

/**
 * Test of {@link ReactServlet.SSEForwardingUpdateWriter}: the CSS classes of a control
 * reach the React client separated from each other.
 */
public class TestForwardedCssClassUpdate extends TestCase {

	private static final String ID = "c1";

	public void testClassesAreSeparated() {
		CssClassUpdate update = forward(cssClasses("is-control", null, "tl-info", "rf_keepInline"));

		assertEquals(ID, update.getElementId());
		assertEquals("is-control tl-info rf_keepInline", update.getCssClass());
	}

	public void testNoClasses() {
		assertEquals("", forward(cssClasses()).getCssClass());
	}

	private static AbstractCssClassUpdate cssClasses(String... cssClasses) {
		return new AbstractCssClassUpdate(ID) {
			@Override
			public void writeCssClassContent(DisplayContext context, Appendable out) throws IOException {
				for (String cssClass : cssClasses) {
					out.append(cssClass);
				}
			}
		};
	}

	/**
	 * The event the client receives for the given {@link AbstractCssClassUpdate}.
	 */
	private static CssClassUpdate forward(ClientAction action) {
		List<SSEEvent> events = new ArrayList<>();
		SSEUpdateQueue queue = new SSEUpdateQueue() {
			@Override
			public void enqueue(SSEEvent event) {
				events.add(event);
			}
		};
		new ReactServlet.SSEForwardingUpdateWriter(new DummyDisplayContext(), new TagWriter(), "UTF-8", null, queue).add(action);
		assertEquals(1, events.size());
		return (CssClassUpdate) events.get(0);
	}

}
