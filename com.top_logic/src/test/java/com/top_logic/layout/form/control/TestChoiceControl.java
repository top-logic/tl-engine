/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.TestControl;

import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.basic.component.ControlSupport;
import com.top_logic.layout.basic.contextmenu.TestContextMenuRecording;
import com.top_logic.layout.form.I18NConstants;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.internal.SubsessionHandler;
import com.top_logic.layout.internal.WindowId;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.action.FormInput;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder.Event;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.recorder.ref.ValueNamingSchemeRegistry;
import com.top_logic.layout.scripting.runtime.GlobalVariableStore;
import com.top_logic.layout.scripting.runtime.LiveActionContext;
import com.top_logic.layout.scripting.runtime.action.ApplicationActionOp;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;

/**
 * Tests the option for no value of a {@link ChoiceControl}.
 */
@SuppressWarnings("javadoc")
public class TestChoiceControl extends TestControl {

	private static final String A = "a";

	private static final String B = "b";

	private static final List<String> OPTIONS = List.of(A, B);

	/** Accepts nothing but the options, as label providers of an application do. */
	private static final LabelProvider LABELS = option -> "Label " + ((String) option);

	/** A radio button or checkbox as displayed. */
	private record Choice(String label, String value, boolean checked, boolean disabled) {
		// Pure data.
	}

	private SelectField _field;

