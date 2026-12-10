/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.configedit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.configedit.ConfigFieldIndex;
import com.top_logic.layout.configedit.ConfigListEditorControl;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.values.edit.Labels;
import com.top_logic.layout.form.values.edit.annotation.EntriesAsSelection;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests the display of a list property annotated with {@link EntriesAsSelection} in a
 * {@link ConfigEditorControl}.
 */
public class TestConfigEntrySelection extends TestCase {

	/** The colors to choose from. */
	public static class Colors extends Function0<List<String>> {
		@Override
		public List<String> apply() {
			return List.of("blue", "green", "red", "yellow");
		}
	}

	/** The shapes to choose from. */
	public static class Shapes extends Function0<List<String>> {
		@Override
		public List<String> apply() {
			return List.of("circle", "square", "triangle");
		}
	}

	/** Entry with one property, which holds several colors. */
	public interface ColorsEntry extends ConfigurationItem {

		/** Property name for {@link #getColors()}. */
		String COLORS = "colors";

		@Name(COLORS)
		@Format(CommaSeparatedStrings.class)
		@Options(fun = Colors.class)
		List<String> getColors();

		void setColors(List<String> value);
	}

	/** Entry that names one shape or several colors. */
	@DisplayOrder({ PickEntry.SHAPE, PickEntry.COLORS })
	public interface PickEntry extends ColorsEntry {

		/** Property name for {@link #getShape()}. */
		String SHAPE = "shape";

		@Name(SHAPE)
		@Options(fun = Shapes.class)
		String getShape();

		void setShape(String value);
	}

	/** Entry with a property that is not chosen among options. */
	public interface CommentedEntry extends ColorsEntry {

		/** Property name for {@link #getComment()}. */
		String COMMENT = "comment";

		@Name(COMMENT)
		String getComment();
	}

	/** Configuration with lists that are annotated as selections. */
	public interface SelectionConfig extends ConfigurationItem {

		/** Property name for {@link #getPalette()}. */
		String PALETTE = "palette";

		/** Property name for {@link #getPicks()}. */
		String PICKS = "picks";

		/** Property name for {@link #getCommented()}. */
		String COMMENTED = "commented";

		@Name(PALETTE)
		@EntriesAsSelection
		List<ColorsEntry> getPalette();

		@Name(PICKS)
		@EntriesAsSelection
		List<PickEntry> getPicks();

		@Name(COMMENTED)
		@EntriesAsSelection
		List<CommentedEntry> getCommented();
	}

	/**
	 * A field displays the values that all entries hold in its property: each value once, in the
	 * order of the entries.
	 */
	public void testAFieldDisplaysTheValuesOfAllEntries() {
		SelectionConfig config = TypedConfiguration.newConfigItem(SelectionConfig.class);
		config.getPicks().add(pick("square"));
		config.getPicks().add(pick(null, "red", "blue"));
		config.getPicks().add(pick("circle", "blue", "green"));
		config.getPicks().add(pick("square"));

		ReactFormGroupControl group = (ReactFormGroupControl) display(config, SelectionConfig.PICKS);

		assertEquals(List.of("square", "circle"), field(group, 0).getValue());
		assertEquals(List.of("red", "blue", "green"), field(group, 1).getValue());
	}

	/**
	 * A change replaces the entries: one entry for each value of a property that holds one value,
	 * one entry with all values of a property that holds several, in the display order of the
	 * properties.
	 */
	public void testAChangeWritesTheNormalForm() {
		SelectionConfig config = TypedConfiguration.newConfigItem(SelectionConfig.class);
		config.getPicks().add(pick(null, "red"));
		config.getPicks().add(pick("circle", "blue"));
		ConfigFieldIndex index = new ConfigFieldIndex();
		int[] changes = { 0 };
		index.observeChanges(() -> changes[0]++);

		ReactFormGroupControl group = (ReactFormGroupControl) display(config, SelectionConfig.PICKS, index, true);
		field(group, 0).setValue(List.of("triangle", "circle"));

		assertEquals(List.of(List.of("triangle"), List.of("circle"), List.of("red", "blue")), written(config));
		assertEquals(1, changes[0]);

		field(group, 1).setValue(List.of("yellow"));

		assertEquals(List.of(List.of("triangle"), List.of("circle"), List.of("yellow")), written(config));
		assertEquals(2, changes[0]);
	}

