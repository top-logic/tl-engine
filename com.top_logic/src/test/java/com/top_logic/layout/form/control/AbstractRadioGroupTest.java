/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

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
import com.top_logic.layout.basic.component.ControlSupport;
import com.top_logic.layout.basic.contextmenu.TestContextMenuRecording;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.I18NConstants;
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
 * Base class for tests of controls displaying the value of a field as group of radio buttons.
 */
@SuppressWarnings("javadoc")
public abstract class AbstractRadioGroupTest extends TestControl {

	/** A radio button or checkbox as displayed. */
	protected record Choice(String label, Object clientValue, boolean checked, boolean disabled) {
		// Pure data.
	}

	@Override
	protected void tearDown() throws Exception {
		GlobalVariableStore.getElseCreateFromSession().clear();
		super.tearDown();
	}

	/** The tested control. */
	protected abstract AbstractFormFieldControlBase control();

	/** The value the client sends, when the given input element is clicked. */
	protected abstract Object clientValue(Element input);

	/**
	 * Chooses the option with the given label and returns the action recorded for this choice.
	 * 
	 * <p>
	 * Requires {@link #initRecording()}.
	 * </p>
	 */
	protected ApplicationAction recordChoice(String label) {
		choices();
		Iterator<Event> events = ScriptingRecorder.getInstance().getEventPointer();
		while (events.hasNext()) {
			events.next();
		}
		ScriptingRecorder.getInstance().setRecordingActive(true);
		choose(label);
		ScriptingRecorder.getInstance().setRecordingActive(false);

		ApplicationAction action = events.next().getAction();
		assertFalse(events.hasNext());
		assertInstanceof(action, FormInput.class);
		return action;
	}

	/**
	 * Provides the user and the main layout required for recording.
	 * 
	 * <p>
	 * The language of the user may differ from the one used before.
	 * </p>
	 */
	protected void initRecording() {
		FormField field = control().getFieldModel();
		GlobalVariableStore.getElseCreateFromSession().set("field", field);
		TLSubSessionContext subSession = displayContext().getSubSessionContext();
		subSession.setPerson(PersonManager.getManager().getRoot());
		MainLayout mainLayout = mainLayout();
		TLContextManager.initLayoutContext(subSession,
			new SubsessionHandler(new ContentHandlersRegistry(), new WindowId("test"), null, null) {
				@Override
				public MainLayout getMainLayout() {
					return mainLayout;
				}
			});
		enableUpdates();
	}

	private MainLayout mainLayout() {
		return ((ControlSupport) displayContext().getExecutionScope()).getComponent().getMainLayout();
	}

	protected void replay(ApplicationAction action) {
		ApplicationAction reloaded;
		try {
			reloaded = (ApplicationAction) TypedConfiguration.fromString(TypedConfiguration.toString(action));
		} catch (Exception ex) {
			throw fail("Cannot load action.", ex);
		}
		ApplicationActionOp<?> op = (ApplicationActionOp<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance((PolymorphicConfiguration<?>) reloaded);
		op.process(new LiveActionContext(null, mainLayout(), displayContext()), null);
	}

	/** Chooses the option with the given label like the client does. */
	protected void choose(String label) {
		assertTrue(executeControlCommand(control(), AbstractFormFieldControlBase.ValueChanged.COMMAND_ID,
			Collections.singletonMap(AbstractFormFieldControlBase.ValueChanged.VALUE_ARG,
				choice(label).clientValue())).isSuccess());
	}

	protected Choice choice(String label) {
		return choices().stream().filter(choice -> label.equals(choice.label())).findFirst().orElseThrow();
	}

	protected void assertUpdated() {
		assertTrue("Change is not displayed.", hasUpdates(control()));
	}

	protected void assertLabels(String... expected) {
		assertEquals(List.of(expected), choices().stream().map(Choice::label).toList());
	}

	protected void assertChecked(String... expected) {
		assertEquals(List.of(expected), choices().stream().filter(Choice::checked).map(Choice::label).toList());
	}

	protected List<Choice> choices() {
		Element root = getControlDocument(control()).getDocumentElement();
		NodeList inputs = root.getElementsByTagName("input");
		NodeList labels = root.getElementsByTagName("label");
		assertEquals(inputs.getLength(), labels.getLength());

		List<Choice> result = new ArrayList<>();
		for (int n = 0; n < inputs.getLength(); n++) {
			Element input = (Element) inputs.item(n);
			Element label = (Element) labels.item(n);
			assertEquals(input.getAttribute("id"), label.getAttribute("for"));
			result.add(new Choice(label.getTextContent(), clientValue(input), input.hasAttribute("checked"),
				input.hasAttribute("disabled")));
		}
		return result;
	}

	protected static String inherited(String label) {
		return text(I18NConstants.VALUE_INHERITED__VALUE.fill(label));
	}

	protected static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	protected static Test radioGroupSuite(Class<? extends AbstractRadioGroupTest> testClass) {
		Test test = ServiceTestSetup.createSetup(new TestSuite(testClass),
			ModelResolver.Module.INSTANCE, ScriptingRecorder.Module.INSTANCE,
			ValueNamingSchemeRegistry.Module.INSTANCE, PersonManager.Module.INSTANCE);
		return TestControl.suite(new CustomPropertiesSetup(test,
			CustomPropertiesDecorator.createFileName(TestContextMenuRecording.class), true));
	}

}
