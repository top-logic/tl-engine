/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;
import test.com.top_logic.layout.view.command.ContributedCommands;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.FocusTargets;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.EnterEditModeAction;
import com.top_logic.layout.view.command.FocusAction;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.form.FormControl;

/**
 * Tests where the keyboard focus goes when the Edit command of a {@link FormElement} starts
 * editing: into the form by default, and where its
 * {@link com.top_logic.layout.view.element.FormElement.Config#getEditActions() edit actions} put it
 * when they replace the default.
 */
public class TestFormEditFocus extends AbstractModelAccessTest {

	private static final String FORM = "form";

	private static final String INPUT = "item";

	private static final String OTHER = "other";

	private static final String EDIT_ACTIONS = FormElement.Config.EDIT_ACTIONS;

	private static final String ENTER = "<" + EnterEditModeAction.Config.TAG_NAME + "/>";

	private static final String FOCUS_OTHER =
		"<" + FocusAction.Config.TAG_NAME + " " + FocusAction.Config.ELEMENT + "='" + OTHER + "'/>";

	/** The forms created by the test, disposed after it. */
	private List<FormControl> _forms;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_forms = new ArrayList<>();
	}

	@Override
	protected Person initialUser() {
		// Bypasses the model access rights: the tests are about the focus, not about the edit right.
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		for (FormControl form : _forms) {
			form.cleanupTree();
		}
		_forms = null;
		super.tearDown();
	}

	/**
	 * The Edit command starts editing and asks the form to take the focus; each time anew.
	 */
	public void testEditCommandFocusesForm() throws Exception {
		Window window = new Window();
		FormControl form = window.display("<form input='" + INPUT + "'/>");
		assertNull("No focus without request.", focusRequest(form));

		window.edit(form);
		assertTrue(form.isEditMode());
		Object first = focusRequest(form);
		assertNotNull("The form is asked to take the focus.", first);

		form.executeCancel();
		window.edit(form);
		Object second = focusRequest(form);
		assertNotNull(second);
		assertFalse("A second Edit is a request of its own.", first.equals(second));
	}

	/**
	 * The command sent to the form itself behaves as the Edit command of the toolbar.
	 */
	public void testEditRequestFocusesForm() throws Exception {
		FormControl form = new Window().display("<form input='" + INPUT + "'/>");

		form.executeCommand(FormControl.CMD_EDIT, Map.of());

		assertTrue(form.isEditMode());
		assertNotNull(focusRequest(form));
	}

	/**
	 * A form entering edit mode without the user having clicked Edit leaves the focus where it is:
	 * a form starting in edit mode, and a form whose edit session another command starts.
	 */
	public void testEnteringWithoutEditCommandLeavesFocus() throws Exception {
		FormControl initial = new Window().display("<form input='" + INPUT + "' initial-edit-mode='true'/>");
		assertTrue(initial.isEditMode());
		assertNull("A form starting in edit mode takes no focus.", focusRequest(initial));

		FormControl entered = new Window(_otherProject).display("<form input='" + INPUT + "'/>");
		assertTrue(entered.enterEditMode());
		assertNull("An edit session started for a command takes no focus.", focusRequest(entered));
	}

	/**
	 * Edit actions replace the default: the form takes no focus by itself, and the element the
	 * actions name takes it.
	 */
	public void testEditActionsFocusNamedElement() throws Exception {
		Window window = new Window();
		FormControl form = window.display(
			"<form input='" + INPUT + "'><" + EDIT_ACTIONS + ">" + ENTER + FOCUS_OTHER + "</" + EDIT_ACTIONS + "></form>");
		ReactControl other = window.element(OTHER);

		window.edit(form);

		assertTrue("The actions started the edit session.", form.isEditMode());
		assertNotNull("The named element is asked to take the focus.", focusRequest(other));
		assertNull("The form does not compete for the focus.", focusRequest(form));
	}

	/**
	 * Edit actions that do not start the edit session leave the form in view mode: the chain
	 * decides what Edit does.
	 */
	public void testEditActionsDecideAboutEditMode() throws Exception {
		Window window = new Window();
		FormControl form = window.display(
			"<form input='" + INPUT + "'><" + EDIT_ACTIONS + ">" + FOCUS_OTHER + "</" + EDIT_ACTIONS + "></form>");
		ReactControl other = window.element(OTHER);

		window.edit(form);

		assertFalse(form.isEditMode());
		assertNotNull(focusRequest(other));
		assertTrue("Edit is still offered.", window.command(FormControl.CMD_EDIT).isExecutable());
	}

	/**
	 * The number of the last focus request of the given control, {@code null} for none.
	 */
	private static Object focusRequest(ReactControl control) {
		String state = control.stateAsJSON();
		String key = "\"focus\":";
		int start = state.indexOf(key);
		if (start < 0) {
			return null;
		}
		int end = start + key.length();
		while (end < state.length() && Character.isDigit(state.charAt(end))) {
			end++;
		}
		return state.substring(start, end);
	}

	/**
	 * A window displaying a form on an object, with the scope of the panel around the form, which
	 * displays the form's commands, and the focus targets of the view.
	 */
	private class Window {

		final DefaultViewChannel _input = new DefaultViewChannel(INPUT);

		final CommandScope _commands = new CommandScope(List.of());

		private final ViewContext _context;

		Window() {
			this(_project);
		}

		Window(Object object) {
			_context = new DefaultViewContext(
				new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
					.withScope(CommandScope.class, _commands)
					.withScope(FocusTargets.class, new FocusTargets(Map.of()));
			_input.set(object);
			_context.registerChannel(INPUT, _input);
		}

		/** A control of the view that is a focus target with the given id. */
		ReactControl element(String id) {
			ReactControl result = new ReactControl(_context, null, "TLStack");
			FocusTargets.contentBuilt(_context, id, result);
			return result;
		}

		/** The command of the given name the displayed form offers to the panel around it. */
		CommandModel command(String name) {
			CommandModel result = ContributedCommands.find(_commands, name);
			assertNotNull("The displayed form offers the command " + name + ".", result);
			return result;
		}

		/** Clicks the Edit command of the given form. */
		void edit(FormControl form) {
			command(FormControl.CMD_EDIT).executeCommand(form.getReactContext());
		}

		FormControl display(String xml) throws ConfigurationException {
			DefaultInstantiationContext context = new DefaultInstantiationContext(TestFormEditFocus.class);
			ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(FORM,
				TypedConfiguration.getConfigurationDescriptor(FormElement.Config.class)));
			reader.setSource(CharacterContents.newContent(xml));
			FormElement.Config config = (FormElement.Config) reader.read();
			context.checkErrors();
			FormElement element = (FormElement) context.getInstance(config);
			context.checkErrors();

			FormControl result = (FormControl) element.createControl(_context);
			_forms.add(result);
			result.attach();
			return result;
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestFormEditFocus.class, LockService.Module.INSTANCE);
	}
}
