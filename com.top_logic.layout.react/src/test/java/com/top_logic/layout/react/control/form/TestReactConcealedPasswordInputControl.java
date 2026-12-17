/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.protocol.PatchEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.state.PasswordInputState;
import com.top_logic.layout.react.state.TypingFieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that a {@link ReactConcealedPasswordInputControl} never tells the client the password,
 * neither the one held nor the one typed, and tells it when the password is removed.
 */
public class TestReactConcealedPasswordInputControl extends TestCase {

	/** The prefix the field model of the test "encrypts" a typed password with. */
	private static final String ENCRYPTED = "encrypted:";

	private static final String STORED = ENCRYPTED + "stored-4711";

	private CapturingQueue _queue;

	private AbstractFieldModel _model;

	private MappedFieldModel _input;

	private ReactConcealedPasswordInputControl _control;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new CapturingQueue();
		_model = new AbstractFieldModel(STORED);
		_input = new MappedFieldModel(_model,
			password -> password == null ? null : Boolean.TRUE,
			text -> text == null || ((String) text).isEmpty() ? null : ENCRYPTED + text);
		_control = new ReactConcealedPasswordInputControl(
			new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test")), _input);
		_control.write(new TagWriter(new StringWriter()));
		_queue.clear();
	}

	@Override
	protected void tearDown() throws Exception {
		_control = null;
		_input = null;
		_model = null;
		_queue = null;
		super.tearDown();
	}

	/**
	 * The client learns that a password is set, not the password.
	 */
	public void testConcealed() {
		assertNull(state(FieldState.VALUE__PROP));
		assertEquals(Boolean.TRUE, state(PasswordInputState.CONCEALED__PROP));
		assertFalse(_control.stateAsJSON().contains(STORED));
	}

	/**
	 * A typed password is always held back until the field is left, also where the field is asked
	 * to send it while typing.
	 */
	public void testSentOnBlur() {
		_control.setSendValueOnBlur(false);

		assertEquals(Boolean.TRUE, state(TypingFieldState.SEND_VALUE_ON_BLUR__PROP));
	}

	/**
	 * A typed password reaches the field model, but neither the state of the control nor a patch
	 * the client receives: the client goes on showing what the user typed.
	 */
	public void testTypedPasswordNotSentBack() {
		type("new-0815");

		assertEquals(ENCRYPTED + "new-0815", _model.getValue());
		assertEquals("", patches());
		assertFalse(_control.stateAsJSON().contains("new-0815"));
		assertEquals(Boolean.TRUE, state(PasswordInputState.CONCEALED__PROP));
	}

	/**
	 * The empty text removes the password, which the client is told, so that it does not show the
	 * mask any longer.
	 */
	public void testRemovedPasswordReported() {
		type("");

		assertNull(_model.getValue());
		assertTrue(patches(), patches().contains("\"" + PasswordInputState.CONCEALED__PROP + "\":false"));
	}

	/**
	 * A password set from elsewhere - by a command, for instance - is reported as concealed.
	 */
	public void testPasswordSetElsewhere() {
		_model.setValue(null);
		_queue.clear();

		_model.setValue(ENCRYPTED + "other");

		assertTrue(patches(), patches().contains("\"" + PasswordInputState.CONCEALED__PROP + "\":true"));
		assertFalse(patches().contains("other"));
	}

	/**
	 * A typed password reported back when it is stored - by a table storing an edited cell at once,
	 * for instance - is not sent to the client, which goes on showing what the user typed.
	 */
	public void testStoredPasswordNotReportedBack() {
		type("new-0815");

		_model.setValue(ENCRYPTED + "stored-again");

		assertEquals("", patches());
	}

	/**
	 * Leaving the edit mode tells the client again that a password is set, so that it drops what
	 * the user typed.
	 */
	public void testModeSwitchReportsConcealed() {
		type("new-0815");

		_model.setEditable(false);

		assertTrue(patches(), patches().contains("\"" + PasswordInputState.CONCEALED__PROP + "\":true"));
		assertFalse(patches().contains("new-0815"));
	}

	/**
	 * A field reporting the editability it keeps - a table row becoming changed by the first input,
	 * for instance - tells the client nothing, which goes on showing what the user typed.
	 */
	public void testKeptEditabilityNotReported() {
		type("new-0815");

		_input.onEditabilityChanged(_model, true);

		assertFalse(patches(), patches().contains(PasswordInputState.CONCEALED__PROP));
		assertFalse(patches(), patches().contains("\"" + FieldState.VALUE__PROP + "\""));
	}

	private void type(String text) {
		_control.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, text));
	}

	private Object state(String key) {
		return _control.scriptingScalarState().get(key);
	}

	/** The patches the control sent to the client, joined. */
	private String patches() {
		return _queue.events().stream()
			.filter(PatchEvent.class::isInstance)
			.map(PatchEvent.class::cast)
			.filter(patch -> patch.getControlId().equals(_control.getID()))
			.map(PatchEvent::getPatch)
			.collect(Collectors.joining());
	}

	/**
	 * An {@link SSEUpdateQueue} that captures enqueued events for assertions instead of flushing
	 * them to a connection.
	 */
	private static final class CapturingQueue extends SSEUpdateQueue {

		private final List<SSEEvent> _events = new ArrayList<>();

		@Override
		public void enqueue(SSEEvent event) {
			_events.add(event);
		}

		List<SSEEvent> events() {
			return _events;
		}

		void clear() {
			_events.clear();
		}
	}

	/**
	 * The test suite, started with the resource bundles the controls need.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestReactConcealedPasswordInputControl.class,
			ResourcesModule.Module.INSTANCE));
	}
}