	/**
	 * A field without chosen value adds no entry, and the list is empty when no field holds a
	 * value.
	 */
	public void testAnEmptySelectionWritesNoEntry() {
		SelectionConfig config = TypedConfiguration.newConfigItem(SelectionConfig.class);
		config.getPicks().add(pick("circle"));
		config.getPicks().add(pick(null, "red"));

		ReactFormGroupControl group = (ReactFormGroupControl) display(config, SelectionConfig.PICKS);
		field(group, 1).setValue(List.of());
		assertEquals(List.of(List.of("circle")), written(config));

		field(group, 0).setValue(List.of());
		assertEquals(List.of(), config.getPicks());
	}

	/**
	 * A selection that equals the displayed one changes nothing: the entries keep the form in which
	 * they were written.
	 */
	public void testAnUnchangedSelectionKeepsTheEntries() {
		SelectionConfig config = TypedConfiguration.newConfigItem(SelectionConfig.class);
		PickEntry both = pick("circle", "red");
		config.getPicks().add(both);

		ReactFormGroupControl group = (ReactFormGroupControl) display(config, SelectionConfig.PICKS);
		field(group, 0).setValue(List.of("circle"));

		assertSame(both, config.getPicks().get(0));
	}

	/**
	 * The field of an entry type with one property stands directly under the label of the list
	 * property, without a group.
	 */
	public void testOnePropertyIsDisplayedAsTheFieldOfTheList() {
		SelectionConfig config = TypedConfiguration.newConfigItem(SelectionConfig.class);
		config.getPalette().add(colors("red"));
		config.getPalette().add(colors("blue", "red"));

		ReactFormFieldChromeControl field = (ReactFormFieldChromeControl) display(config, SelectionConfig.PALETTE);

		assertEquals(label(config, SelectionConfig.PALETTE), field.scriptingScalarState().get("label"));
		FieldModel model = ((ReactFormFieldControl) field.getField()).getFieldModel();
		assertEquals(List.of("red", "blue"), model.getValue());

		model.setValue(List.of("green", "red"));
		assertEquals(1, config.getPalette().size());
		assertEquals(List.of("green", "red"), config.getPalette().get(0).getColors());
	}

	/**
	 * The fields of an entry type with several properties are displayed in a group headed by the
	 * label of the list property, each field with the label of its property.
	 */
	public void testSeveralPropertiesAreDisplayedInAGroup() {
		SelectionConfig config = TypedConfiguration.newConfigItem(SelectionConfig.class);

		ReactFormGroupControl group = (ReactFormGroupControl) display(config, SelectionConfig.PICKS);

		assertEquals(label(config, SelectionConfig.PICKS), group.getHeader().scriptingScalarState().get("text"));
		ConfigurationItem entry = TypedConfiguration.newConfigItem(PickEntry.class);
		List<Object> labels = new ArrayList<>();
		for (ReactControl child : fields(group)) {
			labels.add(child.scriptingScalarState().get("label"));
		}
		assertEquals(List.of(label(entry, PickEntry.SHAPE), label(entry, PickEntry.COLORS)), labels);
	}

	/**
	 * A form that only displays the configuration displays the chosen values in fields that accept
	 * no change.
	 */
	public void testAReadOnlyFormDisplaysTheSelection() {
		SelectionConfig config = TypedConfiguration.newConfigItem(SelectionConfig.class);
		config.getPalette().add(colors("red"));

		ReactFormFieldChromeControl field =
			(ReactFormFieldChromeControl) display(config, SelectionConfig.PALETTE, new ConfigFieldIndex(), false);

		FieldModel model = ((ReactFormFieldControl) field.getField()).getFieldModel();
		assertEquals(List.of("red"), model.getValue());
		assertFalse(model.isEditable());
	}

