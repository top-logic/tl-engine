/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.TextPart;

import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.layout.react.control.form.ImageValues;
import com.top_logic.layout.react.control.form.ReactImageFieldControl;
import com.top_logic.layout.react.control.photo.ReactPhotoCaptureControl;
import com.top_logic.layout.react.control.upload.ReactFileUploadControl;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataValue;
import com.top_logic.basic.io.binary.SimpleBinaryDataValue;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.audio.ReactAudioRecorderControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.MoveElementArguments;
import com.top_logic.layout.react.control.form.ReactBinaryFieldControl;
import com.top_logic.layout.react.control.form.ReactCheckboxControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.form.ReactValueListControl;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.BinaryChannelBinding;

/**
 * Tests that an input bound to a channel by a {@link ChannelFieldBinding} always shows what the
 * channel holds, also when a write of the user is refused or needs an answer first.
 */
public class TestChannelFieldBindingVeto extends TestCase {

	private static final String OLD = "old";

	private static final String NEW = "new";

	private VetoFixture _window;

	private ViewChannel _channel;

	private AbstractFieldModel _field;

	/** The values the input reported as finished. */
	private List<Object> _committed;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_window = new VetoFixture();
		_channel = _window.channel("value", OLD);
		_committed = new ArrayList<>();
	}

	/**
	 * While the question is open and after "Cancel", the input shows the value the channel holds;
	 * entering the same value again asks again.
	 */
	public void testCancelKeepsTheValueAndAsksAgain() {
		ReactTextInputControl input = textInput();

		enter(input, NEW);
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		assertShown(input, OLD);

		_window.dialogs.cancel();
		assertShown(input, OLD);
		assertTrue("The unsaved input is kept.", _window.form.isDirty());

		enter(input, NEW);
		assertEquals("The same value asks again.", 2, _window.dialogs.opened());
	}

	/**
	 * After "Discard", the input shows the value the user entered, which the channel holds now.
	 */
	public void testDiscardShowsTheEnteredValue() {
		ReactTextInputControl input = textInput();

		enter(input, NEW);
		_window.dialogs.discard();

		assertShown(input, NEW);
		assertEquals(1, _window.dialogs.opened());
	}

	/**
	 * A write that is refused for good leaves no question, and the input shows the value of the
	 * channel.
	 */
	public void testFinalRefusalShowsTheValueOfTheChannel() {
		ReactTextInputControl input = textInput();
		_window.refuseFinally = true;

		try {
			enter(input, NEW);
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}

		assertFalse(_window.dialogs.isOpen());
		assertShown(input, OLD);

		_window.refuseFinally = false;
		_window.form.executeDiscard();
		enter(input, NEW);
		assertShown(input, NEW);
	}

	/**
	 * The value picked in a field without a submit gesture is reported once it is written, not while
	 * the user is asked.
	 */
	public void testPickedValueIsReportedAfterTheAnswer() {
		_channel = _window.channel("flag", Boolean.FALSE);
		_field = new AbstractFieldModel(null);
		ChannelFieldBinding.bind(_channel, _field, false, false).setCommitListener(_committed::add);
		ReactCheckboxControl input = new ReactCheckboxControl(_window.context, _field);

		enter(input, Boolean.TRUE);
		assertEquals(List.of(), _committed);
		_window.dialogs.cancel();
		assertEquals(List.of(), _committed);
		assertShown(input, Boolean.FALSE);

		enter(input, Boolean.TRUE);
		_window.dialogs.discard();
		assertEquals(List.of(Boolean.TRUE), _committed);
		assertShown(input, Boolean.TRUE);
	}

	/**
	 * Enter in a text input reports the entered value once it is written, and nothing if the user
	 * keeps the unsaved input.
	 */
	public void testSubmitIsReportedAfterTheAnswer() {
		ReactTextInputControl input = textInput();
		input.setSubmitListener(_committed::add);

		submit(input, NEW);
		assertEquals(List.of(), _committed);
		_window.dialogs.cancel();
		assertEquals(List.of(), _committed);

		submit(input, NEW);
		_window.dialogs.discard();
		assertEquals(List.of(NEW), _committed);
		assertShown(input, NEW);
	}

	/**
	 * The client reports a finished edit right after its value: while the user is asked about the
	 * value, the edit is not finished, and never with the former value.
	 */
	public void testFinishedEditIsReportedAfterTheAnswer() {
		ReactTextInputControl input = textInput();
		input.setCommitListener(_committed::add);

		enter(input, NEW);
		finish(input);
		assertEquals(List.of(), _committed);
		_window.dialogs.cancel();
		assertEquals(List.of(), _committed);

		enter(input, NEW);
		finish(input);
		_window.dialogs.discard();
		assertEquals(List.of(NEW), _committed);

		finish(input);
		assertEquals("The next finished edit is reported at once.", List.of(NEW, NEW), _committed);
	}

	/**
	 * The user enters something else before the value is written: the second question keeps the channel
	 * and the input as they are as well, and the value is reported once after the last answer.
	 */
	public void testValueIsReportedAfterASecondQuestion() {
		ReactTextInputControl input = textInput();
		VetoFixture.UnsavedInput other = askAgainAfterTheFirstAnswer();
		List<Object> submitted = new ArrayList<>();
		input.setCommitListener(_committed::add);
		input.setSubmitListener(submitted::add);

		submit(input, NEW);
		finish(input);
		_window.dialogs.discard();
		assertEquals("The retry asks about the other input.", 2, _window.dialogs.opened());
		assertShown(input, OLD);
		assertEquals(List.of(), _committed);
		assertEquals(List.of(), submitted);

		_window.dialogs.discard();
		assertFalse(other.isDirty());
		assertShown(input, NEW);
		assertEquals(List.of(NEW), _committed);
		assertEquals(List.of(NEW), submitted);
	}

	/**
	 * A picked value is reported after a second question, too.
	 */
	public void testPickedValueIsReportedAfterASecondQuestion() {
		_channel = _window.channel("flag", Boolean.FALSE);
		_field = new AbstractFieldModel(null);
		ChannelFieldBinding.bind(_channel, _field, false, false).setCommitListener(_committed::add);
		ReactCheckboxControl input = new ReactCheckboxControl(_window.context, _field);
		askAgainAfterTheFirstAnswer();

		enter(input, Boolean.TRUE);
		_window.dialogs.discard();
		assertEquals(2, _window.dialogs.opened());
		assertShown(input, Boolean.FALSE);
		assertEquals(List.of(), _committed);

		_window.dialogs.discard();
		assertShown(input, Boolean.TRUE);
		assertEquals(List.of(Boolean.TRUE), _committed);
	}

	/** Unsaved input the channel asks about only when the one of the form is given up. */
	private VetoFixture.UnsavedInput askAgainAfterTheFirstAnswer() {
		VetoFixture.UnsavedInput other = new VetoFixture.UnsavedInput();
		_channel.addVetoListener((sender, oldValue, newValue) -> !_window.form.isDirty() && other.isDirty()
			? List.<StateHandler> of(other) : List.<StateHandler> of());
		return other;
	}

	/**
	 * An input for several values shows all values of the channel after "Cancel", and all chosen ones
	 * after "Discard".
	 */
	public void testSeveralValues() {
		ViewChannel channel = _window.channel("several", List.of(OLD));
		SimpleSelectFieldModel field = new SimpleSelectFieldModel(null, List.of(OLD, NEW), true);
		ChannelFieldBinding.bind(channel, field, true, true).setCommitListener(_committed::add);
		List<Object> seen = new ArrayList<>();
		field.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				seen.add(source.getValue());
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
		ReactDropdownSelectControl input =
			new ReactDropdownSelectControl(_window.context, field, MetaLabelProvider.INSTANCE, null, false);
		input.executeCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		List<String> both = List.of(input.objectIdentities().idOf(OLD), input.objectIdentities().idOf(NEW));

		enter(input, both);
		assertEquals(List.of(OLD), field.getValue());
		_window.dialogs.cancel();
		assertEquals(List.of(OLD), field.getValue());
		assertEquals(List.of(OLD), channel.get());
		assertEquals(List.of(), _committed);

		enter(input, both);
		_window.dialogs.discard();
		assertEquals(List.of(OLD, NEW), field.getValue());
		assertEquals(List.of(OLD, NEW), channel.get());
		assertEquals(1, _committed.size());
		assertEquals("Another listener ends with the written value.", List.of(OLD, NEW), seen.get(seen.size() - 1));
	}

	/**
	 * A finished edit whose value was refused for good reports nothing.
	 */
	public void testFinishedEditOfARefusedValueIsNotReported() {
		ReactTextInputControl input = textInput();
		input.setCommitListener(_committed::add);
		_window.refuseFinally = true;
		try {
			enter(input, NEW);
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}

		finish(input);
		assertEquals(List.of(), _committed);

		finish(input);
		assertEquals(List.of(OLD), _committed);
	}

	/**
	 * A select shows the option of the channel, although its client has shown the chosen one
	 * already.
	 */
	public void testSelectShowsTheOptionOfTheChannel() {
		SimpleSelectFieldModel field = new SimpleSelectFieldModel(null, List.of(OLD, NEW), false);
		_field = field;
		ChannelFieldBinding.bind(_channel, field, true, false);
		ReactDropdownSelectControl input =
			new ReactDropdownSelectControl(_window.context, field, MetaLabelProvider.INSTANCE, null, false);
		input.executeCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		String id = input.objectIdentities().idOf(NEW);

		enter(input, List.of(id));
		assertChosen(input, OLD);
		_window.dialogs.cancel();
		assertChosen(input, OLD);

		enter(input, List.of(id));
		assertEquals(2, _window.dialogs.opened());
		_window.dialogs.discard();
		assertChosen(input, NEW);
	}

	/**
	 * An uploaded file asks about the unsaved input like a value that is entered, and is stored
	 * after "Discard".
	 */
	public void testUploadAsks() {
		_channel = _window.channel("file", null);
		_field = new AbstractFieldModel(null);
		ChannelFieldBinding.bind(_channel, _field, false, false);
		ReactBinaryFieldControl input = new ReactBinaryFieldControl(_window.context, _field);

		upload(input);
		assertNull(_field.getValue());
		assertEquals("The upload is over.", "idle", input.scriptingScalarState().get("status"));
		_window.dialogs.cancel();
		assertNull(_channel.get());
		assertNull(_field.getValue());

		upload(input);
		_window.dialogs.discard();
		assertEquals("a.txt", ((BinaryData) _channel.get()).getName());
		assertSame(_channel.get(), _field.getValue());
	}

	/**
	 * A recording asks about the unsaved input as well, and the recorder keeps what the channel
	 * holds.
	 */
	public void testRecordingAsks() {
		_channel = _window.channel("recording", null);
		BinaryDataValue recording = new SimpleBinaryDataValue();
		BinaryChannelBinding.bind(_channel, recording);
		ReactAudioRecorderControl recorder = new ReactAudioRecorderControl(_window.context, recording);
		Runnable record = () -> UploadSupport.handleUpload(recorder, null,
			List.of(new TextPart("audio", "a.webm", "content")));

		record.run();
		assertNull(recording.getData());
		_window.dialogs.cancel();
		assertNull(recording.getData());
		assertNull(_channel.get());

		record.run();
		_window.dialogs.discard();
		assertNotNull(_channel.get());
		assertSame(_channel.get(), recording.getData());
	}

	/** A file dropped on a plain upload field. */
	public void testPlainUploadAsks() {
		_channel = _window.channel("file", null);
		_field = new AbstractFieldModel(null);
		ChannelFieldBinding.bind(_channel, _field, false, false);
		ReactFileUploadControl input = new ReactFileUploadControl(_window.context, _field);

		checkUpload(() -> upload(input), () -> {
			assertUploadOver(input);
			return _field.getValue();
		});
		assertEquals("a.txt", ((BinaryData) _channel.get()).getName());
	}

	/** A photo taken with the camera. */
	public void testPhotoAsks() {
		_channel = _window.channel("photo", null);
		BinaryDataValue photo = new SimpleBinaryDataValue();
		BinaryChannelBinding.bind(_channel, photo);
		ReactPhotoCaptureControl input = new ReactPhotoCaptureControl(_window.context, photo);

		checkUpload(() -> UploadSupport.handleUpload(input, null, List.of(new TextPart("photo", "a.png", "content"))),
			() -> {
				assertUploadOver(input);
				return photo.getData();
			});
	}

	/** The image of a field holding one. */
	public void testImageAsks() {
		_channel = _window.channel("image", null);
		_field = new AbstractFieldModel(null);
		ChannelFieldBinding.bind(_channel, _field, false, false);
		ReactImageFieldControl input =
			new ReactImageFieldControl(_window.context, _field, ImageValues.FILES, false, false);

		checkUpload(() -> upload(input), () -> {
			assertEquals("A tile for each image.", _field.getValue() == null ? 0 : 1, tiles(input).size());
			return _field.getValue();
		});
	}

	/**
	 * The images of a field holding several: the tiles keep their keys and their order while adding
	 * an image is refused.
	 */
	public void testAddedImageAsks() {
		BinaryData first = BinaryDataFactory.createBinaryData(new byte[] { 1 }, "image/png", "first.png");
		_channel = _window.channel("images", List.of(first));
		_field = new AbstractFieldModel(null);
		ChannelFieldBinding.bind(_channel, _field, false, true);
		ReactImageFieldControl input =
			new ReactImageFieldControl(_window.context, _field, ImageValues.FILES, true, true);
		List<?> before = tiles(input);

		_window.refuseFinally = true;
		assertRefused(() -> upload(input));
		assertEquals(before, tiles(input));
		_window.refuseFinally = false;

		upload(input);
		assertEquals(before, tiles(input));
		_window.dialogs.cancel();
		assertEquals(before, tiles(input));
		assertEquals(List.of(first), _channel.get());

		upload(input);
		_window.dialogs.discard();
		assertEquals(2, ((List<?>) _channel.get()).size());
		assertEquals(_channel.get(), _field.getValue());
		assertEquals("The first image keeps its tile.", before.get(0), tiles(input).get(0));
		assertEquals(2, tiles(input).size());
	}

	private static List<?> tiles(ReactImageFieldControl input) {
		return (List<?>) input.scriptingScalarState(ProjectionMode.AGENT).get(ReactImageFieldControl.IMAGES);
	}

	private static void assertUploadOver(ReactControl input) {
		assertEquals("The upload is over.", "idle", input.scriptingScalarState().get("status"));
	}

	/**
	 * Uploads to an input that holds nothing yet: refused for good, kept back by the user, and
	 * performed.
	 *
	 * @param shown
	 *        What the input holds.
	 */
	private void checkUpload(Runnable upload, Supplier<Object> shown) {
		_window.refuseFinally = true;
		assertRefused(upload);
		assertNull(_channel.get());
		assertNull(shown.get());
		assertFalse(_window.dialogs.isOpen());
		_window.refuseFinally = false;

		upload.run();
		assertNull("Nothing is shown while the user is asked.", shown.get());
		_window.dialogs.cancel();
		assertNull(_channel.get());
		assertNull(shown.get());

		upload.run();
		_window.dialogs.discard();
		assertNotNull(_channel.get());
		assertSame(_channel.get(), shown.get());
		assertEquals(2, _window.dialogs.opened());
	}

	private static void assertRefused(Runnable action) {
		try {
			action.run();
		} catch (VetoFixture.Refused ex) {
			return;
		}
		fail("The refusal is the failure of the upload.");
	}

	/**
	 * The values of a list field keep their places if moving one of them is refused.
	 */
	public void testRefusedMoveKeepsThePlaces() {
		_channel = _window.channel("files", List.of("a", "b", "c"));
		_field = new AbstractFieldModel(null);
		ChannelFieldBinding.bind(_channel, _field, false, true);
		FieldSpec spec = FieldSpec.of(String.class, "Texts").setOrdered(true);
		ReactValueListControl input = new ReactValueListControl(_window.context, _field, spec,
			(context, element, model) -> new ReactTextInputControl(context, model));
		List<String> before = shownValues(input);
		List<ReactControl> elements = List.copyOf(input.displayedChildren());

		Runnable move = () -> input.executeCommand(ReactValueListControl.CMD_MOVE_ELEMENT,
			Map.of(MoveElementArguments.KEY, elements.get(0).getID(), MoveElementArguments.TARGET_INDEX, 2));
		move.run();
		assertEquals(before, shownValues(input));
		assertEquals("Every value keeps its input.", elements, List.copyOf(input.displayedChildren()));
		_window.dialogs.cancel();
		assertEquals(List.of("a", "b", "c"), _field.getValue());

		move.run();
		_window.dialogs.discard();
		assertEquals(List.of("b", "c", "a"), _channel.get());
		assertEquals(List.of("b", "c", "a"), shownValues(input));
	}

	/**
	 * A number stored while the user types it: refused, the field shows the number of the channel, and
	 * the end of the edit is reported once, after the answer.
	 */
	public void testTypedNumber() {
		_channel = _window.channel("number", Integer.valueOf(1));
		_field = new AbstractFieldModel(null);
		ChannelFieldBinding.bind(_channel, _field, false, false);
		ReactNumberInputControl input = numberInput(_window.context, _field);
		input.setDebounce(Long.valueOf(100));
		input.setCommitListener(_committed::add);

		type(input, "12");
		assertEquals(Integer.valueOf(1), _channel.get());
		assertEquals("1", shownText(input));
		finish(input);
		assertEquals("The user has not answered yet.", List.of(), _committed);
		_window.dialogs.cancel();
		assertEquals("1", shownText(input));
		assertEquals(List.of(), _committed);

		type(input, "12");
		finish(input);
		_window.dialogs.discard();
		assertEquals(12, ((Number) _channel.get()).intValue());
		assertEquals("12", shownText(input));
		assertEquals(1, _committed.size());
	}

	/**
	 * The values of a list, one of them typed: the value is reported when its edit is finished, not when
	 * it is stored after the answer. A change finished with itself is reported after the answer.
	 */
	public void testTypedValueOfList() {
		_channel = _window.channel("numbers", List.of(Integer.valueOf(1)));
		_field = new AbstractFieldModel(null);
		ChannelFieldBinding binding = ChannelFieldBinding.bind(_channel, _field, false, true);
		ReactValueListControl input = new ReactValueListControl(_window.context, _field,
			FieldSpec.of(Integer.class, "Numbers"), (context, element, model) -> numberInput(context, model));
		input.setElementCommitListener(_committed::add);
		binding.setCommitListener(_committed::add, () -> !input.isTyping());

		type(input.displayedChildren().iterator().next(), "12");
		_window.dialogs.discard();
		assertEquals(12, ((Number) ((List<?>) _channel.get()).get(0)).intValue());
		assertEquals("The user is still typing.", List.of(), _committed);

		_window.form.edit();
		type(input.displayedChildren().iterator().next(), "123");
		finish((ReactFormFieldControl) input.displayedChildren().iterator().next());
		assertEquals(List.of(), _committed);
		_window.dialogs.discard();
		assertEquals("Reported once.", List.of(_channel.get()), _committed);

		_committed.clear();
		_window.form.edit();
		input.executeCommand(ReactValueListControl.CMD_ADD_ELEMENT, Map.of());
		assertEquals(List.of(), _committed);
		_window.dialogs.discard();
		assertEquals("Finished with the change itself.", List.of(_channel.get()), _committed);
	}

	private static ReactNumberInputControl numberInput(ReactContext context, FieldModel model) {
		return new ReactNumberInputControl(context, model, new DecimalFormat("0"));
	}

	private static void type(ReactControl input, String text) {
		input.executeCommand(ReactFormFieldControl.CMD_VALUE_TYPED, Map.of(FieldValueArguments.VALUE, text));
	}

	private static Object shownText(ReactControl input) {
		return input.scriptingScalarState().get(FieldState.VALUE__PROP);
	}

	private static List<String> shownValues(ReactControl list) {
		return list.displayedChildren().stream()
			.map(child -> (String) child.scriptingScalarState().get(FieldState.VALUE__PROP)).toList();
	}

	private static void upload(ReactControl input) {
		UploadSupport.handleUpload(input, null, List.of(new TextPart(UploadSupport.FILE_PART, "a.txt", "content")));
	}

	private void assertChosen(ReactDropdownSelectControl input, String option) {
		assertEquals(option, _channel.get());
		assertEquals(List.of(option), _field.getValue());
		List<?> shown = (List<?>) input.scriptingScalarState(ProjectionMode.AGENT).get(DropdownSelectState.VALUE__PROP);
		assertEquals("The one value the client is told: " + shown, 1, shown.size());
		assertEquals(option, ((Map<?, ?>) shown.get(0)).get(DropdownSelectState.Option.LABEL__PROP));
	}

	private void assertShown(ReactFormFieldControl input, Object value) {
		assertEquals("The channel.", value, _channel.get());
		assertEquals("The field.", value, _field.getValue());
		assertEquals("What the client is told.", value, input.scriptingScalarState().get(FieldState.VALUE__PROP));
	}

	private ReactTextInputControl textInput() {
		_field = new AbstractFieldModel(null);
		ChannelFieldBinding.bind(_channel, _field, false, false);
		return new ReactTextInputControl(_window.context, _field);
	}

	private static void enter(ReactFormFieldControl input, Object value) {
		input.executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, value));
	}

	private static void submit(ReactFormFieldControl input, Object value) {
		input.executeCommand(ReactFormFieldControl.SUBMIT_COMMAND, Map.of(FieldValueArguments.VALUE, value));
	}

	private static void finish(ReactFormFieldControl input) {
		input.executeCommand(ReactFormFieldControl.COMMIT_COMMAND, Map.of());
	}

	/** Suite requiring the labels of the dialog and the types of the command arguments. */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestChannelFieldBindingVeto.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE));
	}

}
