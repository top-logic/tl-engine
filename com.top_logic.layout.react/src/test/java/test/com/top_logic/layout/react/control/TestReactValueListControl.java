/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.MoveElementArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.control.form.ReactRenderedHtmlControl;
import com.top_logic.layout.react.control.form.ReactValueListControl;
import com.top_logic.layout.react.control.form.RemoveElementArguments;
import com.top_logic.layout.react.control.form.ValueCountLimit;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a field holding several values is edited as a list of single-value controls: one
 * control per value, each writing its own position back into the collection.
 */
public class TestReactValueListControl extends TestCase {

	/**
	 * Every value is displayed by a control of its own, holding that value; the values read as one
	 * text.
	 */
	public void testControlPerValue() {
		ValueList list = list(Arrays.asList("T1", "T2"), FieldSpec.of(String.class, "Texts"));

		assertEquals(2, list.elements().size());
		assertEquals("T1", list.valueOf(0));
		assertEquals("T2", list.valueOf(1));
		assertEquals(ReactValueListControl.LAYOUT_INLINE, list.layout());
	}

	/**
	 * The object the values belong to reaches the control of each value, also of a value added
	 * after it changed.
	 */
	public void testOwnerReachesEachValue() {
		ReactFieldControlProvider ownerHtml = (context, field, model) -> new ReactRenderedHtmlControl(context,
			model, field.getOwner(), (owner, value) -> "<p>" + owner + ": " + value + "</p>");
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T1"));
		ValueList list = list(model, FieldSpec.of(String.class, "Texts").setOwner("first"), ownerHtml);
		assertEquals("<p>first: T1</p>", html(list, 0));

		list.ownerChanged("second");
		assertEquals("<p>second: T1</p>", html(list, 0));

		model.setValue(Arrays.asList("T1", "T2"));
		assertEquals("<p>second: T2</p>", html(list, 1));
	}

	private static Object html(ValueList list, int index) {
		return list.elements().get(index).scriptingScalarState().get(ReactHtmlControl.HTML);
	}

	/**
	 * A value that is a text of several lines takes a line of its own.
	 */
	public void testMultilineValuesAreBlocks() {
		ValueList list =
			list(Arrays.asList("T1", "T2"), FieldSpec.of(String.class, "Texts").setMultilineRows(3));

		assertEquals(ReactValueListControl.LAYOUT_BLOCK, list.layout());
	}

	/**
	 * Entering a value writes back exactly that position; the control of an untouched value is the
	 * one that was there before, holding the value it held.
	 */
	public void testEditingOneValue() {
		ValueList list = list(Arrays.asList("T1", "T2"), FieldSpec.of(String.class, "Texts"));
		ReactControl first = list.elements().get(0);

		list.type(1, "X");

		assertEquals(Arrays.asList("T1", "X"), list.getFieldModel().getValue());
		assertSame("The untouched value keeps its control", first, list.elements().get(0));
		assertEquals("T1", list.valueOf(0));
		assertEquals("X", list.valueOf(1));
	}

	/**
	 * The add button appends an empty value, which appears as a further control to enter it in.
	 */
	public void testAddValue() {
		ValueList list = list(Arrays.asList("T1", "X"), FieldSpec.of(String.class, "Texts"));

		list.add();

		assertEquals(Arrays.asList("T1", "X", null), list.getFieldModel().getValue());
		assertEquals(3, list.elements().size());
		assertNull(list.valueOf(2));
	}

	/**
	 * The remove button drops the value at the position it names; what is left keeps its order.
	 */
	public void testRemoveValue() {
		ValueList list = list(Arrays.asList("T1", "X", null), FieldSpec.of(String.class, "Texts"));

		list.remove(0);

		assertEquals(Arrays.asList("X", null), list.getFieldModel().getValue());
		assertEquals(2, list.elements().size());
		assertEquals("X", list.valueOf(0));
		assertNull(list.valueOf(1));
	}

	/**
	 * A value moved to a later position is stored there, and the values it passes move up.
	 */
	public void testMoveValueForwards() {
		ValueList list = list(Arrays.asList("T1", "T2", "T3"), ordered());
		List<ReactControl> before = List.copyOf(list.elements());

		list.move(0, 2);

		assertEquals(Arrays.asList("T2", "T3", "T1"), list.getFieldModel().getValue());
		assertEquals("T2", list.valueOf(0));
		assertEquals("T3", list.valueOf(1));
		assertEquals("T1", list.valueOf(2));
		assertEquals("Each value keeps its control", List.of(before.get(1), before.get(2), before.get(0)),
			list.elements());
	}

