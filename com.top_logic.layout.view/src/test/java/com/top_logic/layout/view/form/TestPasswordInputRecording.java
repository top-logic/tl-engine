/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.scripting.ScriptRecorder;
import com.top_logic.layout.react.scripting.ScriptingSession;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that a {@link PasswordInputControlProvider} records the input of a password, as e.g. a
 * script logging in needs it, unless it is configured as
 * {@link PasswordInputControlProvider.Config#getBrowserOnly() browser only}.
 */
public class TestPasswordInputRecording extends TestCase {

	private static final String PASSWORD = "pwd-4711";

	/** By default, the password is recorded, and the replay enters it. */
	public void testAccountPasswordIsRecorded() {
		ScriptRecorder recorder = enterPassword(field(false));

		assertEquals(1, recorder.steps().size());
		assertTrue(recorder.steps().toString().contains(PASSWORD));

		ReactFormFieldControl replayed = field(false);
		ScriptingSession.forRoot(replayed).replay(recorder.steps().get(0));
		assertEquals(PASSWORD, replayed.getFieldModel().getValue());
	}

	/** A field that takes its value from the browser only is not recorded, but takes the value. */
	public void testBrowserOnlyIsNotRecorded() {
		ReactFormFieldControl field = field(true);
		ScriptRecorder recorder = enterPassword(field);

		assertEquals(0, recorder.steps().size());
		assertEquals(PASSWORD, field.getFieldModel().getValue());
	}

	private static ScriptRecorder enterPassword(ReactFormFieldControl field) {
		Map<String, Object> arguments = Map.of(FieldValueArguments.VALUE, PASSWORD);
		ScriptRecorder recorder = new ScriptRecorder();
		recorder.start();
		recorder.capture(field, field, ReactFormFieldControl.CMD_VALUE_CHANGED, arguments);
		field.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, arguments);
		recorder.stop();
		return recorder;
	}

	private static ReactFormFieldControl field(boolean browserOnly) {
		PasswordInputControlProvider.Config config =
			TypedConfiguration.newConfigItem(PasswordInputControlProvider.Config.class);
		if (browserOnly) {
			config.update(config.descriptor().getProperty(PasswordInputControlProvider.Config.BROWSER_ONLY),
				Boolean.TRUE);
		}
		ReactFieldControlProvider provider = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
		return (ReactFormFieldControl) provider.createControl(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")), null,
			new AbstractFieldModel(null));
	}

	/** The test suite. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestPasswordInputRecording.class, ResourcesModule.Module.INSTANCE));
	}
}
