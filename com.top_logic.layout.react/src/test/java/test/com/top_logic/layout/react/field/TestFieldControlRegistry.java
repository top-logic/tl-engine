/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.field;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactBinaryFieldControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactFileChipsControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.form.ReactValueListControl;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests looking up the control that edits a value of a given type.
 */
public class TestFieldControlRegistry extends TestCase {

	/** An icon a search box carries. */
	private static final String SEARCH_ICON = "css:fa-solid fa-magnifying-glass";

	private FieldControlRegistry _registry;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_registry = FieldControlRegistry.getInstance();
	}

	/**
	 * The types the platform edits itself have a control.
	 */
	public void testPlatformTypes() {
		assertNotNull("A text has a control", _registry.lookup(String.class));
		assertNotNull("A truth value has a control", _registry.lookup(Boolean.class));
		assertNotNull("A number has a control", _registry.lookup(Integer.class));
		assertNotNull("A date has a control", _registry.lookup(Date.class));
		assertNotNull("An internationalized text has a control", _registry.lookup(ResKey.class));
	}

	/**
	 * A binary value is edited by the binary control registered for the application type of the
	 * platform's binary datatype, {@link BinaryDataSource}, which also serves a {@link BinaryData}
	 * value, and not as text.
	 */
	public void testBinaryValueTypes() {
		ReactFieldControlProvider binary = _registry.lookup(BinaryDataSource.class);
		assertNotNull("A binary data source has a control", binary);
		assertNotSame("A binary value is not edited as text", FieldControlRegistry.TEXT, binary);
		assertSame("A binary data is a binary data source", binary, _registry.lookup(BinaryData.class));

		ReactControl control = _registry.createControl(context(), FieldSpec.of(BinaryDataSource.class, "File"),
			new AbstractFieldModel(null));
		assertInstanceof(ReactBinaryFieldControl.class, control);
	}

	/**
	 * The files of a multi-valued binary field are displayed as chips by default, edited as a whole
	 * by one control.
	 */
	public void testMultipleBinaryValuesAreChips() {
		FieldSpec field = FieldSpec.of(BinaryDataSource.class, "Files").setMultiple(true);

		ReactControl control = _registry.createControl(context(), field, new AbstractFieldModel(null));

		assertInstanceof(ReactFileChipsControl.class, control);
		assertTrue("The chips edit the whole collection",
			_registry.lookup(BinaryDataSource.class).editsCollections());
	}

	/**
	 * The provider editing one file at a time displays a multi-valued binary field as a list of
	 * single-file controls.
	 */
	public void testMultipleBinaryValuesAsList() {
		FieldSpec field = FieldSpec.of(BinaryDataSource.class, "Files").setMultiple(true);

		ReactControl control = _registry.createControl(context(), field,
			new AbstractFieldModel(List.of(file("a.txt"))), FieldControlRegistry.BINARY);

		assertInstanceof(ReactValueListControl.class, control);
	}

	/**
	 * In a compact display, a table cell for instance, the chips of a multi-valued binary field are
	 * displayed in place, told that they have little room; the names of the files remain their
	 * preview.
	 */
	public void testCompactMultipleBinaryValues() {
		FieldSpec field = FieldSpec.of(BinaryDataSource.class, "Files").setMultiple(true).setCompact(true);
		ReactFieldControlProvider provider = _registry.lookup(BinaryDataSource.class);
		List<BinaryData> files = List.of(file("a.txt"), file("b.xml"));

		assertFalse("The chips wrap within a cell", FieldControlRegistry.isLarge(field, provider));
		ReactControl control = _registry.createControl(context(), field, new AbstractFieldModel(files));
		assertInstanceof(ReactFileChipsControl.class, control);
		assertTrue("The chips know they are in little room", ((ReactFileChipsControl) control).isCompact());

		assertEquals("a.txt, b.xml", FieldControlRegistry.previewText(field, provider, files));
		assertFalse(FieldControlRegistry.isEmpty(field, provider, files));
		assertTrue(FieldControlRegistry.isEmpty(field, provider, List.of()));

		FieldSpec single = FieldSpec.of(BinaryDataSource.class, "File").setCompact(true);
		assertFalse("A single file fits a line", FieldControlRegistry.isLarge(single, provider));
		assertEquals("a.txt", FieldControlRegistry.previewText(single, provider, file("a.txt")));
	}

	/**
	 * In a compact display, the list of one file control per file needs more room than a cell: the
	 * cell shows the names of the files and opens the list in a dialog.
	 */
	public void testCompactMultipleBinaryValuesAsList() {
		FieldSpec field = FieldSpec.of(BinaryDataSource.class, "Files").setMultiple(true).setCompact(true);

		ReactControl control = _registry.createControl(context(), field,
			new AbstractFieldModel(List.of(file("a.txt"), file("b.xml"))), FieldControlRegistry.BINARY);

		assertInstanceof(ReactCompactFieldControl.class, control);
		assertEquals("a.txt, b.xml", ((ReactCompactFieldControl) control).getPreviewText());
	}

	/**
	 * A field that is not compact has all the room it needs.
	 */
	public void testFieldWithRoomIsNotCompact() {
		ReactControl control = _registry.createControl(context(),
			FieldSpec.of(BinaryDataSource.class, "Files").setMultiple(true), new AbstractFieldModel(null));

		assertFalse(((ReactFileChipsControl) control).isCompact());
	}

	/**
	 * The accepted file types of the field restrict the file picker of the created control, as an
	 * HTML accept attribute.
	 */
	public void testAcceptedTypesReachTheControl() {
		FieldSpec multiple =
			FieldSpec.of(BinaryDataSource.class, "Files").setMultiple(true).setAcceptedTypes("*.xml,image/*");
		ReactControl chips = _registry.createControl(context(), multiple, new AbstractFieldModel(null));
		assertEquals("image/*,.xml", chips.scriptingScalarState().get(UploadSupport.ACCEPT));

		FieldSpec single = FieldSpec.of(BinaryDataSource.class, "File").setAcceptedTypes("*.pdf");
		ReactControl binary = _registry.createControl(context(), single, new AbstractFieldModel(null));
		assertEquals(".pdf", binary.scriptingScalarState().get(UploadSupport.ACCEPT));

		assertEquals("An element is described like the field", "*.xml,image/*",
			multiple.elementSpec().getAcceptedTypes());
	}

	private static BinaryData file(String name) {
		return BinaryDataFactory.createBinaryData(name.getBytes(StandardCharsets.UTF_8), "text/plain", name);
	}

	/**
	 * A primitive type is edited by the control of its wrapper, so a property declared {@code int} and
	 * one declared {@link Integer} are edited the same way.
	 */
	public void testPrimitivesUseTheirWrapper() {
		assertSame(_registry.lookup(Integer.class), _registry.lookup(int.class));
		assertSame(_registry.lookup(Boolean.class), _registry.lookup(boolean.class));
		assertSame(_registry.lookup(Double.class), _registry.lookup(double.class));
	}

	/**
	 * A control registered for a type serves its subtypes, so every number kind is covered by the one
	 * registration for {@link Number}.
	 */
	public void testSubtypesInheritTheControl() {
		ReactFieldControlProvider number = _registry.lookup(Number.class);
		assertNotNull(number);
		assertSame("A long is a number", number, _registry.lookup(Long.class));
		assertSame("A double is a number", number, _registry.lookup(Double.class));
	}

	/**
	 * A type nothing is registered for has no control, so the caller can fall back.
	 */
	public void testUnknownType() {
		assertNull("Nothing edits an arbitrary object", _registry.lookup(Object.class));
		assertNull("Nothing is looked up without a type", _registry.lookup(null));
	}

	/**
	 * A value no control is registered for, that is no text, is displayed read-only by its label,
	 * not by a text input over its string representation that would write a text back.
	 */
	public void testUnknownValueIsDisplayedByItsLabel() {
		FieldSpec field = FieldSpec.of(Formatted.class, "Description");
		AbstractFieldModel model = new AbstractFieldModel(new Formatted("<p>Hello</p>"));

		ReactControl control = _registry.createControl(context(), field, model);

		assertInstanceof(ReactTextInputControl.class, control);
		FieldModel displayed = ((ReactTextInputControl) control).getFieldModel();
		assertEquals("The value is shown by its label", "<p>Hello</p>", displayed.getValue());
		assertTrue("The underlying value stays editable", model.isEditable());
		assertFalse("A text cannot be turned into the value, the value is not edited", displayed.isEditable());

		model.setValue(new Formatted("<p>Bye</p>"));
		assertEquals("The display follows the value", "<p>Bye</p>", displayed.getValue());
	}

	/**
	 * A form switching to edit mode makes the field's model editable; a value displayed by its
	 * label stays read-only, so no typed text reaches the model.
	 */
	public void testLabelStaysReadOnlyInEditMode() {
		AbstractFieldModel model = new AbstractFieldModel(new Formatted("Hello"));
		model.setEditable(false);
		ReactControl control =
			_registry.createControl(context(), FieldSpec.of(Formatted.class, "Description"), model);
		assertEquals(Boolean.FALSE, control.scriptingScalarState().get(FieldState.EDITABLE__PROP));

		model.setEditable(true);

		assertEquals("Edit mode does not offer the value for editing", Boolean.FALSE,
			control.scriptingScalarState().get(FieldState.EDITABLE__PROP));
		assertEquals("Hello", ((ReactTextInputControl) control).getFieldModel().getValue());
		assertTrue("The value is untouched", model.getValue() instanceof Formatted);
	}

	/**
	 * The values of a multi-valued field no control is registered for are displayed as one text,
	 * their labels separated by commas.
	 */
	public void testUnknownValuesAreDisplayedAsOneText() {
		FieldSpec field = FieldSpec.of(Formatted.class, "Descriptions").setMultiple(true);
		AbstractFieldModel model = new AbstractFieldModel(List.of(new Formatted("a"), new Formatted("b")));

		ReactControl control = _registry.createControl(context(), field, model);

		assertInstanceof(ReactTextInputControl.class, control);
		assertEquals("a, b", ((ReactTextInputControl) control).getFieldModel().getValue());
	}

	/**
	 * A value without a label, such as an object that has no name yet, is left out together with its
	 * separator.
	 */
	public void testValuesWithoutLabelAreLeftOut() {
		FieldSpec field = FieldSpec.of(Formatted.class, "Type").setMultiple(true);
		ReactControl control = _registry.createControl(context(), field, new AbstractFieldModel(
			List.of(new Formatted(""), new Formatted("a"), new Formatted(""), new Formatted("b"))),
			FieldControlRegistry.LABEL);

		assertEquals("a, b", control.scriptingScalarState().get(FieldState.VALUE__PROP));
	}

	/**
	 * A text and a value of unknown type are still edited as text.
	 */
	public void testTextFallback() {
		AbstractFieldModel model = new AbstractFieldModel("Hello");
		ReactControl control = _registry.createControl(context(), FieldSpec.of(Object.class, "Value"), model);

		assertInstanceof(ReactTextInputControl.class, control);
		assertSame("A value of unknown type is edited as it is", model,
			((ReactTextInputControl) control).getFieldModel());
	}

	/**
	 * A registration replaces the control for its type.
	 */
	public void testRegistrationWins() {
		FieldControlRegistry registry = new FieldControlRegistry() {
			// A separate registry, so the replacement does not affect the shared one.
		};
		ReactFieldControlProvider replacement = (context, field, model) -> null;

		registry.register(String.class, replacement);

		assertSame(replacement, registry.lookup(String.class));
		assertSame("The shared registry is untouched",
			FieldControlRegistry.getInstance().lookup(String.class),
			FieldControlRegistry.getInstance().lookup(String.class));
	}

	/**
	 * The type decides the control; the remaining specification is display detail.
	 */
	public void testSpecCarriesDisplayHints() {
		FieldSpec field = FieldSpec.of(String.class, "Name")
			.setMandatory(true)
			.setMultilineRows(5);

		assertEquals(String.class, field.getValueType());
		assertEquals("Name", field.getLabel());
		assertTrue(field.isMandatory());
		assertEquals(5, field.getMultilineRows());
		assertTrue("A field is editable unless stated otherwise", field.isEditable());
		assertNull("A value is entered freely unless options are stated", field.getOptions());
	}

	/**
	 * A field holding one value is edited by the control of its type, directly.
	 */
	public void testSingleValueUsesTheElementControl() {
		FieldSpec field = FieldSpec.of(String.class, "Name");

		assertInstanceof(ReactTextInputControl.class, createControl(field, FieldControlRegistry.TEXT));
	}

	/**
	 * A field holding several values whose control edits one value at a time is displayed as a list
	 * of such controls.
	 */
	public void testMultipleValuesBecomeAList() {
		FieldSpec field = FieldSpec.of(String.class, "Names").setMultiple(true);

		assertInstanceof(ReactValueListControl.class, createControl(field, FieldControlRegistry.TEXT));
	}

	/**
	 * A control that edits the whole collection itself is handed the field as it stands.
	 */
	public void testCollectionEditorKeepsTheField() {
		FieldSpec field = FieldSpec.of(String.class, "Names").setMultiple(true);
		CollectionEditor provider = new CollectionEditor();

		ReactControl control = createControl(field, provider);

		assertSame(provider.getLastControl(), control);
		assertTrue("The provider sees the field as holding several values", provider.getLastField().isMultiple());
	}

	/**
	 * The element of a multi-valued field is the same field, holding one value.
	 */
	public void testElementSpec() {
		FieldSpec field = FieldSpec.of(String.class, "Names")
			.setMultiple(true)
			.setMultilineRows(4)
			.setTooltip("What they are called")
			.setIcon(SEARCH_ICON)
			.setClearable(true)
			.setDebounce(Long.valueOf(250))
			.setSendValueOnBlur(true);

		FieldSpec element = field.elementSpec();

		assertFalse("An element holds one value", element.isMultiple());
		assertEquals(String.class, element.getValueType());
		assertEquals("Names", element.getLabel());
		assertEquals(4, element.getMultilineRows());
		assertEquals("What they are called", element.getTooltip());
		assertEquals("An element is displayed like the field", SEARCH_ICON, element.getIcon());
		assertTrue("An element is displayed like the field", element.isClearable());
		assertEquals("An element reports at the pace of the field", Long.valueOf(250),
			element.getDebounce());
		assertTrue("An element holds a typed value back like the field", element.isSendValueOnBlur());
		assertTrue("The field itself is untouched", field.isMultiple());
	}

	/**
	 * A description that states none of the search-field properties leaves the control with the
	 * plain input and the delay it has by default.
	 */
	public void testAPlainFieldAsksForNoSearchAffordances() {
		FieldSpec field = FieldSpec.of(String.class, "Name");

		assertNull("A field carries no icon unless it states one", field.getIcon());
		assertFalse("A field is emptied by deleting its text unless it states otherwise",
			field.isClearable());
		assertNull("A field reports at the pace of its control unless it states a span",
			field.getDebounce());
		assertFalse("A field sends what is typed unless it states otherwise", field.isSendValueOnBlur());
	}

	private static ReactControl createControl(FieldSpec field, ReactFieldControlProvider provider) {
		return FieldControlRegistry.getInstance().createControl(context(), field,
			new AbstractFieldModel(List.of("A")), provider);
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	private static void assertInstanceof(Class<?> expected, Object actual) {
		assertTrue("Expected a " + expected.getSimpleName() + ", got: " + actual,
			expected.isInstance(actual));
	}

	/**
	 * A provider whose control edits the whole collection of values, recording what it was asked
	 * for.
	 */
	private static final class CollectionEditor implements ReactFieldControlProvider {

		private FieldSpec _lastField;

		private ReactControl _lastControl;

		@Override
		public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
			_lastField = field;
			_lastControl = new ReactTextInputControl(context, model);
			return _lastControl;
		}

		@Override
		public boolean editsCollections() {
			return true;
		}

		FieldSpec getLastField() {
			return _lastField;
		}

		ReactControl getLastControl() {
			return _lastControl;
		}
	}

	/**
	 * A value of a type no control is registered for, labeled by its text.
	 */
	private static final class Formatted {

		private final String _text;

		Formatted(String text) {
			_text = text;
		}

		@Override
		public String toString() {
			// Without a label provider service, a value is labeled by its string representation.
			return _text;
		}
	}

	/**
	 * The test suite, started with the resource bundles a created field needs for its messages.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestFieldControlRegistry.class, ThemeFactory.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE));
	}
}