	/**
	 * A list whose entry type has a property that is not chosen among options is displayed with its
	 * entries: a selection could not hold the value of that property.
	 */
	public void testAListWithOtherPropertiesIsDisplayedWithItsEntries() {
		SelectionConfig config = TypedConfiguration.newConfigItem(SelectionConfig.class);

		assertDisplayedWithEntries(display(config, SelectionConfig.COMMENTED));
	}

	/**
	 * A list that holds an entry of a sub type of the entry type is displayed with its entries:
	 * replacing the entry would lose its type.
	 */
	public void testAListWithAnEntryOfASubTypeIsDisplayedWithItsEntries() {
		SelectionConfig config = TypedConfiguration.newConfigItem(SelectionConfig.class);
		config.getPalette().add(pick("circle"));

		assertDisplayedWithEntries(display(config, SelectionConfig.PALETTE));
	}

	private static void assertDisplayedWithEntries(ReactControl display) {
		ReactFormGroupControl group = (ReactFormGroupControl) display;
		boolean entries = false;
		for (ReactControl child : group.displayedChildren()) {
			entries |= child instanceof ConfigListEditorControl;
		}
		assertTrue("The group of a collection holds the editor of its entries.", entries);
	}

	private ReactControl display(ConfigurationItem config, String property) {
		return display(config, property, new ConfigFieldIndex(), true);
	}

	/**
	 * The display of the given property in a form over the given configuration.
	 */
	private ReactControl display(ConfigurationItem config, String property, ConfigFieldIndex index,
			boolean editable) {
		ConfigEditorControl editor =
			new ConfigEditorControl(createTestContext(), config, Collections.emptySet(), false, index, editable);
		List<ReactControl> children = editor.displayedChildren();
		for (ReactControl child : children) {
			if (displays(child, config, property)) {
				return child;
			}
		}
		throw new AssertionError("No display of " + property);
	}

	private static boolean displays(ReactControl control, ConfigurationItem config, String property) {
		String label = label(config, property);
		if (control instanceof ReactFormGroupControl group) {
			return label.equals(group.getHeader().scriptingScalarState().get("text"));
		}
		return label.equals(control.scriptingScalarState().get("label"));
	}

	private static String label(ConfigurationItem config, String property) {
		return Labels.propertyLabel(config.descriptor().getProperty(property), false);
	}

	private static List<ReactControl> fields(ReactFormGroupControl group) {
		List<ReactControl> result = new ArrayList<>();
		for (ReactControl child : group.displayedChildren()) {
			if (child instanceof ReactFormFieldChromeControl) {
				result.add(child);
			}
		}
		return result;
	}

	/** The selection of the field with the given index in the given group. */
	private static FieldModel field(ReactFormGroupControl group, int index) {
		ReactFormFieldChromeControl chrome = (ReactFormFieldChromeControl) fields(group).get(index);
		return ((ReactFormFieldControl) chrome.getField()).getFieldModel();
	}

	/**
	 * The entries of the picks of the given configuration, each as the values of the one property
	 * in which it holds a value.
	 */
	private static List<List<String>> written(SelectionConfig config) {
		List<List<String>> result = new ArrayList<>();
		for (PickEntry entry : config.getPicks()) {
			boolean shape = !entry.getShape().isEmpty();
			assertTrue("An entry holds a value in exactly one property.", shape == entry.getColors().isEmpty());
			result.add(shape ? List.of(entry.getShape()) : entry.getColors());
		}
		return result;
	}

	private static PickEntry pick(String shape, String... colors) {
		PickEntry result = TypedConfiguration.newConfigItem(PickEntry.class);
		if (shape != null) {
			result.setShape(shape);
		}
		result.setColors(List.of(colors));
		return result;
	}

	private static ColorsEntry colors(String... colors) {
		ColorsEntry result = TypedConfiguration.newConfigItem(ColorsEntry.class);
		result.setColors(List.of(colors));
		return result;
	}

	private ReactContext createTestContext() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * The suite of this test, with the services a configuration form needs.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestConfigEntrySelection.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, MimeTypesModule.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
				ConfigControlService.Module.INSTANCE));
	}
}
