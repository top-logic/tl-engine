/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.encryption.SecureRandomService;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactAlertControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactPasswordInputControl;
import com.top_logic.layout.react.protocol.CopyTextEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.scripting.ScriptRecorder;
import com.top_logic.layout.react.scripting.ScriptingSession;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the dialog <code>admin/system/set-secret.view.xml</code>: generating a value, copying the
 * content of the input, and the hint shown while the input holds a generated value.
 */
public class TestSetSecretDialog extends AbstractModelAccessTest {

	private static final String VIEW = "admin/system/set-secret.view.xml";

	private static final ChannelRef SECRET = new ChannelRef("secret");

	/** The images telling the buttons apart, whatever the language of the test. */
	private static final String GENERATE = "bi-magic";

	private static final String COPY = "bi-copy";

	private final List<String> _copied = new ArrayList<>();

	private SSEUpdateQueue _queue;

	private ViewContext _context;

	private ReactControl _dialog;

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue() {
			@Override
			public void enqueue(SSEEvent event) {
				if (event instanceof CopyTextEvent copy) {
					_copied.add(copy.getText());
				}
				super.enqueue(event);
			}
		};
		String path = ViewLoader.fullPath(VIEW);
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test")), path);
		_dialog = (ReactControl) _context.createControl(ViewLoader.getOrLoadView(path));
		_queue.setRootControl(_dialog);
		_dialog.attach();
	}

	@Override
	protected void tearDown() throws Exception {
		_dialog.detach();
		_dialog.cleanupTree();
		_queue.shutdown();
		super.tearDown();
	}

	/** An empty input can not be copied, and no hint is shown. */
	public void testEmpty() {
		assertTrue(isDisabled(COPY));
		assertFalse(isDisabled(GENERATE));
		assertFalse(hintShown());
	}

	/** A generated value fills the input, shows the hint, and is what is copied. */
	public void testGenerateAndCopy() {
		click(GENERATE);

		String generated = secret();
		assertNotNull(generated);
		assertTrue(hintShown());
		assertFalse(isDisabled(COPY));

		click(COPY);
		assertEquals(List.of(generated), _copied);
		assertTrue(hintShown());
	}

	/** Generating again after a copy replaces the value, and the hint speaks about the new one. */
	public void testGenerateAgain() {
		click(GENERATE);
		click(COPY);
		String first = secret();

		click(GENERATE);
		assertFalse("The value is replaced.", first.equals(secret()));
		assertTrue(hintShown());

		click(COPY);
		assertEquals(List.of(first, secret()), _copied);
	}

	/** A typed value is no generated one: it can be copied, but the hint disappears. */
	public void testTypedValue() {
		click(GENERATE);
		enter("typed");
		assertEquals("typed", secret());
		assertFalse(hintShown());

		click(COPY);
		assertEquals(List.of("typed"), _copied);

		enter("");
		assertTrue(isDisabled(COPY));
		assertFalse(hintShown());

		enter("typed");
		click(GENERATE);
		assertFalse("typed".equals(secret()));
		assertTrue(hintShown());
	}

	/**
	 * A generated value is neither recorded in a script nor part of the state a script or an agent
	 * reads of the page.
	 */
	public void testGeneratedValueIsNotRevealed() {
		ScriptRecorder recorder = _queue.getRecorder();
		recorder.start();
		for (String image : List.of(GENERATE, COPY)) {
			recorder.capture(_dialog, button(image), ReactButtonControl.CMD_CLICK, Map.of());
			click(image);
		}
		recorder.stop();

		assertEquals(2, recorder.steps().size());
		assertFalse("Recorded.", recorder.steps().toString().contains(secret()));
		assertFalse("Shown to a script.", ScriptingSession.forRoot(_dialog).observeJson().contains(secret()));
	}

	/**
	 * A secret typed by the user is not recorded. The rest of the recorded script can be replayed;
	 * its last step tells that the secret is missing, unless it was entered by hand.
	 */
	public void testTypedValueIsNotRecorded() {
		ScriptRecorder recorder = _queue.getRecorder();
		recorder.start();
		ReactPasswordInputControl input = input();
		for (String command : List.of(ReactFormFieldControl.CMD_VALUE_CHANGED, ReactFormFieldControl.SUBMIT_COMMAND)) {
			recorder.capture(_dialog, input, command, Map.of(FieldValueArguments.VALUE, "typed"));
		}
		recorder.capture(_dialog, input, ReactFormFieldControl.COMMIT_COMMAND, Map.of());
		enter("typed");
		recorder.capture(_dialog, button(COPY), ReactButtonControl.CMD_CLICK, Map.of());
		recorder.stop();

		assertEquals("Only the click is recorded.", 1, recorder.steps().size());
		assertFalse("Recorded.", recorder.steps().toString().contains("typed"));
		assertFalse("Shown to a script.", ScriptingSession.forRoot(_dialog).observeJson().contains("typed"));

		enter("");
		try {
			ScriptingSession.forRoot(_dialog).replay(recorder.steps().get(0));
			fail("Nothing to copy without the secret.");
		} catch (TopLogicException ex) {
			assertEquals(List.of(), _copied);
		}
		enter("by hand");
		ScriptingSession.forRoot(_dialog).replay(recorder.steps().get(0));
		assertEquals(List.of("by hand"), _copied);
	}

	/** An agent cannot enter a secret. */
	public void testAgentCannotEnterASecret() {
		try {
			input().executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, "agent"));
			fail("Input of an agent taken.");
		} catch (TopLogicException ex) {
			assertNull(secret());
		}
	}

	private String secret() {
		return (String) _context.resolveChannel(SECRET).get();
	}

	private void enter(String text) {
		input().executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, text));
	}

	private ReactPasswordInputControl input() {
		return find(ReactPasswordInputControl.class).get(0);
	}

	private void click(String image) {
		button(image).executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of());
	}

	private boolean isDisabled(String image) {
		return !button(image).scriptingCommandState(ReactButtonControl.CMD_CLICK).isExecutable();
	}

	private boolean hintShown() {
		return find(ReactAlertControl.class).stream().anyMatch(ReactControl::scriptingVisible);
	}

	private ReactButtonControl button(String image) {
		List<ReactButtonControl> buttons = find(ReactButtonControl.class).stream()
			.filter(button -> button.stateAsJSON().contains(image)).toList();
		assertEquals("Buttons with image " + image, 1, buttons.size());
		return buttons.get(0);
	}

	private <T extends ReactControl> List<T> find(Class<T> kind) {
		List<T> result = new ArrayList<>();
		collect(_dialog, kind, result);
		return result;
	}

	private static <T extends ReactControl> void collect(ReactControl control, Class<T> kind, List<T> result) {
		if (kind.isInstance(control)) {
			result.add(kind.cast(control));
		}
		for (ReactControl child : control.displayedChildren()) {
			collect(child, kind, result);
		}
	}

	/** The test suite. */
	public static Test suite() {
		return suiteWith(TestSetSecretDialog.class, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			CommandCliqueService.Module.INSTANCE, SecureRandomService.Module.INSTANCE);
	}

}
