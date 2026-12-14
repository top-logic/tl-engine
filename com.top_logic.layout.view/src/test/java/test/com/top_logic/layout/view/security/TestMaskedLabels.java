/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactSelectFormFieldControl;
import com.top_logic.layout.react.control.form.ReactValueListControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.element.ValueLabel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.list.DataListElement;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnResolution;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnsConfig;
import com.top_logic.model.TLObject;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;

/**
 * Tests that the label of an object the current user may not discover does not reach the client,
 * whatever displays the value containing it: a field, its inherited value, a table cell, the search
 * and the export of a table, a list row, a text.
 *
 * <p>
 * Each display shows {@link #_category}, which the user may discover, and {@link #_hiddenCategory},
 * which the user may not discover. The state sent to the client names the former and shows the
 * placeholder for the latter.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestMaskedLabels extends AbstractModelAccessTest {

	/** The text a masked object is shown with. */
	private static final String MASKED = "*****";

	/** The name of {@link #_category}. */
	private static final String VISIBLE_NAME = "category";

	/** The name of {@link #_hiddenCategory}. */
	private static final String HIDDEN_NAME = "hiddenCategory";

	private static final String COLUMNS_TAG = "columns";

	private static final String LIST_TAG = "data-list";

	/** What {@link NamingDisplay} writes before the name of an object. */
	private static final String NAMING_PREFIX = "#";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(CATEGORIES, List.of(_category, _hiddenCategory));
			_project.tUpdateByName(CATEGORY_REF, _hiddenCategory);
			tx.commit();
		}
	}

	/** The inherited value of a field, a single object. */
	public void testInheritedValue() {
		becomeUser(_responsible);
		for (ReactFieldControlProvider provider : providers()) {
			ReactFormFieldControl control = field(provider, false, null);
			control.setFallbackValue(_hiddenCategory);
			assertEquals(MASKED, control.formatValue(_hiddenCategory));
			assertMasked(control);

			control.setFallbackValue(_category);
			assertTrue(control.stateAsJSON(), control.stateAsJSON().contains(VISIBLE_NAME));
		}
	}

	/** The inherited value of a field, several objects. */
	public void testInheritedValues() {
		becomeUser(_responsible);
		for (ReactFieldControlProvider provider : providers()) {
			ReactFormFieldControl control = field(provider, true, List.of());
			control.setFallbackValue(values());
			assertShowsBoth(control);
		}
	}

	/** The value of a field showing it by its label. */
	public void testLabelField() {
		becomeUser(_responsible);
		assertMasked(field(FieldControlRegistry.LABEL, false, _hiddenCategory));
		assertShowsBoth(field(FieldControlRegistry.LABEL, true, values()));
	}

	/** The value of a field handing it to the client as it is. */
	public void testTextField() {
		becomeUser(_responsible);
		assertMasked(field(FieldControlRegistry.TEXT, false, _hiddenCategory));

		FieldModel model = new AbstractFieldModel(null);
		ReactControl control = FieldControlRegistry.TEXT.createField(context(), spec(false), model);
		model.setValue(_hiddenCategory);
		assertMasked(control);
	}

	/** Several values, each displayed by a control of its own. */
	public void testValueList() {
		becomeUser(_responsible);
		ReactControl control = FieldControlRegistry.getInstance().createControl(context(), spec(true),
			new AbstractFieldModel(values()), (context, field, model) -> FieldControlRegistry.LABEL
				.createControl(context, field, model));
		assertTrue(control instanceof ReactValueListControl);
		assertShowsBoth(control);

		((ReactValueListControl) control).setFallbackValue(values());
		assertShowsBoth(control);
	}

	/** The options, the value and the inherited value of a selection by a plain select element. */
	public void testSelectField() {
		becomeUser(_responsible);
		SimpleSelectFieldModel model =
			new SimpleSelectFieldModel(_hiddenCategory, List.of(_category, _hiddenCategory), false);
		ReactSelectFormFieldControl control =
			new ReactSelectFormFieldControl(context(), model, MetaLabelProvider.INSTANCE);
		assertShowsBoth(control);

		control.setFallbackValue(_hiddenCategory);
		assertShowsBoth(control);

		// A value that is none of the options is offered, too.
		model.setOptions(List.of(_category));
		assertShowsBoth(control);
	}

	/** The line of text standing for a value where its control has no room. */
	public void testPreview() {
		becomeUser(_responsible);
		ReactFieldControlProvider large = new ReactFieldControlProvider() {
			@Override
			public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
				return FieldControlRegistry.LABEL.createControl(context, field, model);
			}

			@Override
			public boolean editsCollections() {
				return true;
			}

			@Override
			public boolean isLarge(FieldSpec field) {
				return true;
			}
		};
		assertEquals(MASKED, large.previewText(spec(false), _hiddenCategory));
		assertEquals(VISIBLE_NAME + ", " + MASKED, large.previewText(spec(true), values()));
		assertShowsBoth(FieldControlRegistry.getInstance().createControl(context(), spec(true).setCompact(true),
			new AbstractFieldModel(values()), large));
	}

	/** The cell, the search text and the export of a column displaying its values by their type. */
	public void testColumn() throws ConfigurationException {
		becomeUser(_responsible);
		assertColumn("", VISIBLE_NAME);
	}

	/**
	 * The cell, the search text and the export of a column with a display of its own: the display is
	 * not given the masked object.
	 */
	public void testColumnWithDisplay() throws ConfigurationException {
		becomeUser(_responsible);
		assertColumn("<display class='" + NamingDisplay.class.getName() + "'/>", NAMING_PREFIX + VISIBLE_NAME);
	}

	private void assertColumn(String display, String visibleLabel) throws ConfigurationException {
		List<ColumnSetup> columns = columns("<" + COLUMNS_TAG + ">"
			+ "<column attribute='" + CATEGORY_REF + "'>" + display + "</column>"
			+ "<column attribute='" + CATEGORIES + "'>" + display + "</column>"
			+ "</" + COLUMNS_TAG + ">");
		Column<Object, ?> single = columns.get(0).buildColumn();
		assertMasked(cell(single));
		assertEquals(MASKED, single.searchText(_project));
		assertEquals(MASKED, columns.get(0).text().apply(_hiddenCategory));
		assertEquals(MASKED, single.exportValue(_project));

		Column<Object, ?> several = columns.get(1).buildColumn();
		assertMasked(cell(several));
		assertTrue(cell(several).stateAsJSON(), cell(several).stateAsJSON().contains(visibleLabel));
		assertText(visibleLabel, several.searchText(_project));
		assertText(visibleLabel, columns.get(1).text().apply(values()));
		Object exported = several.exportValue(_project);
		if (exported instanceof Collection<?> elements) {
			assertEquals(2, elements.size());
			assertTrue(elements.contains(_category));
			assertTrue(elements.contains(MASKED));
		} else {
			assertText(visibleLabel, (String) exported);
		}
	}

	/** The export of a column whose values the user may discover hands out the values themselves. */
	public void testExportOfDiscoverableValues() throws ConfigurationException {
		becomeUser(_root);
		Column<Object, ?> column =
			columns("<" + COLUMNS_TAG + "><column attribute='" + CATEGORY_REF + "'/></" + COLUMNS_TAG + ">").get(0)
				.buildColumn();
		assertSame(_hiddenCategory, column.exportValue(_project));
	}

	/** The line of a list row showing an attribute of the object of the row. */
	public void testListLine() throws ConfigurationException {
		becomeUser(_responsible);
		DataListElement.Config config = (DataListElement.Config) read(LIST_TAG, DataListElement.Config.class,
			"<" + LIST_TAG + "><rows>all(`" + qualified(PROJECT) + "`)</rows>"
				+ "<lines><line attribute='" + CATEGORIES + "'/></lines></" + LIST_TAG + ">");
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestMaskedLabels.class);
		DataListElement element = (DataListElement) context.getInstance(config);
		context.checkErrors();
		ReactControl list = (ReactControl) element.createControl(new DefaultViewContext(context()));
		assertShowsBoth(list);
	}

	/** The text a view shows a value as. */
	public void testValueLabel() {
		becomeUser(_responsible);
		assertEquals(MASKED, ValueLabel.label(_hiddenCategory));
		assertEquals(VISIBLE_NAME, ValueLabel.label(_category));
		assertText(VISIBLE_NAME, ValueLabel.label(values()));
	}

	/** The inputs showing the inherited value as placeholder of the empty input. */
	private static List<ReactFieldControlProvider> providers() {
		return Arrays.asList(FieldControlRegistry.TEXT, FieldControlRegistry.LABEL);
	}

	private List<Object> values() {
		return new ArrayList<>(List.of(_category, _hiddenCategory));
	}

	private static ReactFormFieldControl field(ReactFieldControlProvider provider, boolean multiple, Object value) {
		return (ReactFormFieldControl) provider.createField(context(), spec(multiple), new AbstractFieldModel(value));
	}

	private static FieldSpec spec(boolean multiple) {
		return FieldSpec.of(Object.class, "field").setMultiple(multiple);
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	private ReactControl cell(Column<Object, ?> column) {
		CellContent content = column.renderCell(_project);
		if (content instanceof CellContent.Text text) {
			return new ReactTextControl(context(), text.text());
		}
		return ((CellControlFactory) ((CellContent.Raw) content).payload()).create(context());
	}

	/** The state sent to the client shows the placeholder and the discoverable object. */
	private static void assertShowsBoth(ReactControl control) {
		assertMasked(control);
		String json = control.stateAsJSON();
		assertTrue(json, json.contains(VISIBLE_NAME));
	}

	/** The state sent to the client shows the placeholder in place of the masked object. */
	private static void assertMasked(ReactControl control) {
		String json = control.stateAsJSON();
		assertFalse(json, json.contains(HIDDEN_NAME));
		assertTrue(json, json.contains(MASKED));
	}

	private static void assertText(String visibleLabel, String text) {
		assertFalse(text, text.contains(HIDDEN_NAME));
		assertTrue(text, text.contains(MASKED));
		assertTrue(text, text.contains(visibleLabel));
	}

	private static List<ColumnSetup> columns(String columns) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestMaskedLabels.class);
		ColumnsConfig config = (ColumnsConfig) read(COLUMNS_TAG, ColumnsConfig.class, columns);
		List<ColumnDeclaration> declarations = ColumnDeclarations.instantiate(context, config);
		context.checkErrors();
		return ColumnDeclarations.resolve(declarations, new ColumnResolution(type(PROJECT), null));
	}

	private static ConfigurationItem read(String tag, Class<?> configType, String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestMaskedLabels.class);
		Map<String, ConfigurationDescriptor> descriptors = new HashMap<>();
		descriptors.put(tag, TypedConfiguration.getConfigurationDescriptor(configType));
		ConfigurationItem result =
			new ConfigurationReader(context, descriptors).setSource(CharacterContents.newContent(xml)).read();
		context.checkErrors();
		return result;
	}

	/**
	 * Display writing the name of every object it is given, without asking whether the user may
	 * discover it.
	 */
	public static final class NamingDisplay implements ReactControlProvider, LabelProvider {

		@Override
		public ReactControl createControl(ReactContext context, Object model) {
			return new ReactTextControl(context, getLabel(model));
		}

		@Override
		public String getLabel(Object object) {
			return NAMING_PREFIX + ((TLObject) object).tValueByName(NAME);
		}
	}

	/**
	 * The test suite, additionally starting the services building the fields and columns.
	 */
	public static Test suite() {
		return suiteWith(TestMaskedLabels.class, TypeIndex.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}
}
