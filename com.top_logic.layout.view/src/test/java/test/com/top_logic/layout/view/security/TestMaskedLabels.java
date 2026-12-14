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
import java.util.function.Consumer;

import junit.framework.Test;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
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
import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactSelectFormFieldControl;
import com.top_logic.layout.react.control.form.ReactValueListControl;
import com.top_logic.layout.react.control.identity.ObjectIdIndex;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.MenuRenderer;
import com.top_logic.layout.react.control.overlay.ReactMenuControl;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.scripting.ScriptingTreeProjector;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.MenuRegionControl;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.layout.view.element.AdaptiveDetailElement;
import com.top_logic.layout.view.element.ValueLabel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.list.DataListElement;
import com.top_logic.layout.view.model.CommandItemActivation;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnResolution;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnsConfig;
import com.top_logic.layout.view.tiles.TileLabelProvider;
import com.top_logic.model.TLObject;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;

/**
 * Tests that the label of an object the current user may not discover does not reach the client,
 * whatever displays the value containing it: a field, its inherited value, a table cell, the search
 * and the export of a table, a list row, the head of a menu, a text.
 *
 * <p>
 * Each display shows {@link #_category}, which the user may discover, and {@link #_hiddenCategory},
 * which the user may not discover. The state sent to the client names the former and shows the
 * placeholder for the latter. The same holds for the headless projection of the display, and for the
 * value of an attribute the user may not read.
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

	/** The value of {@link #BUDGET} the {@link #_roleless} user may not read as viewer of {@link #_project}. */
	private static final String BUDGET_VALUE = "budget-of-project";

	/** The channel whose value a view names. */
	private static final String CHANNEL = "shown";

	/** What {@link NamingDisplay} writes before the name of an object. */
	private static final String NAMING_PREFIX = "#";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(CATEGORIES, List.of(_category, _hiddenCategory));
			_project.tUpdateByName(CATEGORY_REF, _hiddenCategory);
			_project.tUpdateByName(VIEWER, _roleless);
			_project.tUpdateByName(BUDGET, BUDGET_VALUE);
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
		// The renderer of the export writes each value by its label.
		List<String> exported = new ArrayList<>();
		for (Object element : (Collection<?>) several.exportValue(_project)) {
			exported.add(MetaLabelProvider.INSTANCE.getLabel(element));
		}
		assertEquals(2, exported.size());
		assertTrue(exported.toString(), exported.containsAll(List.of(visibleLabel, MASKED)));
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
		assertShowsBoth(list("<lines><line attribute='" + CATEGORIES + "'/></lines>"));
	}

	/** An attribute the user may not read on the object of the row is shown by the placeholder. */
	public void testListLineOfUnreadableAttribute() throws ConfigurationException {
		for (String config : List.of("<lines><line attribute='" + BUDGET + "'/></lines>",
			"<trailing attribute='" + BUDGET + "'/>")) {
			becomeUser(_root);
			String allowed = list(config).stateAsJSON();
			assertTrue(allowed, allowed.contains(BUDGET_VALUE));

			becomeUser(_roleless);
			String denied = list(config).stateAsJSON();
			assertFalse(denied, denied.contains(BUDGET_VALUE));
			assertTrue(denied, denied.contains(MASKED));
		}
	}

	private static ReactControl list(String content) throws ConfigurationException {
		DataListElement.Config config = (DataListElement.Config) read(LIST_TAG, DataListElement.Config.class,
			"<" + LIST_TAG + "><rows>all(`" + qualified(PROJECT) + "`)</rows>" + content + "</" + LIST_TAG + ">");
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestMaskedLabels.class);
		DataListElement element = (DataListElement) context.getInstance(config);
		context.checkErrors();
		return (ReactControl) element.createControl(new DefaultViewContext(context()));
	}

	/**
	 * The headless projection, which an agent reads on behalf of the user, holds the placeholder in
	 * place of the masked object, at any depth of a value.
	 */
	public void testHeadlessProjection() {
		becomeUser(_responsible);
		for (ProjectionMode mode : ProjectionMode.values()) {
			assertEquals(MASKED, projectedValue(_hiddenCategory, mode));
			assertSame(_category, projectedValue(_category, mode));
			assertEquals(List.of(_category, MASKED), projectedValue(values(), mode));
			assertEquals(Map.of("entries", List.of(MASKED)),
				projectedValue(Map.of("entries", List.of(_hiddenCategory)), mode));
		}

		becomeUser(_root);
		assertSame(_hiddenCategory, projectedValue(_hiddenCategory, ProjectionMode.KEY));
	}

	private static Object projectedValue(Object value, ProjectionMode mode) {
		return ScriptingTreeProjector.nodeState(new ValueControl(null, value), mode).get(ValueControl.VALUE);
	}

	/** The name of a control showing an object is the placeholder for a masked one. */
	public void testHeadlessName() {
		becomeUser(_responsible);
		assertEquals(MASKED, ScriptingTreeProjector.nameOf(new ValueControl(_hiddenCategory, null)));
		assertEquals(VISIBLE_NAME, ScriptingTreeProjector.nameOf(new ValueControl(_category, null)));
	}

	/** A projected entry of a masked object carries neither its key nor its label. */
	public void testHeadlessIdentity() {
		becomeUser(_responsible);
		for (ProjectionMode mode : ProjectionMode.values()) {
			Map<String, Object> masked = new HashMap<>();
			ScriptingModelKey.putIdentity(masked, mode, new ObjectIdIndex(() -> "v1"), null, _hiddenCategory,
				ScriptingModelKey.ID, "v1");
			assertEquals(Boolean.TRUE, masked.get(ScriptingModelKey.MASKED));
			assertNull(masked.get(ScriptingModelKey.KEY));
			assertFalse(masked.toString(), masked.toString().contains(HIDDEN_NAME));

			Map<String, Object> visible = new HashMap<>();
			ScriptingModelKey.putIdentity(visible, mode, new ObjectIdIndex(() -> "v1"), null, _category,
				ScriptingModelKey.ID, "v1");
			assertNull(visible.get(ScriptingModelKey.MASKED));
		}
	}

	/** The value of a channel named by an avatar, a link and the trail of a breadcrumb. */
	public void testChannelValue() throws ConfigurationException {
		becomeUser(_responsible);
		assertMasked(view("<avatar input='" + CHANNEL + "'/>", _hiddenCategory));
		assertMasked(view("<scroll-link input='" + CHANNEL + "'/>", _hiddenCategory));
		assertShowsBoth(view("<breadcrumb path='" + CHANNEL + "'/>", values()));
	}

	/** The name and the login at the head of a menu. */
	public void testMenuHead() throws ConfigurationException {
		becomeUser(_responsible);
		List<MenuEntry> shown = new ArrayList<>();
		ReactControl menu = view("<menu identity-name='" + CHANNEL + "' identity-login='" + CHANNEL + "'><text/>"
			+ "<commands><generic-command name='any'/></commands></menu>", _hiddenCategory, shown);
		menu.executeCommand(MenuRegionControl.CMD_OPEN_MENU, Map.of());
		assertFalse(shown.isEmpty());
		assertMasked(new ReactMenuControl(context(), "anchor", shown, id -> {
			// Nothing selected.
		}, () -> {
			// Nothing closed.
		}));
	}

	/** The text naming the object selected at the level of a detail view. */
	public void testSelectedObject() throws ConfigurationException {
		becomeUser(_responsible);
		AdaptiveDetailElement detail = (AdaptiveDetailElement) element("<adaptive-detail selection='" + CHANNEL
			+ "'><selector><text/></selector><detail><text/></detail></adaptive-detail>");
		assertEquals(MASKED, detail.label(_hiddenCategory));
		assertEquals(VISIBLE_NAME, detail.label(_category));
	}

	/** The title of a tile and the action opening it. */
	public void testTile() {
		becomeUser(_responsible);
		assertEquals(ResKey.text(MASKED), TileLabelProvider.toLabel(_hiddenCategory));
		assertEquals(ResKey.text(VISIBLE_NAME), TileLabelProvider.toLabel(_category));

		CommandItemActivation activation = new CommandItemActivation(new ViewCommandModel(null, (context, input) -> {
			// Nothing to do.
		}, TypedConfiguration.newConfigItem(ViewCommand.Config.class), null, ViewExecutabilityRule.ALWAYS_EXECUTABLE));
		assertText("", activation.action(_hiddenCategory).label());
		String visible = activation.action(_category).label();
		assertTrue(visible, visible.contains(VISIBLE_NAME));
	}

	private static ReactControl view(String xml, Object value) throws ConfigurationException {
		return view(xml, value, new ArrayList<>());
	}

	/**
	 * The control of the given element, with the given value on {@link #CHANNEL}.
	 *
	 * @param shown
	 *        Receives the entries of a menu the control opens.
	 */
	private static ReactControl view(String xml, Object value, List<MenuEntry> shown) throws ConfigurationException {
		ViewContext context =
			new DefaultViewContext(context()).withContextMenuOpener(new ContextMenuOpener(new MenuRecorder(shown)));
		ViewChannel channel = new DefaultViewChannel(CHANNEL);
		channel.set(value);
		context.registerChannel(CHANNEL, channel);
		return (ReactControl) element(xml).createControl(context);
	}

	private static UIElement element(String xml) throws ConfigurationException {
		ViewElement.Config config = ViewLoader
			.parseConfig(List.of(CharacterContents.newContent("<view>" + xml + "</view>", "test-masked.view.xml")));
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestMaskedLabels.class);
		UIElement result = context.getInstance(config.getContent());
		context.checkErrors();
		return result;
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

	/** Control with a model and a value in its state. */
	private static final class ValueControl extends ReactControl {

		static final String VALUE = "value";

		ValueControl(Object model, Object value) {
			super(context(), model, "TLTest");
			putState(VALUE, value);
		}
	}

	/** {@link MenuRenderer} keeping the entries of the shown menu. */
	private static final class MenuRecorder implements MenuRenderer {

		private final List<MenuEntry> _shown;

		MenuRecorder(List<MenuEntry> shown) {
			_shown = shown;
		}

		@Override
		public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler, Runnable closeHandler) {
			_shown.addAll(items);
		}

		@Override
		public void show(String anchorId, List<MenuEntry> items, Consumer<String> selectHandler,
				Runnable closeHandler) {
			_shown.addAll(items);
		}

		@Override
		public void hide() {
			// Nothing to hide.
		}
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
