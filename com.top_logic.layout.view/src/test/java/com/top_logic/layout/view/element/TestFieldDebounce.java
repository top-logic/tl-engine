/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.TypingFieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests the {@link DebounceOptions#getDebounce() typing delay} of a {@link FieldElement}: a number
 * reaches the edited object while it is typed, so that computed fields and constraints follow, and
 * nothing is stored before the form is saved.
 */
@SuppressWarnings("javadoc")
public class TestFieldDebounce extends AbstractModelAccessTest {

	private static final String POSITION = "TestViewTypedNumber:Position";

	/** A whole number between 1 and 100. */
	private static final String QUANTITY = "quantity";

	private static final String PRICE = "price";

	private static final String EFFORT = "effort";

	private static final String DUE = "due";

	private static final String DONE = "done";

	/** Computed: {@link #QUANTITY} times {@link #PRICE}. */
	private static final String TOTAL = "total";

	private static final String FORM = "form";

	private static final String INPUT = "position";

	private static final long DELAY = 300;

	private ViewContext _context;

	private DefaultViewChannel _input;

	private TLObject _position;

	private FormControl _form;

	private Map<String, ReactFormFieldControl> _fields;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		TLClass type = (TLClass) TLModelUtil.findType(model(), POSITION);
		try (Transaction tx = kb().beginTransaction()) {
			_position = DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type);
			_position.tUpdateByName(NAME, "first");
			_position.tUpdateByName(QUANTITY, Long.valueOf(2));
			_position.tUpdateByName(PRICE, Double.valueOf(10));
			tx.commit();
		}
		_input = new DefaultViewChannel(INPUT);
		_input.set(_position);
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_context.registerChannel(INPUT, _input);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_form != null) {
			_form.cleanupTree();
		}
		_form = null;
		_fields = null;
		_context = null;
		_input = null;
		_position = null;
		super.tearDown();
	}

	/** The tests are about the input, not about the access rights. */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	/** The number typed so far reaches the edited object, and the computed field follows it. */
	public void testComputedFieldFollowsTheTyping() throws Exception {
		edit(true);

		type(QUANTITY, "5");
		assertEquals(Long.valueOf(5), overlayValue(QUANTITY));
		assertEquals(Double.valueOf(50), shown(TOTAL));

		type(PRICE, "3");
		assertEquals(Double.valueOf(15), shown(TOTAL));

		assertEquals("Nothing is stored while typing.", Long.valueOf(2), _position.tValueByName(QUANTITY));
		assertTrue("What is typed is an unsaved change.", _form.isDirty());
	}

	/** A text that is no number yet leaves the value and reports no error; an empty input is no value. */
	public void testUnfinishedTextLeavesTheValue() throws Exception {
		edit(true);
		type(PRICE, "3");

		type(PRICE, "-");
		assertEquals(Double.valueOf(3), overlayValue(PRICE));
		assertNull(_fields.get(PRICE).getFieldModel().getInputError());

		type(PRICE, "");
		assertNull(overlayValue(PRICE));
	}

	/** A constraint is checked on the number typed so far, and prevents saving until it is met. */
	public void testConstraintFollowsTheTyping() throws Exception {
		edit(true);

		type(QUANTITY, "500");
		assertTrue("The value is out of its range.", hasError(QUANTITY));
		assertEquals("The computed field follows nevertheless.", Double.valueOf(5000), shown(TOTAL));

		type(QUANTITY, "50");
		assertFalse("The value is in its range again.", hasError(QUANTITY));
	}

	/** Cancelling drops what was typed, saving stores the finished number. */
	public void testCancelAndSave() throws Exception {
		edit(true);
		type(QUANTITY, "5");
		_form.executeCancel();
		assertFalse(_form.isDirty());
		assertEquals(Long.valueOf(2), shown(QUANTITY));
		assertEquals(Double.valueOf(20), shown(TOTAL));

		assertTrue(_form.enterEditMode());
		type(QUANTITY, "5");
		send(QUANTITY, ReactFormFieldControl.CMD_VALUE_CHANGED, "56");
		_form.executeSave();
		assertEquals(Long.valueOf(56), _position.tValueByName(QUANTITY));
		assertEquals(Double.valueOf(560), shown(TOTAL));
	}

	/** After the form has left the edit mode, a number still under way is dropped. */
	public void testTypingAfterTheEditIsDropped() throws Exception {
		edit(true);
		_form.executeCancel();

		type(QUANTITY, "5");

		assertFalse(_form.isDirty());
		assertEquals(Long.valueOf(2), shown(QUANTITY));
	}

	/** The delay reaches every input that is typed in; only a number asks for reports while typing. */
	public void testDelayReachesTheInputs() throws Exception {
		edit(true);

		for (String number : List.of(QUANTITY, PRICE, EFFORT)) {
			assertEquals(number, String.valueOf(DELAY), state(number, TypingFieldState.DEBOUNCE_MS__PROP));
			assertEquals(number, "true", state(number, TypingFieldState.SEND_WHILE_TYPING__PROP));
		}
		assertEquals(String.valueOf(DELAY), state(NAME, TypingFieldState.DEBOUNCE_MS__PROP));
		for (String other : List.of(NAME, DUE, DONE)) {
			assertFalse(other, "true".equals(state(other, TypingFieldState.SEND_WHILE_TYPING__PROP)));
		}
	}

	/** Without the option, a number is not reported while it is typed. */
	public void testWithoutDelay() throws Exception {
		edit(false);

		for (String field : List.of(NAME, QUANTITY, PRICE, EFFORT)) {
			assertNull(field, state(field, TypingFieldState.DEBOUNCE_MS__PROP));
			assertFalse(field, "true".equals(state(field, TypingFieldState.SEND_WHILE_TYPING__PROP)));
		}
	}

	/** The field of another object keeps the delay. */
	public void testDelayStaysOnAnotherObject() throws Exception {
		edit(true);
		_form.executeCancel();
		_input.set(null);
		_input.set(_position);
		_fields = fields(_form);

		assertEquals(String.valueOf(DELAY), state(QUANTITY, TypingFieldState.DEBOUNCE_MS__PROP));
	}

	private Object overlayValue(String attribute) {
		return _form.getOverlay().tValueByName(attribute);
	}

	private Object shown(String attribute) {
		return _fields.get(attribute).getFieldModel().getValue();
	}

	private boolean hasError(String attribute) {
		return _fields.get(attribute).getFieldModel().getError() != null;
	}

	/** The given property as sent to the client, {@code null} if it is not sent. */
	private Object state(String attribute, String property) throws Exception {
		TagWriter out = new TagWriter();
		_fields.get(attribute).write(out);
		Matcher value = Pattern.compile("\"" + property + "\":(\\w+)").matcher(out.toString().replace("&quot;", "\""));
		return value.find() ? value.group(1) : null;
	}

	private void type(String attribute, String text) {
		send(attribute, ReactFormFieldControl.CMD_VALUE_TYPED, text);
	}

	private void send(String attribute, String command, String text) {
		_fields.get(attribute).executeClientCommand(command, Map.of(FieldValueArguments.VALUE, text));
	}

	/** Displays a form with all attributes in edit mode, its fields with or without the delay. */
	private void edit(boolean withDelay) throws Exception {
		StringBuilder xml = new StringBuilder("<form input='" + INPUT + "'>");
		for (String attribute : List.of(NAME, QUANTITY, PRICE, EFFORT, DUE, DONE, TOTAL)) {
			xml.append("<" + FieldElement.Config.TAG_NAME + " " + FieldElement.Config.ATTRIBUTE + "='" + attribute
				+ "'" + (withDelay ? " " + DebounceOptions.DEBOUNCE + "='" + DELAY + "ms'" : "") + "/>");
		}
		xml.append("</form>");

		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFieldDebounce.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(FORM, TypedConfiguration.getConfigurationDescriptor(FormElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml.toString()));
		FormElement element = (FormElement) context.getInstance((FormElement.Config) reader.read());
		context.checkErrors();

		_form = (FormControl) element.createControl(_context);
		_form.attach();
		assertTrue(_form.enterEditMode());
		_fields = fields(_form);
	}

	/** The inputs in the given form by the names of their attributes. */
	private static Map<String, ReactFormFieldControl> fields(ReactControl form) {
		Map<String, ReactFormFieldControl> result = new LinkedHashMap<>();
		List<ReactControl> pending = new ArrayList<>(List.of(form));
		while (!pending.isEmpty()) {
			ReactControl control = pending.remove(0);
			if (control instanceof ReactFormFieldChromeControl chrome) {
				for (ReactControl child : chrome.displayedChildren()) {
					if (child instanceof ReactFormFieldControl field) {
						result.put(chrome.scriptingName(), field);
					}
				}
			} else {
				pending.addAll(control.displayedChildren());
			}
		}
		return result;
	}

	/**
	 * The test suite, starting the services building the fields and computing the values.
	 */
	public static Test suite() {
		return suiteWith(TestFieldDebounce.class, TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			FieldControlService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE);
	}

}