	/**
	 * A value moved to an earlier position is stored there, and the values it passes move down.
	 */
	public void testMoveValueBackwards() {
		ValueList list = list(Arrays.asList("T1", "T2", "T3"), ordered());
		List<ReactControl> before = List.copyOf(list.elements());

		list.move(2, 0);

		assertEquals(Arrays.asList("T3", "T1", "T2"), list.getFieldModel().getValue());
		assertEquals("T3", list.valueOf(0));
		assertEquals("T1", list.valueOf(1));
		assertEquals("T2", list.valueOf(2));
		assertEquals("Each value keeps its control", List.of(before.get(2), before.get(0), before.get(1)),
			list.elements());
	}

	/**
	 * A move naming a position that holds no value is not carried out.
	 */
	public void testMoveOutOfRange() {
		ValueList list = list(Arrays.asList("T1", "T2"), ordered());

		list.move(2, 0);
		list.move(-1, 0);
		list.move(0, 2);
		list.move(0, -1);

		assertEquals(Arrays.asList("T1", "T2"), list.getFieldModel().getValue());
	}

	/**
	 * A value moved to the position it already holds stays where it is.
	 */
	public void testMoveToSamePosition() {
		ValueList list = list(Arrays.asList("T1", "T2"), ordered());
		List<ReactControl> before = List.copyOf(list.elements());

		list.move(1, 1);

		assertEquals(Arrays.asList("T1", "T2"), list.getFieldModel().getValue());
		assertEquals(before, list.elements());
	}

	/**
	 * A command naming a value by its key reaches this value wherever it stands by then, and no
	 * other one once the value is gone.
	 */
	public void testValueNamedByKey() {
		ValueList list = list(Arrays.asList("T1", "T2", "T3", "T4"), ordered());
		String key2 = list.key(1);
		String key3 = list.key(2);

		list.remove(0);
		list.removeKey(key3);
		assertEquals(Arrays.asList("T2", "T4"), list.getFieldModel().getValue());

		list.removeKey(key3);
		list.moveKey(key3, 0);
		assertEquals("A value that is gone names no other one", Arrays.asList("T2", "T4"),
			list.getFieldModel().getValue());

		list.moveKey(key2, 1);
		assertEquals(Arrays.asList("T4", "T2"), list.getFieldModel().getValue());
	}

	/**
	 * A value keeps its key when the collection is changed from elsewhere, and the key of a value
	 * that is gone names none of those that took its place.
	 */
	public void testKeysAfterExternalChange() {
		ValueList list = list(Arrays.asList("T1", "T2"), FieldSpec.of(String.class, "Texts"));
		String key1 = list.key(0);
		String key2 = list.key(1);

		list.getFieldModel().setValue(Arrays.asList("T0", "T2", "T3"));

		assertEquals(key2, list.key(1));
		list.removeKey(key1);
		assertEquals(Arrays.asList("T0", "T2", "T3"), list.getFieldModel().getValue());
		list.removeKey(key2);
		assertEquals(Arrays.asList("T0", "T3"), list.getFieldModel().getValue());
	}

	/**
	 * Of equal values, each has a key of its own, also after one of them has been moved or removed.
	 */
	public void testKeysOfEqualValues() {
		ValueList list = list(Arrays.asList("T1", "T2", "T1", null, null), ordered());
		String first = list.key(0);
		String last = list.key(2);

		list.moveKey(first, 3);
		assertEquals(Arrays.asList("T2", "T1", null, "T1", null), list.getFieldModel().getValue());
		assertEquals(last, list.key(1));
		assertEquals(first, list.key(3));

		list.removeKey(last);
		list.removeKey(first);
		assertEquals(Arrays.asList("T2", null, null), list.getFieldModel().getValue());
	}

