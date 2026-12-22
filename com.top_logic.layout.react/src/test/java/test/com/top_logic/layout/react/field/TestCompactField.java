/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.field;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.CommandFailures;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.PendingInput;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.form.ReactValueListControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests displaying a field in little room, see {@link FieldSpec#isCompact()} and
 * {@link ReactCompactFieldControl}.
 */
public class TestCompactField extends TestCase {

	/** A value the provider of {@link #testProviderDecidesEmptiness()} finds empty. */
	private static final String EMPTY_CONTENT = "<p></p>";

	/** The command a button is pressed with. */
	private static final String CLICK = "click";

	private SSEUpdateQueue _queue;

	private ReactContext _context;

	private RecordingDialogManager _dialogs;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_dialogs = new RecordingDialogManager();
		_queue.setDialogManager(_dialogs);
		_context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
	}

	/**
	 * A compact field whose control needs more room is displayed as a preview with an opener.
	 */
	public void testCompactLargeFieldIsCompacted() {
		FieldSpec field = FieldSpec.of(String.class, "Notes").setMultilineRows(5).setCompact(true);

		ReactControl control = createControl(field, new AbstractFieldModel("First\nSecond"), FieldControlRegistry.TEXT);

		ReactCompactFieldControl compact = assertInstanceof(ReactCompactFieldControl.class, control);
		assertEquals("First", compact.getPreviewText());
	}

	/**
	 * A compact field whose control fits a single line keeps that control.
	 */
	public void testCompactSmallFieldKeepsItsControl() {
		FieldSpec field = FieldSpec.of(String.class, "Name").setCompact(true);

		assertInstanceof(ReactTextInputControl.class,
			createControl(field, new AbstractFieldModel("A"), FieldControlRegistry.TEXT));
	}

	/**
	 * A text area of a single row fits a compact display.
	 */
	public void testSingleRowTextIsNotLarge() {
		FieldSpec field = FieldSpec.of(String.class, "Name").setMultilineRows(1).setCompact(true);

		assertInstanceof(ReactTextInputControl.class,
			createControl(field, new AbstractFieldModel("A"), FieldControlRegistry.TEXT));
	}

	/**
	 * A field that is not compact gets its full control, however much room that needs.
	 */
	public void testNonCompactLargeFieldKeepsItsControl() {
		FieldSpec field = FieldSpec.of(String.class, "Notes").setMultilineRows(5);

		assertInstanceof(ReactTextInputControl.class,
			createControl(field, new AbstractFieldModel("A"), FieldControlRegistry.TEXT));
	}

	/**
	 * A compact field holding several values edited one at a time is compacted: the list of
	 * controls is as high as there are values.
	 */
	public void testCompactValueListIsCompacted() {
		FieldSpec field = FieldSpec.of(String.class, "Names").setMultiple(true).setCompact(true);

		ReactControl control = createControl(field, new AbstractFieldModel(List.of("A", "B\nmore", "C")),
			FieldControlRegistry.TEXT);

		ReactCompactFieldControl compact = assertInstanceof(ReactCompactFieldControl.class, control);
		assertEquals("Each value is previewed by the element control's provider", "A, B, C",
			compact.getPreviewText());
	}

	/**
	 * A compact field holding several values edited as a whole keeps its control, a multi-select
	 * dropdown for instance.
	 */
	public void testCompactCollectionEditorKeepsItsControl() {
		FieldSpec field = FieldSpec.of(String.class, "Names").setMultiple(true).setCompact(true);
		ReactFieldControlProvider collectionEditor = new ReactFieldControlProvider() {
			@Override
			public ReactControl createControl(ReactContext context, FieldSpec spec, FieldModel model) {
				return new ReactTextInputControl(context, model);
			}

			@Override
			public boolean editsCollections() {
				return true;
			}
		};

		assertInstanceof(ReactTextInputControl.class,
			createControl(field, new AbstractFieldModel(List.of("A")), collectionEditor));
	}

	/**
	 * The preview follows the value of the field.
	 */
	public void testPreviewFollowsTheValue() {
		FieldSpec field = FieldSpec.of(String.class, "Notes").setMultilineRows(5).setCompact(true);
		AbstractFieldModel model = new AbstractFieldModel("A");
		ReactCompactFieldControl compact = assertInstanceof(ReactCompactFieldControl.class,
			createControl(field, model, FieldControlRegistry.TEXT));

		model.setValue("B\nC");
		assertEquals("B", compact.getPreviewText());

		compact.cleanupTree();
		model.setValue("D");
		assertEquals("A disposed control no longer listens", "B", compact.getPreviewText());
	}

	/**
	 * The dialog displays the full control, created for the field with all the room it needs.
	 */
	public void testDialogShowsTheFullControl() {
		FieldSpec field = FieldSpec.of(String.class, "Notes").setMultilineRows(5).setCompact(true);
		RecordingProvider provider = new RecordingProvider();
		ReactCompactFieldControl compact = assertInstanceof(ReactCompactFieldControl.class,
			createControl(field, new AbstractFieldModel("A"), provider));

		open(compact);

		assertNotNull("The dialog is open", _dialogs._open);
		assertNotNull("The full control is created", provider._lastField);
		assertFalse("The full control is not compact", provider._lastField.isCompact());
		assertEquals(5, provider._lastField.getMultilineRows());
		assertTrue("The field description shared by the caller is untouched", field.isCompact());
	}

	/**
	 * OK writes the edited copy to the field.
	 */
	public void testOkWritesTheValue() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		RecordingProvider provider = new RecordingProvider();
		ReactCompactFieldControl compact = compactText(model, provider);

		open(compact);
		provider._lastModel.setValue("B");
		assertEquals("The field is unchanged while the dialog is open", "A", model.getValue());

		List<ReactButtonControl> buttons = dialogButtons();
		assertEquals("Cancel and OK", 2, buttons.size());
		buttons.get(1).executeCommand(CLICK, Map.of());

		assertEquals("B", model.getValue());
		assertEquals("B", compact.getPreviewText());
		assertNull("The dialog is closed", _dialogs._open);
	}

	/**
	 * OK lets an editor holding input not yet in the edited copy commit it first, so that the
	 * input is written rather than dropped.
	 */
	public void testOkCommitsPendingInput() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		PendingProvider provider = new PendingProvider("B", null);
		ReactCompactFieldControl compact = compactText(model, provider);

		open(compact);
		dialogButtons().get(1).executeCommand(CLICK, Map.of());

		assertEquals("The pending input must have been written.", "B", model.getValue());
		assertNull("The dialog is closed", _dialogs._open);
	}

	/**
	 * Input the editor cannot commit refuses OK: nothing is written and the dialog stays open.
	 */
	public void testOkRefusedWhenPendingInputCannotBeCommitted() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		PendingProvider provider = new PendingProvider("B", ResKey.text("Cannot be taken over."));
		ReactCompactFieldControl compact = compactText(model, provider);

		open(compact);
		ReactControl dialog = _dialogs._open;
		boolean refused;
		try {
			TopLogicException result = CommandFailures.outcome(() -> dialogButtons().get(1).executeCommand(CLICK, Map.of()));
			refused = result != null;
		} catch (TopLogicException ex) {
			refused = true;
		}

		assertTrue("OK must be refused.", refused);
		assertEquals("A", model.getValue());
		assertSame("The dialog stays open", dialog, _dialogs._open);
	}

	/**
	 * Cancel discards the edited copy.
	 */
	public void testCancelDiscardsTheValue() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		RecordingProvider provider = new RecordingProvider();
		ReactCompactFieldControl compact = compactText(model, provider);

		open(compact);
		provider._lastModel.setValue("B");
		dialogButtons().get(0).executeCommand(CLICK, Map.of());

		assertEquals("A", model.getValue());
		assertNull("The dialog is closed", _dialogs._open);
	}

	/**
	 * A select shown in a dialog edits a buffer offering the options of the field: OK writes the
	 * chosen value to the field.
	 */
	public void testSelectDialogOffersTheOptionsAndOkWritesTheValue() {
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(List.of("a"), List.of("a", "b", "c"), true);
		LargeSelectProvider provider = new LargeSelectProvider();
		ReactCompactFieldControl compact = compactSelect(model, provider);

		open(compact);

		SelectFieldModel buffer = assertInstanceof(SelectFieldModel.class, provider._lastModel);
		assertNotSame("The dialog edits a copy", model, buffer);
		assertEquals(List.of("a", "b", "c"), buffer.getOptions());
		assertTrue(buffer.isMultiple());
		assertEquals("The select is shown in the dialog", 1,
			descendants(_dialogs._open, ReactDropdownSelectControl.class).size());

		buffer.setValue(List.of("b", "c"));
		assertEquals("The field is unchanged while the dialog is open", List.of("a"), model.getValue());
		dialogButtons().get(1).executeCommand(CLICK, Map.of());

		assertEquals(List.of("b", "c"), model.getValue());
		assertNull("The dialog is closed", _dialogs._open);
	}

	/**
	 * Cancel discards the value chosen in the select of the dialog.
	 */
	public void testSelectDialogCancelDiscardsTheValue() {
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(List.of("a"), List.of("a", "b", "c"), true);
		LargeSelectProvider provider = new LargeSelectProvider();
		ReactCompactFieldControl compact = compactSelect(model, provider);

		open(compact);
		provider._lastModel.setValue(List.of("c"));
		dialogButtons().get(0).executeCommand(CLICK, Map.of());

		assertEquals(List.of("a"), model.getValue());
		assertNull("The dialog is closed", _dialogs._open);
	}

	private ReactCompactFieldControl compactSelect(SelectFieldModel model, ReactFieldControlProvider provider) {
		FieldSpec field = FieldSpec.of(String.class, "Letters").setMultiple(true).setCompact(true);
		return assertInstanceof(ReactCompactFieldControl.class, createControl(field, model, provider));
	}

	/**
	 * The dialog edits a copy of a collection, not the collection the field holds.
	 */
	public void testCollectionIsBuffered() {
		List<String> values = new ArrayList<>(List.of("A", "B"));
		AbstractFieldModel model = new AbstractFieldModel(values);
		FieldSpec field = FieldSpec.of(String.class, "Names").setMultiple(true).setCompact(true);
		ReactCompactFieldControl compact = assertInstanceof(ReactCompactFieldControl.class,
			createControl(field, model, FieldControlRegistry.TEXT));

		open(compact);

		ReactValueListControl list = assertInstanceof(ReactValueListControl.class, dialogEditor());
		Object buffered = list.getFieldModel().getValue();
		assertEquals(values, buffered);
		assertNotSame("The dialog edits a copy", values, buffered);
	}

	/**
	 * A field that may not be edited is displayed read-only, with nothing but a button closing
	 * the dialog.
	 */
	public void testReadOnlyFieldIsOnlyDisplayed() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		model.setEditable(false);
		RecordingProvider provider = new RecordingProvider();
		ReactCompactFieldControl compact = compactText(model, provider);

		open(compact);

		assertFalse("The editor is read-only", provider._lastModel.isEditable());
		List<ReactButtonControl> buttons = dialogButtons();
		assertEquals("Only Close", 1, buttons.size());
		buttons.get(0).executeCommand(CLICK, Map.of());
		assertEquals("A", model.getValue());
		assertNull("The dialog is closed", _dialogs._open);
	}

	/**
	 * A field that stopped being editable while the dialog was open is not written.
	 */
	public void testOkRefusedWhenNoLongerEditable() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		RecordingProvider provider = new RecordingProvider();
		ReactCompactFieldControl compact = compactText(model, provider);

		open(compact);
		provider._lastModel.setValue("B");
		model.setEditable(false);
		dialogButtons().get(1).executeCommand(CLICK, Map.of());

		assertEquals("A", model.getValue());
	}

	/**
	 * OK is refused while the editor reports an error: the field is unchanged and the dialog stays
	 * open for the user to correct the input.
	 */
	public void testOkRefusedOnInputError() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		RecordingProvider provider = new RecordingProvider();
		ReactCompactFieldControl compact = compactText(model, provider);

		open(compact);
		ReactControl dialog = _dialogs._open;
		AbstractFieldModel buffer = (AbstractFieldModel) provider._lastModel;
		buffer.setValue("B");
		buffer.setError(ResKey.text("Not a valid input."));
		dialogButtons().get(1).executeCommand(CLICK, Map.of());

		assertEquals("A", model.getValue());
		assertSame("The dialog stays open", dialog, _dialogs._open);

		buffer.setError(null);
		dialogButtons().get(1).executeCommand(CLICK, Map.of());
		assertEquals("A corrected input is written", "B", model.getValue());
		assertNull("The dialog is closed", _dialogs._open);
	}

	/**
	 * A mandatory field is refused a value the provider finds without content, though it is no
	 * empty text: the same emptiness decides whether the opener is offered.
	 */
	public void testOkRefusedOnMandatoryValueWithoutContent() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		model.setMandatory(true);
		RecordingProvider provider = new RecordingProvider() {
			@Override
			public boolean isEmpty(FieldSpec field, Object value) {
				return EMPTY_CONTENT.equals(value) || super.isEmpty(field, value);
			}
		};
		ReactCompactFieldControl compact = compactText(model, provider);

		open(compact);
		ReactControl dialog = _dialogs._open;
		FieldModel buffer = provider._lastModel;
		buffer.setValue(EMPTY_CONTENT);
		dialogButtons().get(1).executeCommand(CLICK, Map.of());

		assertEquals("A", model.getValue());
		assertSame("The dialog stays open", dialog, _dialogs._open);
		assertTrue("The editor shows the missing value", buffer.hasError());
	}

	/**
	 * OK is refused while a mandatory field is empty, and the editor shows why.
	 */
	public void testOkRefusedOnMissingMandatoryValue() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		model.setMandatory(true);
		RecordingProvider provider = new RecordingProvider();
		ReactCompactFieldControl compact = compactText(model, provider);

		open(compact);
		ReactControl dialog = _dialogs._open;
		FieldModel buffer = provider._lastModel;
		buffer.setValue("");
		dialogButtons().get(1).executeCommand(CLICK, Map.of());

		assertEquals("A", model.getValue());
		assertSame("The dialog stays open", dialog, _dialogs._open);
		assertTrue("The editor shows the missing value", buffer.hasError());

		buffer.setValue("B");
		assertFalse("A given value withdraws the error", buffer.hasError());
		dialogButtons().get(1).executeCommand(CLICK, Map.of());
		assertEquals("B", model.getValue());
		assertNull("The dialog is closed", _dialogs._open);
	}

	/**
	 * The default preview of a value.
	 */
	public void testDefaultPreviewText() {
		ReactFieldControlProvider provider = (context, field, model) -> null;
		FieldSpec field = FieldSpec.of(String.class, "Name");

		assertEquals("Nothing stands for no value", "", provider.previewText(field, null));
		assertEquals("A", provider.previewText(field, "A"));
		assertEquals("A, B", provider.previewText(field, List.of("A", "B")));
		assertEquals("Only the first line", "First", provider.previewText(field, "First\nSecond"));
		assertEquals("Only the first line", "First", provider.previewText(field, "First\r\nSecond"));
		assertEquals("", provider.previewText(field, List.of()));
	}

	/**
	 * A read-only field without a value offers no dialog: there is nothing to show in it.
	 */
	public void testReadOnlyEmptyFieldHasNoOpener() {
		for (Object empty : new Object[] { null, "", List.of() }) {
			AbstractFieldModel model = new AbstractFieldModel(empty);
			model.setEditable(false);
			ReactCompactFieldControl compact = compactText(model, FieldControlRegistry.TEXT);

			assertFalse("No opener for " + empty, compact.isOpenerShown());
			open(compact);
			assertNull("A click on the hidden opener opens nothing", _dialogs._open);
		}
	}

	/**
	 * The opener of a read-only field is offered as soon as the field holds a value, and hidden
	 * again when the value is gone.
	 */
	public void testReadOnlyOpenerFollowsTheValue() {
		AbstractFieldModel model = new AbstractFieldModel(null);
		model.setEditable(false);
		ReactCompactFieldControl compact = compactText(model, FieldControlRegistry.TEXT);

		model.setValue("A");
		assertTrue(compact.isOpenerShown());
		open(compact);
		assertNotNull("The value is shown in the dialog", _dialogs._open);

		model.setValue(null);
		assertFalse(compact.isOpenerShown());
	}

	/**
	 * A field that may be edited is displayed like an input field with a button editing the value,
	 * one that may not as text with a button showing it; the display follows the editability.
	 */
	public void testDisplayFollowsEditability() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		ReactCompactFieldControl compact = compactText(model, FieldControlRegistry.TEXT);
		ReactButtonControl opener = descendants(compact, ReactButtonControl.class).get(0);

		assertTrue(compact.getCssClass().contains("tl-compact-field"));
		assertTrue(compact.getCssClass().contains("tl-field"));
		assertTrue(compact.stateAsJSON().contains("\"stateWords\":\"edit\""));
		assertFalse(opener.getCssClass().contains("tl-reveal-on-hover"));
		assertTrue(opener.stateAsJSON().contains("fa-pen-to-square"));

		model.setEditable(false);
		assertTrue(compact.getCssClass().contains("tl-compact-field"));
		assertFalse(compact.getCssClass().contains("tl-field"));
		assertFalse(compact.stateAsJSON().contains("\"stateWords\":\"edit\""));
		assertTrue(opener.getCssClass().contains("tl-reveal-on-hover"));
		assertTrue(opener.stateAsJSON().contains("fa-eye"));

		model.setEditable(true);
		assertTrue(compact.getCssClass().contains("tl-field"));
		assertTrue(compact.stateAsJSON().contains("\"stateWords\":\"edit\""));
		assertFalse(opener.getCssClass().contains("tl-reveal-on-hover"));
		assertTrue(opener.stateAsJSON().contains("fa-pen-to-square"));
	}

	/**
	 * A field that may be edited and requires a value carries the state word
	 * <code>required</code>, following the mandatory flag and the editability.
	 */
	public void testRequiredFollowsMandatory() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		ReactCompactFieldControl compact = compactText(model, FieldControlRegistry.TEXT);
		assertTrue(compact.stateAsJSON().contains("\"stateWords\":\"edit\""));

		model.setMandatory(true);
		assertTrue(compact.stateAsJSON().contains("\"stateWords\":\"edit required\""));

		model.setEditable(false);
		assertFalse(compact.stateAsJSON().contains("required"));

		model.setEditable(true);
		assertTrue(compact.stateAsJSON().contains("\"stateWords\":\"edit required\""));

		model.setMandatory(false);
		assertTrue(compact.stateAsJSON().contains("\"stateWords\":\"edit\""));
	}

	/**
	 * The opener of a field that may be edited and requires a value names the requirement in its
	 * label, since the root (a group) cannot carry <code>aria-required</code>.
	 */
	public void testOpenerNamesRequirement() {
		AbstractFieldModel model = new AbstractFieldModel("A");
		ReactCompactFieldControl compact = compactText(model, FieldControlRegistry.TEXT);
		ReactButtonControl opener = descendants(compact, ReactButtonControl.class).get(0);
		String required = Resources.getInstance().getString(I18NConstants.COMPACT_FIELD_EDIT_REQUIRED_BUTTON);
		String edit = Resources.getInstance().getString(I18NConstants.COMPACT_FIELD_EDIT_BUTTON);
		assertTrue(opener.stateAsJSON().contains(edit));

		model.setMandatory(true);
		assertTrue(opener.stateAsJSON().contains(required));

		model.setEditable(false);
		assertFalse(opener.stateAsJSON().contains(required));

		model.setEditable(true);
		model.setMandatory(false);
		assertFalse(opener.stateAsJSON().contains(required));
		assertTrue(opener.stateAsJSON().contains(edit));
	}

	/**
	 * An empty field that may be edited is an input field whose preview, empty as it is, comes
	 * first and takes the free width, the button after it at the end of the field.
	 */
	public void testEmptyEditableFieldLayout() {
		AbstractFieldModel model = new AbstractFieldModel(null);
		ReactCompactFieldControl compact = compactText(model, FieldControlRegistry.TEXT);

		assertTrue(compact.getCssClass().contains("tl-field"));
		assertTrue(compact.isOpenerShown());
		assertEquals("", compact.getPreviewText());
		List<ReactControl> children = compact.displayedChildren();
		assertEquals(2, children.size());
		assertEquals("tl-compact-field__preview", children.get(0).getCssClass());
		assertEquals("tl-compact-field__opener", children.get(1).getCssClass());
	}

	/**
	 * Values that each fit a line are all listed in the preview: a field that may not be edited
	 * offers no dialog for them, one that may be edited offers it for editing them.
	 */
	public void testReadOnlySimpleValuesNeedNoOpener() {
		FieldSpec field = FieldSpec.of(String.class, "Aliases").setMultiple(true).setCompact(true);
		AbstractFieldModel model = new AbstractFieldModel(List.of("A", "B"));
		model.setEditable(false);
		ReactCompactFieldControl compact = assertInstanceof(ReactCompactFieldControl.class,
			createControl(field, model, FieldControlRegistry.TEXT));

		assertTrue(compact.isPreviewShowsAll());
		assertEquals("A, B", compact.getPreviewText());
		assertFalse(compact.isOpenerShown());

		model.setEditable(true);
		assertTrue("The values are edited in the dialog", compact.isOpenerShown());
	}

	/**
	 * Values whose editor is larger than a line show more in the dialog than in the preview: the
	 * dialog is offered also where they may not be edited.
	 */
	public void testReadOnlyLargeValuesKeepOpener() {
		FieldSpec field =
			FieldSpec.of(String.class, "Notes").setMultiple(true).setMultilineRows(5).setCompact(true);
		AbstractFieldModel model = new AbstractFieldModel(List.of("A\nmore", "B"));
		model.setEditable(false);
		ReactCompactFieldControl compact = assertInstanceof(ReactCompactFieldControl.class,
			createControl(field, model, FieldControlRegistry.TEXT));

		assertFalse(compact.isPreviewShowsAll());
		assertTrue(compact.isOpenerShown());
	}

	/**
	 * What counts as no value is decided by the provider: a value without content, though not
	 * {@code null}, offers no dialog in a read-only field either.
	 */
	public void testProviderDecidesEmptiness() {
		ReactFieldControlProvider provider = new ReactFieldControlProvider() {
			@Override
			public ReactControl createControl(ReactContext context, FieldSpec spec, FieldModel model) {
				return new ReactTextInputControl(context, model);
			}

			@Override
			public boolean isLarge(FieldSpec spec) {
				return true;
			}

			@Override
			public boolean isEmpty(FieldSpec spec, Object value) {
				return EMPTY_CONTENT.equals(value) || ReactFieldControlProvider.super.isEmpty(spec, value);
			}
		};
		AbstractFieldModel model = new AbstractFieldModel(EMPTY_CONTENT);
		model.setEditable(false);
		ReactCompactFieldControl compact = compactText(model, provider);
		assertFalse(compact.isOpenerShown());

		model.setValue("content");
		assertTrue(compact.isOpenerShown());
	}

	/**
	 * A field of several values edited one at a time has no value while each of them has none.
	 */
	public void testMultipleValuesAreEmptyWhenAllAre() {
		FieldSpec field = FieldSpec.of(String.class, "Names").setMultiple(true);

		assertTrue(FieldControlRegistry.isEmpty(field, FieldControlRegistry.TEXT, List.of()));
		assertTrue(FieldControlRegistry.isEmpty(field, FieldControlRegistry.TEXT, List.of("", "")));
		assertFalse(FieldControlRegistry.isEmpty(field, FieldControlRegistry.TEXT, List.of("", "A")));
	}

	/**
	 * An empty field that may be edited offers its editor to enter a value, also once it becomes
	 * editable.
	 */
	public void testEditableEmptyFieldHasOpener() {
		AbstractFieldModel model = new AbstractFieldModel(null);
		ReactCompactFieldControl compact = compactText(model, FieldControlRegistry.TEXT);
		assertTrue(compact.isOpenerShown());

		model.setEditable(false);
		assertFalse(compact.isOpenerShown());

		model.setEditable(true);
		assertTrue(compact.isOpenerShown());
		open(compact);
		assertNotNull("The editor is offered", _dialogs._open);
	}

	/**
	 * The first line of a source text that holds more than white space.
	 */
	public void testFirstNonBlankLine() {
		assertEquals("", ReactFieldControlProvider.firstNonBlankLine(null));
		assertEquals("", ReactFieldControlProvider.firstNonBlankLine(" \n\t\n"));
		assertEquals("x + 1", ReactFieldControlProvider.firstNonBlankLine("\n  \r\n\tx + 1\ny"));
		assertEquals("x", ReactFieldControlProvider.firstNonBlankLine("x"));
	}

	private ReactCompactFieldControl compactText(AbstractFieldModel model, ReactFieldControlProvider provider) {
		FieldSpec field = FieldSpec.of(String.class, "Notes").setMultilineRows(5).setCompact(true);
		return assertInstanceof(ReactCompactFieldControl.class, createControl(field, model, provider));
	}

	private void open(ReactCompactFieldControl compact) {
		ReactButtonControl opener = descendants(compact, ReactButtonControl.class).get(0);
		// A click on an opener that is not offered is refused; what matters is what it opened.
		CommandFailures.outcome(() -> opener.executeCommand(CLICK, Map.of()));
	}

	private List<ReactButtonControl> dialogButtons() {
		assertNotNull("A dialog is open", _dialogs._open);
		return descendants(_dialogs._open, ReactButtonControl.class);
	}

	private ReactControl dialogEditor() {
		assertNotNull("A dialog is open", _dialogs._open);
		List<ReactValueListControl> lists = descendants(_dialogs._open, ReactValueListControl.class);
		return lists.isEmpty() ? null : lists.get(0);
	}

	private static <T> List<T> descendants(ReactControl root, Class<T> type) {
		List<T> result = new ArrayList<>();
		collect(root, type, result);
		return result;
	}

	private static <T> void collect(ReactControl control, Class<T> type, List<T> result) {
		if (type.isInstance(control)) {
			result.add(type.cast(control));
			// No nested matches looked for: a found control is a leaf of the search.
			return;
		}
		for (ReactControl child : control.displayedChildren()) {
			collect(child, type, result);
		}
	}

	private ReactControl createControl(FieldSpec field, FieldModel model, ReactFieldControlProvider provider) {
		return FieldControlRegistry.getInstance().createControl(_context, field, model, provider);
	}

	private static <T> T assertInstanceof(Class<T> expected, Object actual) {
		assertTrue("Expected a " + expected.getSimpleName() + ", got: " + actual,
			expected.isInstance(actual));
		return expected.cast(actual);
	}

	/**
	 * A text provider whose control holds input not yet in its value, committed on request.
	 */
	private static class PendingProvider implements ReactFieldControlProvider {

		private final String _pending;

		private final ResKey _refusal;

		/**
		 * @param pending
		 *        The input the control holds.
		 * @param refusal
		 *        Why the input cannot be committed, {@code null} if it can.
		 */
		PendingProvider(String pending, ResKey refusal) {
			_pending = pending;
			_refusal = refusal;
		}

		@Override
		public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
			return new PendingTextInput(context, model, _pending, _refusal);
		}

		@Override
		public boolean isLarge(FieldSpec field) {
			return true;
		}
	}

	/**
	 * A text input holding input not yet in its value.
	 */
	private static class PendingTextInput extends ReactTextInputControl implements PendingInput {

		private final FieldModel _field;

		private final String _pending;

		private final ResKey _refusal;

		PendingTextInput(ReactContext context, FieldModel model, String pending, ResKey refusal) {
			super(context, model);
			_field = model;
			_pending = pending;
			_refusal = refusal;
		}

		@Override
		public void commitPendingInput() {
			if (_refusal != null) {
				throw new TopLogicException(_refusal);
			}
			_field.setValue(_pending);
		}
	}

	/**
	 * A text provider recording the field and model of the last control it created.
	 */
	private static class RecordingProvider implements ReactFieldControlProvider {

		FieldSpec _lastField;

		FieldModel _lastModel;

		@Override
		public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
			_lastField = field;
			_lastModel = model;
			return FieldControlRegistry.TEXT.createControl(context, field, model);
		}

		@Override
		public boolean isLarge(FieldSpec field) {
			return FieldControlRegistry.TEXT.isLarge(field);
		}
	}

	/**
	 * A provider of a select showing every option, too large for a compact display, recording the
	 * model of the last control it created. Like every select provider, it requires a
	 * {@link SelectFieldModel}.
	 */
	private static class LargeSelectProvider implements ReactFieldControlProvider {

		FieldModel _lastModel;

		@Override
		public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
			_lastModel = model;
			return new ReactDropdownSelectControl(context, (SelectFieldModel) model, String::valueOf, null, false,
				SelectDisplay.RADIO);
		}

		@Override
		public boolean editsCollections() {
			return true;
		}

		@Override
		public boolean isLarge(FieldSpec field) {
			return true;
		}
	}

	/**
	 * A {@link DialogManager} holding a single open dialog.
	 */
	private static final class RecordingDialogManager implements DialogManager {

		ReactControl _open;

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
				DialogResultHandler<Void> handler) {
			_open = child;
			return null;
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			_open = null;
		}

		@Override
		public void closeDialogsAbove(DialogHandle dialog) {
			// Only one dialog.
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return List.of();
		}

		@Override
		public void closeAllDialogs(DialogResult<Void> result) {
			throw new UnsupportedOperationException("Nothing leaves the page in these tests.");
		}
	}

	/**
	 * The test suite, started with the theme a created field needs for its icons and the resource
	 * bundles it needs for its messages.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestCompactField.class, ThemeFactory.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE));
	}
}
