/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.CssClassFixture;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.model.TLClassProperty;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.CssClassProvider;
import com.top_logic.model.annotate.ui.TLCssClass;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Tests that the field of an attribute carries the CSS class the model annotates to that attribute
 * ({@link TLCssClass}) on its {@link AttributeFieldControl#getChromeControl() chrome}, next to the
 * class configured for the field and the class marking the state of its value.
 *
 * <p>
 * The {@link #TITLE} of the ticket is annotated with the static class {@link #MARKED} and the
 * algorithm {@link Urgent}. The {@link #NICKNAME} carries the static class {@link #NAMED}; its
 * explicit value is kept in {@link #CUSTOM_NICKNAME} and its fallback is the {@link #STATUS}. The
 * {@link #STATUS} has no annotation. The {@link #PRIORITY} is annotated with the algorithm
 * {@link Escalated}, which computes its class from the {@link #TITLE} of the ticket.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestAttributeFieldCssClass extends AbstractTicketFormTest {

	/** Name of the attribute with a static class and a fallback. */
	private static final String NICKNAME = "nickname";

	/** Name of the attribute storing the explicit value of the {@link #NICKNAME}. */
	private static final String CUSTOM_NICKNAME = "customNickname";

	/** Name of the attribute whose class is computed from the {@link #TITLE}. */
	private static final String PRIORITY = "priority";

	/** The class {@link Escalated} computes for the {@link #PRIORITY} of a ticket with an urgent title. */
	private static final String ESCALATED = "escalated";

	/** The static class of the {@link #TITLE}. */
	private static final String MARKED = "marked";

	/** The static class of the {@link #NICKNAME}. */
	private static final String NAMED = "named";

	/** The class {@link Urgent} computes for a title starting with the {@link #URGENT_PREFIX}. */
	private static final String URGENT = "urgent";

	private static final String URGENT_PREFIX = "!";

	/** The class the view configures for a field. */
	private static final String CONFIGURED = "configured";

	/** The class marking a value that is the fallback. */
	private static final String CSS_FALLBACK = "tl-debug";

	/** The class marking a value that is entered explicitly. */
	private static final String CSS_EXPLICIT = "tl-info";

	@Override
	protected void addAttributes(TLModule module, TLPrimitive text) {
		try {
			_ticketType.getPart(TITLE).setAnnotation(CssClassFixture.cssClass("<css-class value='" + MARKED
				+ "'><dynamic-css-class class='" + Urgent.class.getName() + "'/></css-class>"));

			TLModelUtil.addProperty(_ticketType, PRIORITY, text).setAnnotation(CssClassFixture.cssClass(
				"<css-class><dynamic-css-class class='" + Escalated.class.getName() + "'/></css-class>"));

			TLModelUtil.addProperty(_ticketType, CUSTOM_NICKNAME, text);
			TLClassProperty nickname = TLModelUtil.addProperty(_ticketType, NICKNAME, text);
			nickname.setAnnotation(TestFallbackPlaceholder.fallbackStorage(CUSTOM_NICKNAME, STATUS));
			nickname.setAnnotation(CssClassFixture.cssClass("<css-class value='" + NAMED + "'/>"));
			// A part of a transient model does not initialize its storage.
			((StorageImplementation) nickname.getStorageImplementation()).init(nickname);
		} catch (ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * The field carries the static class, and the computed one where the value has one, from the
	 * moment it is built.
	 */
	public void testStaticAndComputedClass() {
		assertEquals(MARKED, cssClass(_title));

		IdentifiedObject urgent = newTicket(URGENT_PREFIX + "Outage", "open");
		FormControl form = new FormControl(_context, urgent, NO_MODEL_MESSAGE, lockHandler());
		form.setModelScope(_scope);
		AttributeFieldControl title = new AttributeFieldControl(_context, form, form, TITLE, null, false, null);
		title.createChromeControl();

		assertEquals(MARKED + " " + URGENT, cssClass(title));
		assertSame(urgent, Urgent.lastModel);
	}

	/** The computed class follows the value entered in the field, before it is saved. */
	public void testClassFollowsEnteredValue() {
		_form.enterEditMode();
		assertEquals(MARKED, cssClass(_title));

		model(_title).setValue(URGENT_PREFIX + "Outage");

		assertEquals(MARKED + " " + URGENT, cssClass(_title));
		assertEquals("Nothing is stored before the save.", "Login fails", _ticket.tValueByName(TITLE));

		model(_title).setValue("Outage over");

		assertEquals(MARKED, cssClass(_title));
	}

	/** The class of an entered value stays after the save and is dropped with a cancelled edit. */
	public void testClassAfterSaveAndCancel() {
		_form.enterEditMode();
		model(_title).setValue(URGENT_PREFIX + "Outage");
		_form.executeSave();

		assertEquals(URGENT_PREFIX + "Outage", _ticket.tValueByName(TITLE));
		assertEquals(MARKED + " " + URGENT, cssClass(_title));

		_form.enterEditMode();
		model(_title).setValue("Outage over");
		assertEquals(MARKED, cssClass(_title));
		_form.executeCancel();

		assertEquals("The field shows the stored value again, with its class.", MARKED + " " + URGENT,
			cssClass(_title));
	}

	/** The computed class follows the object the form displays. */
	public void testClassFollowsDisplayedObject() {
		ViewChannel input = new DefaultViewChannel("input");
		input.set(_ticket);
		_form.setInputChannel(input);
		IdentifiedObject urgent = newTicket(URGENT_PREFIX + "Outage", "open");

		input.set(urgent);

		assertEquals(MARKED + " " + URGENT, cssClass(_title));
		assertSame(urgent, Urgent.lastModel);
		assertSame(_ticketType.getPart(TITLE), Urgent.lastAttribute);

		input.set(_ticket);

		assertEquals(MARKED, cssClass(_title));

		input.set(null);

		assertNull("A field displaying no value has no class of an attribute.", cssClass(_title));
	}

	/** The computed class follows a change stored to the displayed object by someone else. */
	public void testClassFollowsStoredChange() {
		storeChange(URGENT_PREFIX + "Outage", "open");

		assertEquals(MARKED + " " + URGENT, cssClass(_title));

		storeChange("Outage over", "open");

		assertEquals(MARKED, cssClass(_title));
	}

	/**
	 * The class configured for the field and the class marking the state of its value stay next to
	 * the class of the attribute, whatever changes.
	 */
	public void testConfiguredAndStateClassStay() {
		AttributeFieldControl nickname = field(NICKNAME);
		ReactFormFieldChromeControl chrome = nickname.getChromeControl();
		assertEquals(NAMED + " " + CSS_FALLBACK, chrome.getCssClass());

		chrome.setCssClass(CONFIGURED);
		assertEquals(CONFIGURED + " " + NAMED + " " + CSS_FALLBACK, chrome.getCssClass());

		_form.enterEditMode();
		model(nickname).setValue("Nick");

		assertEquals(CONFIGURED + " " + NAMED + " " + CSS_EXPLICIT, chrome.getCssClass());

		_title.getChromeControl().setCssClass(CONFIGURED);
		model(_title).setValue(URGENT_PREFIX + "Outage");
		assertEquals(CONFIGURED + " " + MARKED + " " + URGENT, cssClass(_title));
		model(_title).setValue("Outage over");
		assertEquals(CONFIGURED + " " + MARKED, cssClass(_title));
	}

	/** The field of an attribute without the annotation has the classes it has without it. */
	public void testFieldWithoutAnnotation() {
		assertNull(cssClass(_status));

		_form.enterEditMode();
		model(_status).setValue(URGENT_PREFIX + "closed");

		assertNull(cssClass(_status));

		_status.getChromeControl().setCssClass(CONFIGURED);
		assertEquals(CONFIGURED, cssClass(_status));
	}

	/**
	 * A class computed from another attribute of the object follows the edit of that attribute, and
	 * its reset.
	 */
	public void testClassFollowsOtherAttribute() {
		AttributeFieldControl priority = field(PRIORITY);
		assertNull(cssClass(priority));

		_form.enterEditMode();
		model(_title).setValue(URGENT_PREFIX + "Outage");

		assertEquals(ESCALATED, cssClass(priority));
		assertFalse("The field itself is not edited.", priority.isDirty());

		model(_title).setValue("Login fails");

		assertNull("The class is dropped when the other attribute has its value again.", cssClass(priority));

		model(_title).setValue(URGENT_PREFIX + "Outage");
		assertEquals(ESCALATED, cssClass(priority));
		_form.executeCancel();

		assertNull("The class is dropped with the cancelled edit of the other attribute.", cssClass(priority));
	}

	/**
	 * A class computed from another attribute follows an attribute that has no field in the form
	 * and is written into the edited object.
	 */
	public void testClassFollowsAttributeWithoutField() {
		FormControl form = new FormControl(_context, _ticket, NO_MODEL_MESSAGE, lockHandler());
		form.setModelScope(_scope);
		AttributeFieldControl priority = new AttributeFieldControl(_context, form, form, PRIORITY, null, false, null);
		priority.createChromeControl();
		form.attach();
		form.enterEditMode();

		form.getOverlay().tUpdate(_ticketType.getPart(TITLE), URGENT_PREFIX + "Outage");

		assertEquals(ESCALATED, cssClass(priority));
	}

	/**
	 * Only the field of an attribute with a class follows the changes of the other attributes: it
	 * observes the form with one listener more than the field of an attribute without, and stops
	 * observing with the end of its life.
	 */
	public void testOnlyAnnotatedFieldObservesForm() {
		assertEquals("The field of an attribute with a class observes the form once more.",
			observers(STATUS) + 1, observers(PRIORITY));
	}

	/**
	 * The number of listeners the field of the given attribute observes the changes of the other
	 * attributes of a form with.
	 */
	private int observers(String attribute) {
		List<FormControl.FieldChangeListener> listeners = new ArrayList<>();
		FormControl form = new FormControl(_context, _ticket, NO_MODEL_MESSAGE, lockHandler()) {
			@Override
			public void addFieldChangeListener(FieldChangeListener listener) {
				listeners.add(listener);
				super.addFieldChangeListener(listener);
			}

			@Override
			public void removeFieldChangeListener(FieldChangeListener listener) {
				listeners.remove(listener);
				super.removeFieldChangeListener(listener);
			}
		};
		form.setModelScope(_scope);
		AttributeFieldControl field = new AttributeFieldControl(_context, form, form, attribute, null, false, null);
		field.createChromeControl();
		int result = listeners.size();

		field.getChromeControl().cleanupTree();
		assertEquals("A field at the end of its life observes nothing.", List.of(), listeners);
		return result;
	}

	private static String cssClass(AttributeFieldControl field) {
		return field.getChromeControl().getCssClass();
	}

	/**
	 * {@link CssClassProvider} computing {@link TestAttributeFieldCssClass#URGENT} for a text
	 * starting with the {@link TestAttributeFieldCssClass#URGENT_PREFIX}, remembering what it was
	 * last asked for.
	 */
	public static class Urgent implements CssClassProvider {

		/** The object the class was last computed for. */
		static TLObject lastModel;

		/** The attribute the class was last computed for. */
		static TLStructuredTypePart lastAttribute;

		@Override
		public String getCssClass(TLObject model, TLStructuredTypePart attribute, Object value) {
			lastModel = model;
			lastAttribute = attribute;
			return value instanceof String text && text.startsWith(URGENT_PREFIX) ? URGENT : null;
		}

	}

	/**
	 * {@link CssClassProvider} computing {@link TestAttributeFieldCssClass#ESCALATED} for an
	 * attribute of a ticket whose {@link AbstractTicketFormTest#TITLE title} starts with the
	 * {@link TestAttributeFieldCssClass#URGENT_PREFIX}, whatever the value of the attribute is.
	 */
	public static class Escalated implements CssClassProvider {

		@Override
		public String getCssClass(TLObject model, TLStructuredTypePart attribute, Object value) {
			Object title = model == null ? null : model.tValueByName(TITLE);
			return title instanceof String text && text.startsWith(URGENT_PREFIX) ? ESCALATED : null;
		}

	}

	/**
	 * Test suite requiring a knowledge base for the save, and the {@link FieldControlService}
	 * building the inputs of the fields.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestAttributeFieldCssClass.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, ModelService.Module.INSTANCE, FieldControlService.Module.INSTANCE));
	}

}