	/**
	 * A value typed into the control of a value reaches it, though another one was removed before.
	 */
	public void testTypingAfterRemoval() {
		ValueList list = list(Arrays.asList("T1", "T2", "T3"), FieldSpec.of(String.class, "Texts"));
		ReactControl second = list.elements().get(1);

		list.remove(0);
		second.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, "X"));

		assertEquals(Arrays.asList("X", "T3"), list.getFieldModel().getValue());
	}

	/**
	 * A key holds only for the control that issued it, so a recorded step names the value by its
	 * position.
	 */
	public void testRecordedByPosition() {
		ValueList list = list(Arrays.asList("T1", "T2", "T3"), ordered());

		RemoveElementArguments removal = (RemoveElementArguments) list.recordCommand(
			ReactValueListControl.CMD_REMOVE_ELEMENT, Map.of(RemoveElementArguments.KEY, list.key(1))).command();
		assertNull(removal.getKey());
		assertEquals(1, removal.getIndex());

		MoveElementArguments move = (MoveElementArguments) list.recordCommand(
			ReactValueListControl.CMD_MOVE_ELEMENT, Map.of(
				MoveElementArguments.KEY, list.key(2), MoveElementArguments.TARGET_INDEX, Integer.valueOf(0)))
			.command();
		assertNull(move.getKey());
		assertEquals(2, move.getIndex());
		assertEquals(0, move.getTargetIndex());
	}

	/**
	 * The values of a field that is only displayed cannot be arranged.
	 */
	public void testMoveNotEditable() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T1", "T2"));
		model.setEditable(false);
		ValueList list = list(model, ordered());

		list.move(0, 1);

		assertEquals(Arrays.asList("T1", "T2"), list.getFieldModel().getValue());
	}

	/**
	 * A field whose values form a set offers no arranging, and a move is not carried out.
	 */
	public void testUnorderedValuesAreNotArranged() {
		ValueList list = list(Arrays.asList("T1", "T2"), FieldSpec.of(String.class, "Texts"));

		assertEquals(Boolean.FALSE, list.ordered());

		list.move(0, 1);

		assertEquals(Arrays.asList("T1", "T2"), list.getFieldModel().getValue());
	}

	/**
	 * A field whose order is part of its value offers arranging.
	 */
	public void testOrderedValuesAreArranged() {
		ValueList list = list(Arrays.asList("T1", "T2"), ordered());

		assertEquals(Boolean.TRUE, list.ordered());
	}

	/**
	 * A collection written from elsewhere is taken over: the controls follow the values it holds.
	 */
	public void testExternalChange() {
		ValueList list = list(Arrays.asList("T1", "T2"), FieldSpec.of(String.class, "Texts"));

		list.getFieldModel().setValue(List.of("A"));

		assertEquals(1, list.elements().size());
		assertEquals("A", list.valueOf(0));
	}

	/**
	 * A field that cannot be changed displays its values, and none of them can be entered.
	 */
	public void testNonEditable() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T1", "T2"));
		model.setEditable(false);
		ValueList list = list(model, FieldSpec.of(String.class, "Texts"));

		assertEquals(Boolean.FALSE, list.editableOf(0));
		assertEquals(Boolean.FALSE, list.editableOf(1));

		list.type(0, "X");

		assertEquals("A value of a field that is only displayed is not taken",
			Arrays.asList("T1", "T2"), list.getFieldModel().getValue());
	}

	/**
	 * Making the field editable makes its values editable with it.
	 */
	public void testEditabilityFollows() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T1", "T2"));
		model.setEditable(false);
		ValueList list = list(model, FieldSpec.of(String.class, "Texts"));

		model.setEditable(true);

		assertEquals(Boolean.TRUE, list.editableOf(0));
		assertEquals(Boolean.TRUE, list.editableOf(1));
	}

	/**
	 * The values of a disabled field are shown as inactive inputs, not as displayed values.
	 */
	public void testDisabled() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T1", "T2"));
		model.setDisabled(true);
		ValueList list = list(model, FieldSpec.of(String.class, "Texts"));

		assertEquals(Boolean.TRUE, list.disabledOf(0));
		assertEquals(Boolean.TRUE, list.disabledOf(1));
		assertEquals(Boolean.FALSE, list.editableOf(0));
	}

	/**
	 * Disabling and enabling the field disables and enables its values with it, also where the
	 * field is not editable either way.
	 */
	public void testDisabledFollows() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T1", "T2"));
		model.setEditable(false);
		ValueList list = list(model, FieldSpec.of(String.class, "Texts"));
		assertEquals(Boolean.FALSE, list.disabledOf(0));

		model.setDisabled(true);

		assertEquals(Boolean.TRUE, list.disabledOf(0));
		assertEquals(Boolean.TRUE, list.disabledOf(1));

		model.setEditable(true);
		model.setDisabled(false);

		assertEquals(Boolean.FALSE, list.disabledOf(0));
		assertEquals(Boolean.TRUE, list.editableOf(0));
	}

	/**
	 * A list saved while disabled shows its values as read-only values afterwards: none of them can
	 * be entered, and a value sent for one of them is not taken.
	 */
	public void testViewAfterDisabled() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T1", "T2"));
		ValueList list = list(model, FieldSpec.of(String.class, "Texts"));
		mode(model, true, false);
		mode(model, false, true);

		mode(model, false, false);

		assertReadOnly(list);
		list.type(0, "X");
		assertEquals("A value of a field that is only displayed is not taken",
			Arrays.asList("T1", "T2"), model.getValue());
	}

	/**
	 * A displayed list that is edited while disabled shows its values as inactive inputs.
	 */
	public void testDisabledAfterView() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T1", "T2"));
		model.setEditable(false);
		ValueList list = list(model, FieldSpec.of(String.class, "Texts"));

		mode(model, false, true);

		for (int n = 0; n < 2; n++) {
			assertEquals(Boolean.FALSE, list.editableOf(n));
			assertEquals(Boolean.TRUE, list.disabledOf(n));
		}
		list.type(0, "X");
		assertEquals(Arrays.asList("T1", "T2"), model.getValue());
	}

	/**
	 * A list that stops being disabled while it is edited makes its values editable again.
	 */
	public void testEditableAfterDisabled() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T1", "T2"));
		model.setEditable(false);
		ValueList list = list(model, FieldSpec.of(String.class, "Texts"));
		mode(model, false, true);

		mode(model, true, false);

		for (int n = 0; n < 2; n++) {
			assertEquals(Boolean.TRUE, list.editableOf(n));
			assertEquals(Boolean.FALSE, list.disabledOf(n));
		}
		list.type(0, "X");
		assertEquals(Arrays.asList("X", "T2"), model.getValue());
	}

	/**
	 * A value added to a list that goes back to being displayed after being disabled is read-only,
	 * like the values that were there before.
	 */
	public void testExternalChangeAfterDisabled() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T1"));
		ValueList list = list(model, FieldSpec.of(String.class, "Texts"));
		mode(model, false, true);
		mode(model, false, false);

		model.setValue(Arrays.asList("T1", "T2"));

		assertReadOnly(list);
	}

	/**
	 * Sets the state of the list the way a form field does when its mode is applied: the disabled
	 * state first, then the editability.
	 */
	private static void mode(AbstractFieldModel model, boolean editable, boolean disabled) {
		model.setDisabled(disabled);
		model.setEditable(editable);
	}

	private static void assertReadOnly(ValueList list) {
		for (int n = 0; n < list.elements().size(); n++) {
			assertEquals("Value " + n + " is not editable", Boolean.FALSE, list.editableOf(n));
			assertEquals("Value " + n + " is not disabled", Boolean.FALSE, list.disabledOf(n));
		}
	}

	/**
	 * An unordered collection is written back as a list in the order its values are displayed in,
	 * so that a value keeps the position it was entered at.
	 */
	public void testUnorderedValues() {
		FieldModel model = new AbstractFieldModel(new LinkedHashSet<>(Arrays.asList("T1", "T2")));
		ValueList list = list(model, FieldSpec.of(String.class, "Texts"));

		list.type(1, "X");

		Object stored = list.getFieldModel().getValue();
		assertTrue("The collection is written back as a list, got: " + stored, stored instanceof List<?>);
		assertEquals(Arrays.asList("T1", "X"), stored);
	}

	/**
	 * A field holding nothing displays no value; the add button starts the first one.
	 */
	public void testEmptyField() {
		ValueList list = list(new AbstractFieldModel(null), FieldSpec.of(String.class, "Texts"));

		assertEquals(0, list.elements().size());

		list.add();

		assertEquals(1, list.elements().size());
		assertEquals(Collections.singletonList(null), list.getFieldModel().getValue());
	}

	/**
	 * A list of files takes several files in one upload and appends one value per file, in the
	 * order they were sent, after the files already there.
	 */
	public void testUploadAppendsValues() {
		BinaryData a = BinaryDataFactory.createBinaryData("A".getBytes(), "text/plain", "a.txt");
		ValueList list = list(new AbstractFieldModel(Arrays.asList(a)), files(), FieldControlRegistry.BINARY);
		ReactControl first = list.elements().get(0);

		list.handleUpload(null, Arrays.asList(
			TestReactFileChipsControl.part("c.txt", "C"),
			TestReactFileChipsControl.part("d.txt", "DD"),
			TestReactFileChipsControl.part("e.txt", "EEE")));

		List<?> value = (List<?>) list.getFieldModel().getValue();
		assertEquals(4, value.size());
		assertSame(a, value.get(0));
		assertEquals("c.txt", ((BinaryData) value.get(1)).getName());
		assertEquals("d.txt", ((BinaryData) value.get(2)).getName());
		assertEquals("e.txt", ((BinaryData) value.get(3)).getName());
		assertEquals(4, list.elements().size());
		assertSame("The value already there keeps its control", first, list.elements().get(0));
	}

	/**
	 * The first upload into an empty list of files creates the collection.
	 */
	public void testUploadIntoEmptyList() {
		ValueList list = list(new AbstractFieldModel(null), files(), FieldControlRegistry.BINARY);

		list.handleUpload(null, Arrays.asList(TestReactFileChipsControl.part("c.txt", "C")));

		assertEquals(1, ((List<?>) list.getFieldModel().getValue()).size());
		assertEquals(1, list.elements().size());
	}

	/**
	 * A list of files tells its client that values are added by upload, and which files its file
	 * picker offers.
	 */
	public void testUploadAnnounced() {
		ValueList list = list(new AbstractFieldModel(null), files().setAcceptedTypes("*.pdf, image/*"),
			FieldControlRegistry.BINARY);

		assertEquals(Boolean.TRUE, list.state(ReactValueListControl.UPLOAD));
		assertEquals("image/*,.pdf", list.state(UploadSupport.ACCEPT));
		assertNotNull(list.state(UploadSupport.MAX_UPLOAD_SIZE));
	}

	/**
	 * Values that are not created from files are added empty: the list announces no upload and
	 * ignores one.
	 */
	public void testNoUploadForTexts() {
		ValueList list = list(Arrays.asList("T1"), FieldSpec.of(String.class, "Texts").setMultiple(true));

		assertEquals(Boolean.FALSE, list.state(ReactValueListControl.UPLOAD));
		assertNull(list.state(UploadSupport.ACCEPT));

		list.handleUpload(null, Arrays.asList(TestReactFileChipsControl.part("c.txt", "C")));

		assertEquals(Arrays.asList("T1"), list.getFieldModel().getValue());
	}

	/**
	 * A list of files that is only displayed takes no upload.
	 */
	public void testUploadNotEditable() {
		AbstractFieldModel model = new AbstractFieldModel(null);
		model.setEditable(false);
		ValueList list = list(model, files(), FieldControlRegistry.BINARY);

		list.handleUpload(null, Arrays.asList(TestReactFileChipsControl.part("c.txt", "C")));

		assertNull(list.getFieldModel().getValue());
		assertEquals(0, list.elements().size());
	}

	/**
	 * A list stating a maximum number of values publishes it, refuses a value added at the maximum
	 * and takes one again after a removal.
	 */
	public void testAddAtMaximum() {
		ValueList list = list(Arrays.asList("T1", "T2"), FieldSpec.of(String.class, "Texts").setMaxCount(2));
		assertEquals(Integer.valueOf(2), list.state(ValueCountLimit.MAX_COUNT));

		try {
			list.add();
			fail("A value beyond the maximum must be refused.");
		} catch (TopLogicException ex) {
			assertEquals(ERROR_KEY, ex.getErrorKey().getKey());
		}
		assertEquals(Arrays.asList("T1", "T2"), list.getFieldModel().getValue());

		list.remove(0);
		list.add();
		assertEquals(Arrays.asList("T2", null), list.getFieldModel().getValue());
	}

	/**
	 * A list without a maximum publishes none and takes any number of values.
	 */
	public void testNoMaximum() {
		ValueList list = list(Arrays.asList("T1", "T2"), FieldSpec.of(String.class, "Texts"));
		assertEquals(Integer.valueOf(0), list.state(ValueCountLimit.MAX_COUNT));

		list.add();
		assertEquals(3, list.elements().size());
	}

	/**
	 * An upload of more files than the maximum leaves room for is refused as a whole, naming the
	 * maximum, the number of files and the room left; an upload that fits is taken.
	 */
	public void testUploadBeyondMaximum() {
		BinaryData a = BinaryDataFactory.createBinaryData("A".getBytes(), "text/plain", "a.txt");
		ValueList list =
			list(new AbstractFieldModel(Arrays.asList(a)), files().setMaxCount(3), FieldControlRegistry.BINARY);

		try {
			list.handleUpload(null, Arrays.asList(
				TestReactFileChipsControl.part("c.txt", "C"),
				TestReactFileChipsControl.part("d.txt", "D"),
				TestReactFileChipsControl.part("e.txt", "E")));
			fail("An upload beyond the maximum must be refused.");
		} catch (TopLogicException ex) {
			assertEquals(ERROR_KEY, ex.getErrorKey().getKey());
			assertEquals(List.of(3, 3, 2), List.of(ex.getErrorKey().arguments()));
		}
		assertEquals("Nothing of a refused upload is added.", Arrays.asList(a), list.getFieldModel().getValue());

		list.handleUpload(null, Arrays.asList(
			TestReactFileChipsControl.part("c.txt", "C"),
			TestReactFileChipsControl.part("d.txt", "D")));
		assertEquals(3, ((List<?>) list.getFieldModel().getValue()).size());
	}

	/**
	 * Values with an order of their own are displayed in it, the collection keeps its order.
	 */
	public void testValuesInDisplayOrder() {
		ValueList list = list(Arrays.asList("T3", "T1", "T2"), sorted());

		assertEquals(Arrays.asList("T1", "T2", "T3"), list.values());
		assertEquals(Arrays.asList("T3", "T1", "T2"), list.getFieldModel().getValue());
	}

	/**
	 * A value entered or removed at a displayed position is the one shown there. The values keep
	 * their places while they are edited, and are arranged again when the field is displayed.
	 */
	public void testEditingInDisplayOrder() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList("T3", "T1", "T2"));
		ValueList list = list(model, sorted());

		list.type(0, "T4");
		assertEquals(Arrays.asList("T3", "T4", "T2"), model.getValue());
		assertEquals(Arrays.asList("T4", "T2", "T3"), list.values());

		list.add();
		assertEquals(Arrays.asList("T3", "T4", "T2", null), model.getValue());
		assertEquals(Arrays.asList("T4", "T2", "T3", null), list.values());
		list.type(3, "T0");
		assertEquals(Arrays.asList("T3", "T4", "T2", "T0"), model.getValue());

		list.remove(1);
		assertEquals(Arrays.asList("T3", "T4", "T0"), model.getValue());
		assertEquals(Arrays.asList("T4", "T3", "T0"), list.values());
		list.type(2, "T1");
		assertEquals(Arrays.asList("T3", "T4", "T1"), model.getValue());

		model.setEditable(false);
		assertEquals(Arrays.asList("T1", "T3", "T4"), list.values());
		assertEquals(Arrays.asList("T3", "T4", "T1"), model.getValue());
	}

	/**
	 * A collection written from elsewhere is arranged, also where it holds as many values.
	 */
	public void testExternalChangeInDisplayOrder() {
		ValueList list = list(Arrays.asList("T3", "T1"), sorted());

		list.getFieldModel().setValue(Arrays.asList("T2", "T0"));

		assertEquals(Arrays.asList("T0", "T2"), list.values());
	}

	/**
	 * The order of an ordered field is the one the user gives its values.
	 */
	public void testOrderedFieldIsNotSorted() {
		assertEquals(Arrays.asList("T3", "T1"), list(Arrays.asList("T3", "T1"), sorted().setOrdered(true)).values());
	}

	/**
	 * The preview and the label of several values name them in the order they are displayed in.
	 */
	public void testTextsInDisplayOrder() {
		FieldSpec field = sorted();
		List<String> values = Arrays.asList("T3", "T1", "T2");

		assertEquals("T1, T2, T3", FieldControlRegistry.previewText(field, FieldControlRegistry.TEXT, values));
		assertEquals("T1, T2, T3", FieldControlRegistry.previewText(field, FieldControlRegistry.LABEL, values));
		ReactContext context = new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test"));
		assertEquals("T1, T2, T3", FieldControlRegistry.LABEL
			.createControl(context, field, new AbstractFieldModel(values)).scriptingScalarState()
			.get(FieldState.VALUE__PROP));
	}

	private static FieldSpec sorted() {
		return FieldSpec.of(String.class, "Texts").setMultiple(true).setValueOrder(Comparator.<String> naturalOrder());
	}

	/** The key of the problem of adding more values than the maximum allows. */
	private static final String ERROR_KEY = I18NConstants.ERROR_TOO_MANY_VALUES_ADDED__MAX_SELECTED_ROOM.getKey();

	private static FieldSpec files() {
		return FieldSpec.of(BinaryData.class, "Files").setMultiple(true);
	}

	private static FieldSpec ordered() {
		return FieldSpec.of(String.class, "Texts").setOrdered(true);
	}

	/**
	 * A text rejected in a value is an error of the field, until all rejected texts are replaced or
	 * their values removed.
	 */
	public void testRejectedInputIsErrorOfField() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList(1, 2, 3));
		ValueList list = numbers(model);
		list.type(0, "one");
		ResKey first = model.getInputError();
		assertNotNull(first);
		list.type(1, "two");
		assertEquals(first, model.getInputError());
		assertEquals(Arrays.asList(1, 2, 3), model.getValue());

		list.type(0, "5");
		assertNotNull(model.getInputError());
		assertFalse(first.equals(model.getInputError()));

		list.remove(1);
		assertNull(model.getInputError());
		assertEquals(2, list.elements().size());
	}

	/**
	 * When the error of the field is dropped because its edit has ended, each value is shown again in
	 * place of the text rejected in it.
	 */
	public void testRejectedInputDroppedWithErrorOfField() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList(1, 2));
		ValueList list = numbers(model);
		list.type(0, "one");
		list.type(1, "two");

		model.setError(null);
		assertNull(model.getInputError());
		for (int n = 0; n < 2; n++) {
			AbstractFieldModel element =
				(AbstractFieldModel) ((ReactFormFieldControl) list.elements().get(n)).getFieldModel();
			assertNull(element.getInputError());
		}
		assertEquals(List.of("1", "2"), list.values());
	}

	/** A list created anew for a field shows the texts rejected in the values of the former list. */
	public void testRejectedInputOfFormerList() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList(1, 2, 3));
		ValueList former = numbers(model);
		former.type(1, "two");
		former.type(2, "three");
		former.cleanupTree();

		ValueList list = numbers(model);
		assertEquals(List.of("1", "two", "three"), list.values());
		ResKey second = model.getInputError();
		assertNotNull(second);

		list.type(1, "5");
		assertEquals(List.of("1", "5", "three"), list.values());
		assertEquals(Arrays.asList(1, 5L, 3), model.getValue());
		assertNotNull(model.getInputError());
		assertFalse(second.equals(model.getInputError()));

		list.remove(0);
		assertEquals(List.of("5", "three"), list.values());
		assertNotNull(model.getInputError());

		list.type(1, "7");
		assertNull(model.getInputError());
	}

	/** Each number of a list with a debounce follows the typing in its own input. */
	public void testNumberTypedSoFarInAList() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList(1L, 2L));
		ValueList list = list(model, FieldSpec.of(Integer.class, "Numbers").setDebounce(Long.valueOf(300)),
			(context, field, element) -> new ReactNumberInputControl(context, element, new DecimalFormat("0")));
		ReactControl second = list.elements().get(1);

		second.executeClientCommand(ReactFormFieldControl.CMD_VALUE_TYPED, Map.of(FieldValueArguments.VALUE, "25"));
		second.executeClientCommand(ReactFormFieldControl.CMD_VALUE_TYPED, Map.of(FieldValueArguments.VALUE, "-"));

		assertEquals(Arrays.asList(1L, 25L), model.getValue());
		assertNull(model.getInputError());
		assertSame("The input being typed in stays.", second, list.elements().get(1));
	}

	/** Only a finished edit of a typed value is reported, by the values added later as well. */
	public void testFinishedEditOfAValueIsReported() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList(1L));
		ValueList list = numbers(model);
		List<Object> reported = new ArrayList<>();
		list.setElementCommitListener(reported::add);
		List<Boolean> typing = new ArrayList<>();
		model.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				typing.add(Boolean.valueOf(list.isTyping()));
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Not of interest.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Not of interest.
			}
		});

		list.executeClientCommand(ReactValueListControl.CMD_ADD_ELEMENT, Map.of());
		ReactControl added = list.elements().get(1);
		added.executeClientCommand(ReactFormFieldControl.CMD_VALUE_TYPED, Map.of(FieldValueArguments.VALUE, "2"));
		added.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, "25"));
		assertEquals("Adding a value is finished at once, typing one is not.",
			List.of(Boolean.FALSE, Boolean.TRUE, Boolean.TRUE), typing);
		assertEquals(List.of(), reported);

		added.executeClientCommand(ReactFormFieldControl.COMMIT_COMMAND, Map.of());
		assertEquals(List.of(Arrays.asList(1L, 25L)), reported);
		assertFalse(list.isTyping());

		list.setElementCommitListener(null);
		added.executeClientCommand(ReactFormFieldControl.COMMIT_COMMAND, Map.of());
		assertEquals(1, reported.size());
	}

	private static ValueList numbers(FieldModel model) {
		return list(model, FieldSpec.of(Integer.class, "Numbers"),
			(context, field, element) -> new ReactNumberInputControl(context, element, new DecimalFormat("0")));
	}

	private static ValueList list(Object value, FieldSpec spec) {
		return list(new AbstractFieldModel(value), spec);
	}

	private static ValueList list(FieldModel model, FieldSpec spec) {
		return list(model, spec, FieldControlRegistry.TEXT);
	}

	private static ValueList list(FieldModel model, FieldSpec spec, ReactFieldControlProvider elementProvider) {
		ReactContext context = new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test"));
		return new ValueList(context, model, spec, elementProvider);
	}

	/**
	 * A {@link ReactValueListControl} exposing its server-side state, and the gestures of its
	 * client, for assertions.
	 */
	private static final class ValueList extends ReactValueListControl {

		ValueList(ReactContext context, FieldModel listModel, FieldSpec fieldSpec,
				ReactFieldControlProvider elementProvider) {
			super(context, listModel, fieldSpec, elementProvider);
		}

		/** The controls editing the single values, in value order. */
		List<ReactControl> elements() {
			return displayedChildren();
		}

		/** How the values are arranged. */
		Object layout() {
			return getState(LAYOUT);
		}

		/** The value of the given state property. */
		Object state(String key) {
			return getState(key);
		}

		/** Whether the client offers arranging the values. */
		Object ordered() {
			return getState(ORDERED);
		}

		/** The value the control at the given position holds. */
		Object valueOf(int index) {
			return elements().get(index).scriptingScalarState().get(FieldState.VALUE__PROP);
		}

		/** The displayed values, in display order. */
		List<Object> values() {
			List<Object> result = new ArrayList<>();
			for (int n = 0; n < elements().size(); n++) {
				result.add(valueOf(n));
			}
			return result;
		}

		/** Whether the control at the given position can be changed. */
		Object editableOf(int index) {
			return elements().get(index).scriptingScalarState().get(FieldState.EDITABLE__PROP);
		}

		/** Whether the control at the given position is shown as an inactive input. */
		Object disabledOf(int index) {
			return elements().get(index).scriptingScalarState().get(FieldState.DISABLED__PROP);
		}

		/** Enters the given text into the control at the given position, as its client does. */
		void type(int index, String text) {
			elements().get(index).executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
				Map.of(FieldValueArguments.VALUE, text));
		}

		/** Appends an empty value, as the client's add button does. */
		void add() {
			executeClientCommand(CMD_ADD_ELEMENT, Map.of());
		}

		/** Drops the value at the given position, as a recorded step does. */
		void remove(int index) {
			executeClientCommand(CMD_REMOVE_ELEMENT,
				Map.of(RemoveElementArguments.INDEX, Integer.valueOf(index)));
		}

		/** The key the client names the value at the given position by. */
		String key(int index) {
			return elements().get(index).getID();
		}

		/** Drops the value with the given key, as the client's remove button does. */
		void removeKey(String key) {
			executeClientCommand(CMD_REMOVE_ELEMENT, Map.of(RemoveElementArguments.KEY, key));
		}

		/** Moves the value with the given key to the given position, as the client's gesture does. */
		void moveKey(String key, int targetIndex) {
			executeClientCommand(CMD_MOVE_ELEMENT, Map.of(MoveElementArguments.KEY, key,
				MoveElementArguments.TARGET_INDEX, Integer.valueOf(targetIndex)));
		}

		/** Moves the value at the given position to the given one, as a recorded step does. */
		void move(int index, int targetIndex) {
			executeClientCommand(CMD_MOVE_ELEMENT,
				Map.of(MoveElementArguments.INDEX, Integer.valueOf(index),
					MoveElementArguments.TARGET_INDEX, Integer.valueOf(targetIndex)));
		}
	}

	/**
	 * The test suite, started with the resource bundles a field's messages need.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactValueListControl.class, ResourcesModule.Module.INSTANCE));
	}

}
