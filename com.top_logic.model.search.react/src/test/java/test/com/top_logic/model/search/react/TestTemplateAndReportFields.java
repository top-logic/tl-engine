/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.react;

import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.util.ResKey;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.codeedit.CodeEditorLanguage;
import com.top_logic.layout.react.codeedit.ReactCodeEditorControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactRenderedTextControl;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.persistency.attribute.tempate.TemplateStorageMapping;
import com.top_logic.model.search.react.CodeAttributeControlProvider;
import com.top_logic.model.search.react.EvaluatedHtmlControlProvider;
import com.top_logic.model.search.react.I18NConstants;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests the fields of template attributes ({@link CodeAttributeControlProvider#TEMPLATE_TYPE}),
 * whose source is edited, and of report attributes ({@link EvaluatedHtmlControlProvider#REPORT_TYPE}),
 * whose source is edited while the field is editable and whose result for the object is displayed
 * otherwise.
 */
public class TestTemplateAndReportFields extends AbstractSearchExpressionTest {

	private static final String CMD_VALUE_CHANGED = ReactFormFieldControl.CMD_VALUE_CHANGED;

	private static final String VALUE = FieldValueArguments.VALUE;

	private static final String VALUE_STATE = FieldState.VALUE__PROP;

	private static final String ITEM = "TestScriptActions:Item";

	private static final String TEMPLATE = "template";

	private static final String REPORT = "report";

	private static final String GREETING = "<p>Hello <b>{$model.get(`TestScriptActions:Item#name`)}</b></p>";

	private static final String FAULTY = "<p>Hello {$model.get(</p>";

	private static final int INPUT_PANE = 0;

	private static final int DISPLAY_PANE = 1;

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		super.tearDown();
	}

	/**
	 * A template is edited as its HTML source, in as many lines as its multi-line annotation asks
	 * for; an entered source is stored, and a new field shows the same source again.
	 */
	public void testTemplateRoundTrip() {
		TLObject item = newObject(ITEM, "first");

		AttributeFieldModel model = new AttributeFieldModel(item, part(TEMPLATE));
		ReactControl editor = field(TEMPLATE, model);
		assertEditor(editor);
		assertEquals(Integer.valueOf(7), editor.scriptingScalarState().get(ReactCodeEditorControl.ROWS));

		try (Transaction tx = kb().beginTransaction()) {
			editor.executeCommand(CMD_VALUE_CHANGED, Map.of(VALUE, GREETING));
			tx.commit();
		}
		assertFalse(model.hasError());
		Object stored = item.tValueByName(TEMPLATE);
		assertTrue("Got " + stored, stored instanceof SearchExpression);
		assertTrue(EvaluatedHtmlControlProvider.html(item, stored).contains("Hello <b>first</b>"));

		ReactControl reloaded = field(TEMPLATE, new AttributeFieldModel(item, part(TEMPLATE)));
		assertEquals(GREETING, reloaded.scriptingScalarState().get(VALUE_STATE));
	}

	/**
	 * A template with a syntax error is reported at the field, with the description of the error,
	 * and is not stored.
	 */
	public void testFaultyTemplateRejected() {
		TLObject item = newObject(ITEM, "first");
		store(item, TEMPLATE, GREETING);

		AttributeFieldModel model = new AttributeFieldModel(item, part(TEMPLATE));
		ReactControl editor = field(TEMPLATE, model);
		try (Transaction tx = kb().beginTransaction()) {
			editor.executeCommand(CMD_VALUE_CHANGED, Map.of(VALUE, FAULTY));
			tx.commit();
		}

		assertTrue("The faulty template must be reported at the field.", model.hasError());
		ResKey error = model.getError();
		assertNotNull(error);
		assertEquals(I18NConstants.ERROR_UNREADABLE_TEXT__MESSAGE.getKey(), error.plain().getKey());
		assertEquals("The faulty template must not be stored.", GREETING, source(item, TEMPLATE));

		try (Transaction tx = kb().beginTransaction()) {
			editor.executeCommand(CMD_VALUE_CHANGED, Map.of(VALUE, "<p>Bye</p>"));
			tx.commit();
		}
		assertFalse("A corrected template clears the error.", model.hasError());
		assertEquals("<p>Bye</p>", source(item, TEMPLATE));
	}

	/**
	 * A report is displayed as the HTML its template computes for the object of the field while the
	 * field is not editable, and edited as its source while it is; the field switches in both
	 * directions when its editability changes.
	 */
	public void testReportSwitchesWithEditability() {
		TLObject item = newObject(ITEM, "first");
		store(item, REPORT, GREETING);

		AttributeFieldModel model = new AttributeFieldModel(item, part(REPORT));
		model.setEditable(false);
		ReactControl control = field(REPORT, model);
		assertTrue("Got " + control.getClass().getName(), control instanceof ReactRenderedTextControl);
		ReactRenderedTextControl report = (ReactRenderedTextControl) control;

		assertEquals(DISPLAY_PANE, report.getActiveIndex());
		assertDisplays(report, "Hello <b>first</b>");

		model.setEditable(true);
		assertEquals(INPUT_PANE, report.getActiveIndex());
		assertEditor(report.getInput());
		assertEquals(GREETING, report.getInput().scriptingScalarState().get(VALUE_STATE));

		model.setEditable(false);
		assertEquals(DISPLAY_PANE, report.getActiveIndex());
		assertDisplays(report, "Hello <b>first</b>");
	}

	/**
	 * The display of a report computes its HTML for the object of the field: two objects show
	 * different HTML, and a read-only table cell previews the first line of it.
	 */
	public void testReportPerObject() {
		TLObject first = newObject(ITEM, "first");
		TLObject second = newObject(ITEM, "second");
		store(first, REPORT, GREETING);
		store(second, REPORT, GREETING);

		ReactRenderedTextControl firstReport = displayedReport(first);
		ReactRenderedTextControl secondReport = displayedReport(second);
		assertDisplays(firstReport, "Hello <b>first</b>");
		assertDisplays(secondReport, "Hello <b>second</b>");

		ReactControl cell = FieldControlService.getInstance().createDisplayControl(_context,
			ColumnType.of(part(REPORT)), second, second.tValueByName(REPORT));
		assertTrue("Got " + cell.getClass().getName(), cell instanceof ReactCompactFieldControl);
		assertEquals("Hello second", ((ReactCompactFieldControl) cell).getPreviewText());
	}

	private ReactRenderedTextControl displayedReport(TLObject item) {
		AttributeFieldModel model = new AttributeFieldModel(item, part(REPORT));
		model.setEditable(false);
		return (ReactRenderedTextControl) field(REPORT, model);
	}

	private void store(TLObject item, String attribute, String source) {
		try (Transaction tx = kb().beginTransaction()) {
			item.tUpdateByName(attribute, TemplateStorageMapping.INSTANCE.getBusinessObject(source));
			tx.commit();
		}
	}

	private static String source(TLObject item, String attribute) {
		return TemplateStorageMapping.INSTANCE.getSpecification((SearchExpression) item.tValueByName(attribute));
	}

	private ReactControl field(String attribute, AttributeFieldModel model) {
		return FieldControlService.getInstance().createFieldControl(_context, part(attribute), model);
	}

	private static void assertEditor(ReactControl control) {
		assertTrue("Got " + control.getClass().getName(), control instanceof ReactCodeEditorControl);
		assertEquals(CodeEditorLanguage.HTML.clientId(),
			control.scriptingScalarState().get(ReactCodeEditorControl.LANGUAGE));
	}

	private static void assertDisplays(ReactRenderedTextControl report, String html) {
		Map<String, Object> state = report.getDisplay().scriptingScalarState();
		assertNull(state.get(ReactHtmlControl.ERROR));
		String shown = (String) state.get(ReactHtmlControl.HTML);
		assertTrue("Got " + shown, shown != null && shown.contains(html));
		assertFalse("The source of the template must not be shown: " + shown, shown.contains("$model"));
	}

	private static TLStructuredTypePart part(String attribute) {
		return TLModelUtil.findPart(ITEM + TLModelUtil.QUALIFIED_NAME_PART_SEPARATOR + attribute);
	}

	/**
	 * Test suite with the model of the edited attributes and the services resolving their fields.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestTemplateAndReportFields.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules(FieldControlService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, ThemeFactory.Module.INSTANCE)));
	}

}