	private ChoiceControl _control;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		display(false);
	}

	@Override
	protected void tearDown() throws Exception {
		GlobalVariableStore.getElseCreateFromSession().clear();
		_field = null;
		_control = null;
		super.tearDown();
	}

	private void display(boolean multiple) {
		_field = FormFactory.newSelectField("field", OPTIONS, multiple, false);
		_field.setOptionLabelProvider(LABELS);
		_control = new ChoiceControl(_field);
	}

	public void testNoValue() {
		assertLabels(noValue(), "Label a", "Label b");
		assertChecked(noValue());

		_field.setAsSingleSelection(B);
		assertLabels(noValue(), "Label a", "Label b");
		assertChecked("Label b");
	}

	public void testInheritedValue() {
		_field.setPlaceholder(List.of(B));
		assertLabels(inherited("Label b"), "Label a", "Label b");
		assertChecked(inherited("Label b"));

		_field.setAsSingleSelection(A);
		assertLabels(inherited("Label b"), "Label a", "Label b");
		assertChecked("Label a");
	}

	/** A placeholder without a value is not inherited. */
	public void testEmptyPlaceholder() {
		_field.setPlaceholder(List.of());
		assertLabels(noValue(), "Label a", "Label b");
	}

	public void testMandatory() {
		_field.setMandatory(true);
		_field.setPlaceholder(List.of(B));
		assertLabels("Label a", "Label b");
		assertChecked();
	}

	public void testMultiple() {
		display(true);
		_field.setPlaceholder(List.of(B));
		assertLabels("Label a", "Label b");
		assertChecked();
	}

	public void testChooseNoValue() {
		_field.setPlaceholder(List.of(B));
		_field.setAsSingleSelection(A);

		choose(inherited("Label b"));
		assertEquals(List.of(), _field.getSelection());
		assertTrue(_field.hasValue());
		assertChecked(inherited("Label b"));

		choose("Label b");
		assertEquals(List.of(B), _field.getSelection());
		assertChecked("Label b");
	}

	/** Each change of the displayed state of the field updates the display. */
	public void testFieldChanges() {
		choices();

		_field.setPlaceholder(List.of(A));
		assertUpdated();
		assertLabels(inherited("Label a"), "Label a", "Label b");

		_field.setPlaceholder(null);
		assertUpdated();
		assertLabels(noValue(), "Label a", "Label b");

		_field.setMandatory(true);
		assertUpdated();
		assertLabels("Label a", "Label b");

		_field.setMandatory(false);
		assertUpdated();
		assertLabels(noValue(), "Label a", "Label b");

		_field.setAsSingleSelection(A);
		assertUpdated();
		assertChecked("Label a");

		_field.setAsSelection(List.of());
		assertUpdated();
		assertChecked(noValue());

		_field.setOptions(List.of(B));
		assertUpdated();
		assertLabels(noValue(), "Label b");

		_field.setDisabled(true);
		assertUpdated();
		assertTrue(choices().stream().allMatch(Choice::disabled));

		_field.setDisabled(false);
		assertUpdated();
		assertFalse(choices().stream().anyMatch(Choice::disabled));

		_field.setImmutable(true);
		assertUpdated();
		assertLabels();

		_field.setImmutable(false);
		assertUpdated();
		assertLabels(noValue(), "Label b");
	}

	/** A fixed option must not be deselected by choosing no value. */
	public void testFixedSelection() {
		_field.setFixedOptions(Set.of(A));
		assertFalse(choice(noValue()).disabled());

		display(false);
		_field.setAsSingleSelection(A);
		_field.setFixedOptions(Set.of(A));
		assertTrue(choice(noValue()).disabled());
	}

	public void testRecordAndReplay() {
		GlobalVariableStore.getElseCreateFromSession().set("field", _field);
		MainLayout mainLayout = initRecording();
		_field.setPlaceholder(List.of(B));
		_field.setAsSingleSelection(A);

		choices();
		Iterator<Event> events = ScriptingRecorder.getInstance().getEventPointer();
		while (events.hasNext()) {
			events.next();
		}
		ScriptingRecorder.getInstance().setRecordingActive(true);
		choose(inherited("Label b"));
		ScriptingRecorder.getInstance().setRecordingActive(false);

		ApplicationAction action = events.next().getAction();
		assertFalse(events.hasNext());
		assertInstanceof(action, FormInput.class);

		_field.setAsSingleSelection(A);
		replay(action, mainLayout);
		assertEquals(List.of(), _field.getSelection());
		assertChecked(inherited("Label b"));
	}

	/** Recording requires a user and the main layout. */
	private MainLayout initRecording() {
		TLSubSessionContext subSession = displayContext().getSubSessionContext();
		subSession.setPerson(PersonManager.getManager().getRoot());
		MainLayout mainLayout =
			((ControlSupport) displayContext().getExecutionScope()).getComponent().getMainLayout();
		TLContextManager.initLayoutContext(subSession,
			new SubsessionHandler(new ContentHandlersRegistry(), new WindowId("test"), null, null) {
				@Override
				public MainLayout getMainLayout() {
					return mainLayout;
				}
			});
		enableUpdates();
		return mainLayout;
	}

	private void replay(ApplicationAction action, MainLayout mainLayout) {
		ApplicationAction reloaded;
		try {
			reloaded = (ApplicationAction) TypedConfiguration.fromString(TypedConfiguration.toString(action));
		} catch (Exception ex) {
			throw fail("Cannot load action.", ex);
		}
		ApplicationActionOp<?> op = (ApplicationActionOp<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance((PolymorphicConfiguration<?>) reloaded);
		op.process(new LiveActionContext(null, mainLayout, displayContext()), null);
	}

	/** Chooses the option with the given label like the client does. */
	private void choose(String label) {
		String value = choice(label).value();
		assertTrue(executeControlCommand(_control, AbstractFormFieldControlBase.ValueChanged.COMMAND_ID,
			Map.of(AbstractFormFieldControlBase.ValueChanged.VALUE_ARG, List.of(value))).isSuccess());
	}

	private Choice choice(String label) {
		return choices().stream().filter(choice -> label.equals(choice.label())).findFirst().orElseThrow();
	}

	private void assertUpdated() {
		assertTrue("Change is not displayed.", hasUpdates(_control));
	}

	private void assertLabels(String... expected) {
		assertEquals(List.of(expected), choices().stream().map(Choice::label).toList());
	}

	private void assertChecked(String... expected) {
		assertEquals(List.of(expected), choices().stream().filter(Choice::checked).map(Choice::label).toList());
	}

	private List<Choice> choices() {
		Element root = getControlDocument(_control).getDocumentElement();
		NodeList inputs = root.getElementsByTagName("input");
		NodeList labels = root.getElementsByTagName("label");
		assertEquals(inputs.getLength(), labels.getLength());

		List<Choice> result = new ArrayList<>();
		for (int n = 0; n < inputs.getLength(); n++) {
			Element input = (Element) inputs.item(n);
			Element label = (Element) labels.item(n);
			assertEquals(input.getAttribute("id"), label.getAttribute("for"));
			result.add(new Choice(label.getTextContent(), input.getAttribute("value"), input.hasAttribute("checked"),
				input.hasAttribute("disabled")));
		}
		return result;
	}

	private static String noValue() {
		return text(I18NConstants.VALUE_NONE);
	}

	private static String inherited(String label) {
		return text(I18NConstants.VALUE_INHERITED__VALUE.fill(label));
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestChoiceControl.class),
			ModelResolver.Module.INSTANCE, ScriptingRecorder.Module.INSTANCE,
			ValueNamingSchemeRegistry.Module.INSTANCE, PersonManager.Module.INSTANCE);
		return TestControl.suite(new CustomPropertiesSetup(test,
			CustomPropertiesDecorator.createFileName(TestContextMenuRecording.class), true));
	}

}
