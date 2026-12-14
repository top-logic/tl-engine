/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ViewMessages;

/**
 * Tests the messages {@link ViewMessages} shows to the user.
 */
public class TestViewMessages extends TestCase {

	/**
	 * Tests that the details of an error are shown below its message, which has no placeholder for
	 * them.
	 */
	public void testErrorWithDetails() throws IOException {
		List<HTMLFragment> errors = new ArrayList<>();

		ViewMessages.error(context(errors), ResKey.text("The object cannot be displayed."),
			ResKey.text("There is no view."));

		assertEquals(1, errors.size());
		TagWriter out = new TagWriter();
		errors.get(0).write(new DummyDisplayContext(), out);
		String html = out.toString();
		int message = html.indexOf("The object cannot be displayed.");
		assertTrue("The message is shown: " + html, message >= 0);
		assertTrue("The details are shown below the message: " + html, html.indexOf("There is no view.") > message);
	}

	/** A context adding the errors it is asked to show to the given list. */
	private static ReactContext context(List<HTMLFragment> errors) {
		ErrorSink sink = new ErrorSink() {
			@Override
			public void showError(HTMLFragment content) {
				errors.add(content);
			}

			@Override
			public void showWarning(HTMLFragment content) {
				fail("Not a warning.");
			}

			@Override
			public void showInfo(HTMLFragment content) {
				fail("Not an info.");
			}
		};
		return new ForwardingReactContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"))) {
			@Override
			public ErrorSink getErrorSink() {
				return sink;
			}
		};
	}

	/** Suite providing the resources the messages are resolved with. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestViewMessages.class, ResourcesModule.Module.INSTANCE));
	}

}
