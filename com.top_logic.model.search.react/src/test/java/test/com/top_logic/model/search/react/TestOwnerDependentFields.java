/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.react;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.form.RecordingScope;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.OwnerDependentDisplay;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactRenderedHtmlControl;
import com.top_logic.layout.react.control.form.ReactRenderedTextControl;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FormFieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.persistency.attribute.tempate.TemplateStorageMapping;

/**
 * Tests that the fields of a form showing HTML a value computes for its object - a macro, a report
 * - display it for the object the form shows now, see {@link OwnerDependentDisplay}: after the form
 * switched to another object, and after the object changed in another attribute.
 */
public class TestOwnerDependentFields extends AbstractSearchExpressionTest {

	private static final String ITEM = "TestScriptActions:Item";

	private static final String NAME = "name";

	/** A macro computing {@code <p>Item <b>name</b></p>...} for its object. */
	private static final String SUMMARY = "summary";

	private static final String REPORT = "report";

	/** An attribute the changes of the tests leave alone. */
	private static final String CODE = "plainCode";

	private static final String GREETING = "<p>Hello <b>{$model.get(`TestScriptActions:Item#name`)}</b></p>";

	private ReactContext _context;

	private RecordingScope _scope;

	private ViewChannel _input;

	private FormControl _form;

	private AttributeFieldControl _summary;

	private AttributeFieldControl _report;

	private AttributeFieldControl _code;

	private TLObject _anna;

	private TLObject _bart;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_anna = newObject(ITEM, "Anna");
		_bart = newObject(ITEM, "Bart");
		storeReport(_anna);
		storeReport(_bart);

		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_scope = new RecordingScope();
		_input = new DefaultViewChannel("input");
		_input.set(_anna);
		_form = new FormControl(_context, _anna, "no model", NoTokenHandling.INSTANCE);
		_form.setModelScope(_scope);
		_form.setInputChannel(_input);
		_summary = field(SUMMARY);
		_report = field(REPORT);
		_code = field(CODE);
		_form.attach();
	}

	@Override
	protected void tearDown() throws Exception {
		_form = null;
		_summary = null;
		_report = null;
		_code = null;
		_input = null;
		_scope = null;
		_context = null;
		_anna = null;
		_bart = null;
		super.tearDown();
	}

	/**
	 * A field bound from one object to another shows the HTML of the macro and of the report for
	 * the other object.
	 */
	public void testRebindShowsHtmlOfOtherObject() {
		assertShows(macro(), "Item <b>Anna</b>");
		assertShows(report(), "Hello <b>Anna</b>");

		_input.set(_bart);

		assertShows(macro(), "Item <b>Bart</b>");
		assertShows(report(), "Hello <b>Bart</b>");
	}

	/**
	 * A stored change of another attribute of the displayed object is shown by the macro in view
	 * mode.
	 */
	public void testStoredChangeInViewMode() {
		assertShows(macro(), "Item <b>Anna</b>");

		rename(_anna, "Annabel");

		assertShows(macro(), "Item <b>Annabel</b>");
		assertShows(report(), "Hello <b>Annabel</b>");
	}

	/**
	 * A change stored to the displayed object while it is edited is shown by the macro.
	 */
	public void testStoredChangeInEditMode() {
		assertTrue(_form.enterEditMode());
		assertShows(macro(), "Item <b>Anna</b>");

		rename(_anna, "Annabel");

		assertShows(macro(), "Item <b>Annabel</b>");
	}

	/**
	 * An object created after another one was displayed shows its own HTML.
	 */
	public void testNewObjectAfterAnother() {
		_input.set(_bart);
		assertShows(macro(), "Item <b>Bart</b>");

		TLObject dora = newObject(ITEM, "Dora");
		storeReport(dora);
		_input.set(dora);

		assertShows(macro(), "Item <b>Dora</b>");
		assertShows(report(), "Hello <b>Dora</b>");
	}

	/**
	 * Telling the fields the object they show neither reveals a field nor marks it invalid: an
	 * input whose value neither the user nor the change touched is not revealed and shows no error
	 * after entering the edit mode, a stored change of another attribute and a switch to another
	 * object.
	 */
	public void testNoRevealByObjectChange() {
		assertTrue(_form.enterEditMode());
		assertNotRevealed(_code);

		rename(_anna, "Annabel");
		assertNotRevealed(_code);

		_form.executeCancel();
		_input.set(_bart);
		assertTrue(_form.enterEditMode());
		assertNotRevealed(_code);
	}

	private void assertNotRevealed(AttributeFieldControl field) {
		AbstractFieldModel model = (AbstractFieldModel) ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
		assertFalse("The field must not be revealed by a change of its object.", model.isRevealed());
		assertFalse(model.hasError());
		assertNull(field.getChromeControl().scriptingScalarState().get(FormFieldState.ERROR__PROP));
	}

	private ReactControl macro() {
		ReactControl control = _summary.getInnerControl();
		assertTrue("Got " + control.getClass().getName(), control instanceof ReactRenderedHtmlControl);
		return control;
	}

	private ReactControl report() {
		ReactControl control = _report.getInnerControl();
		assertTrue("Got " + control.getClass().getName(), control instanceof ReactRenderedTextControl);
		return ((ReactRenderedTextControl) control).getDisplay();
	}

	private static void assertShows(ReactControl display, String html) {
		String shown = (String) display.scriptingScalarState().get(ReactHtmlControl.HTML);
		assertTrue("Expected '" + html + "' in: " + shown, shown != null && shown.contains(html));
	}

	private void rename(TLObject item, String name) {
		try (Transaction tx = kb().beginTransaction()) {
			item.tUpdateByName(NAME, name);
			tx.commit();
		}
		_scope.reportUpdate(item);
	}

	private void storeReport(TLObject item) {
		try (Transaction tx = kb().beginTransaction()) {
			item.tUpdateByName(REPORT, TemplateStorageMapping.INSTANCE.getBusinessObject(GREETING));
			tx.commit();
		}
	}

	private AttributeFieldControl field(String attribute) {
		AttributeFieldControl result = new AttributeFieldControl(_context, _form, _form, attribute, null, false, null);
		result.createChromeControl();
		return result;
	}

	/**
	 * Test suite with the model of the displayed attributes and the services the form needs.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestOwnerDependentFields.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules(FieldControlService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, ThemeFactory.Module.INSTANCE)));
	}

}
