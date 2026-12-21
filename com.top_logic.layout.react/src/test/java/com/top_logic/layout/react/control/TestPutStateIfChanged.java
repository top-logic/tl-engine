/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.protocol.PatchEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that {@link ReactControl#putStateIfChanged(String, Object)} sends a value only where it
 * differs from the state.
 */
public class TestPutStateIfChanged extends TestCase {

	private final List<String> _patches = new ArrayList<>();

	private StateControl _control;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		SSEUpdateQueue queue = new SSEUpdateQueue() {
			@Override
			public void enqueue(SSEEvent event) {
				if (event instanceof PatchEvent patch) {
					_patches.add(patch.getPatch());
				}
				super.enqueue(event);
			}
		};
		_control = new StateControl(new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test")));
		_control.write(new TagWriter());
	}

	/** A value the state does not hold yet is sent, an equal one again is not. */
	public void testEqualValueIsNotSent() {
		_control.putIfChanged("dirty", Boolean.TRUE);
		_control.putIfChanged("dirty", Boolean.TRUE);

		assertEquals(List.of("{\"dirty\":true}"), _patches);
	}

	/** A changed value is sent. */
	public void testChangedValueIsSent() {
		_control.putIfChanged("error", "a");
		_control.putIfChanged("error", null);
		_control.putIfChanged("error", null);

		assertEquals(List.of("{\"error\":\"a\"}", "{\"error\":null}"), _patches);
	}

	/** Hiding a control that is hidden already sends nothing. */
	public void testHiddenAgain() {
		_control.setHidden(true);
		_control.setHidden(true);
		_control.setHidden(false);

		assertEquals(List.of("{\"hidden\":true}", "{\"hidden\":false}"), _patches);
	}

	/**
	 * A {@link ReactControl} whose state a test sets.
	 */
	private static final class StateControl extends ReactControl {

		StateControl(DefaultReactContext context) {
			super(context, null, "TLPanel");
		}

		void putIfChanged(String key, Object value) {
			putStateIfChanged(key, value);
		}
	}

}
