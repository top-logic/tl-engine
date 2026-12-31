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

import com.top_logic.base.security.util.CryptSupport;
import com.top_logic.base.security.util.Password;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.MappedFieldModel;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.scripting.ScriptRecorder;
import com.top_logic.layout.react.scripting.ScriptingSession;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a {@link PasswordInputControlProvider} and a {@link PasswordValueControlProvider}
 * record the input of a password, as e.g. a script logging in needs it, unless they are configured
 * as {@link PasswordInputConfig#getBrowserOnly() browser only}.
 */
public class TestPasswordInputRecording extends TestCase {

	private static final String PASSWORD = "pwd-4711";

	private static final Class<? extends PasswordInputConfig> PLAIN = PasswordInputControlProvider.Config.class;

	private static final Class<? extends PasswordInputConfig> ENCRYPTED = PasswordValueControlProvider.Config.class;

	/** By default, a password held as plain text is recorded, and the replay enters it. */
	public void testAccountPasswordIsRecorded() {
		checkRecorded(PLAIN);
	}

	/** By default, an encrypted password is recorded, and the replay enters it. */
	public void testEncryptedPasswordIsRecorded() {
		checkRecorded(ENCRYPTED);
	}

	/** With the option, a password held as plain text is taken from the browser only. */
	public void testBrowserOnly() {
		checkBrowserOnly(PLAIN);
	}

	/** With the option, an encrypted password is taken from the browser only. */
	public void testEncryptedBrowserOnly() {
		checkBrowserOnly(ENCRYPTED);
	}

	private static void checkRecorded(Class<? extends PasswordInputConfig> type) {
		ScriptRecorder recorder = enterPassword(field(type, false));

		assertEquals(1, recorder.steps().size());
		assertTrue(recorder.steps().toString().contains(PASSWORD));

		ReactFormFieldControl replayed = field(type, false);
		ScriptingSession.forRoot(replayed).replay(recorder.steps().get(0));
		assertEntered(replayed);
	}

	private static void checkBrowserOnly(Class<? extends PasswordInputConfig> type) {
		ReactFormFieldControl field = field(type, true);
		assertFalse(field.scriptingCommands().contains(ReactFormFieldControl.CMD_VALUE_CHANGED));
		try {
			field.executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
				Map.of(FieldValueArguments.VALUE, "of-an-agent"));
			fail("Input of an agent taken.");
		} catch (TopLogicException ex) {
			assertNull(field.getFieldModel().getValue());
		}

		assertEquals(0, enterPassword(field).steps().size());
		assertEntered(field);
	}

	private static void assertEntered(ReactFormFieldControl field) {
		FieldModel model = field.getFieldModel();
		if (model instanceof MappedFieldModel mapped) {
			assertEquals(PASSWORD, ((Password) mapped.getDelegate().getValue()).decrypt());
		} else {
			assertEquals(PASSWORD, model.getValue());
		}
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

	private static ReactFormFieldControl field(Class<? extends PasswordInputConfig> type, boolean browserOnly) {
		PasswordInputConfig config = TypedConfiguration.newConfigItem(type);
		if (browserOnly) {
			config.update(config.descriptor().getProperty(PasswordInputConfig.BROWSER_ONLY), Boolean.TRUE);
		}
		ReactFieldControlProvider provider = (ReactFieldControlProvider) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance((PolymorphicConfiguration<?>) config);
		return (ReactFormFieldControl) provider.createControl(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")), null,
			new AbstractFieldModel(null));
	}

	/** The test suite. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestPasswordInputRecording.class, ResourcesModule.Module.INSTANCE,
				CryptSupport.Module.INSTANCE));
	}
}
