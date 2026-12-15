/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.Part;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactBinaryFieldControl;
import com.top_logic.layout.react.control.form.ReactFileChipsControl;
import com.top_logic.layout.react.control.form.RemoveChipArguments;
import com.top_logic.layout.react.control.form.ValueCountLimit;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.Resources;

/**
 * Tests the {@link ReactFileChipsControl}: a field holding several files, one chip per file, to
 * which files are added by upload and from which they are removed chip by chip.
 */
public class TestReactFileChipsControl extends TestCase {

	private static final BinaryData A = file("a.txt", "Hello");

	private static final BinaryData B = file("b.xml", "<b/>");

	/**
	 * Each file is a chip naming the file and stating its size; the files themselves are not part
	 * of the client state.
	 */
	public void testChipPerFile() {
		Chips chips = chips(new AbstractFieldModel(Arrays.asList(A, B)));

		List<Map<String, Object>> state = chips.chips();
		assertEquals(2, state.size());
		assertEquals("a.txt", state.get(0).get(ReactFileChipsControl.CHIP_NAME));
		assertEquals(Long.valueOf(5), state.get(0).get(ReactFileChipsControl.CHIP_SIZE));
		assertEquals(Boolean.TRUE, state.get(0).get(ReactFileChipsControl.CHIP_HAS_DATA));
		assertEquals("b.xml", state.get(1).get(ReactFileChipsControl.CHIP_NAME));
		assertEquals(Long.valueOf(4), state.get(1).get(ReactFileChipsControl.CHIP_SIZE));
		assertNull("The files are not sent to the client", chips.state(FieldState.VALUE__PROP));
	}

	/**
	 * A field holding nothing shows no chip.
	 */
	public void testEmpty() {
		assertEquals(0, chips(new AbstractFieldModel(null)).chips().size());
		assertEquals(0, chips(new AbstractFieldModel(Collections.emptyList())).chips().size());
	}

	/**
	 * Uploaded files are appended to the collection in the order they were sent, after the files
	 * already there.
	 */
	public void testUploadAppends() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A));
		Chips chips = chips(model);

		chips.handleUpload(null, Arrays.asList(part("c.txt", "C"), part("d.txt", "DD")));

		List<?> value = (List<?>) model.getValue();
		assertEquals(3, value.size());
		assertSame(A, value.get(0));
		assertEquals("c.txt", ((BinaryData) value.get(1)).getName());
		assertEquals("d.txt", ((BinaryData) value.get(2)).getName());
		assertEquals(3, chips.chips().size());
		assertEquals("d.txt", chips.chips().get(2).get(ReactFileChipsControl.CHIP_NAME));
	}

	/**
	 * The first upload into an empty field creates the collection.
	 */
	public void testUploadIntoEmptyField() {
		FieldModel model = new AbstractFieldModel(null);
		Chips chips = chips(model);

		chips.handleUpload(null, Arrays.asList(part("c.txt", "C")));

		assertEquals(1, ((List<?>) model.getValue()).size());
		assertEquals(1, chips.chips().size());
	}

	/**
	 * A part other than a file part is no file.
	 */
	public void testUploadIgnoresOtherParts() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A));
		Chips chips = chips(model);

		chips.handleUpload(null, Arrays.asList(new TextPart("other", "x.txt", "X")));

		assertEquals(Arrays.asList(A), model.getValue());
	}

	/**
	 * Removing a chip removes exactly its file; the remaining chips keep their keys.
	 */
	public void testRemoveChip() {
		BinaryData c = file("c.txt", "C");
		FieldModel model = new AbstractFieldModel(Arrays.asList(A, B, c));
		Chips chips = chips(model);
		String keyA = chips.key(0);
		String keyC = chips.key(2);

		chips.remove(chips.key(1));

		assertEquals(Arrays.asList(A, c), model.getValue());
		assertEquals(2, chips.chips().size());
		assertEquals("A remaining file keeps its chip", keyA, chips.key(0));
		assertEquals("A remaining file keeps its chip", keyC, chips.key(1));
	}

	/**
	 * Of two chips showing the same file, removing one keeps the other.
	 */
	public void testRemoveOneOfTwoEqualFiles() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A, A));
		Chips chips = chips(model);
		assertFalse("Each occurrence is a chip of its own", chips.key(0).equals(chips.key(1)));

		chips.remove(chips.key(1));

		assertEquals(Arrays.asList(A), model.getValue());
	}

	/**
	 * A key of no chip removes nothing.
	 */
	public void testRemoveUnknownChip() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A));
		Chips chips = chips(model);

		chips.remove("unknown");

		assertEquals(Arrays.asList(A), model.getValue());
	}

	/**
	 * A file is downloaded by the key of its chip.
	 */
	public void testDownload() {
		Chips chips = chips(new AbstractFieldModel(Arrays.asList(A, B)));

		assertSame(B, chips.getDownloadData(chips.key(1)));
		assertNull(chips.getDownloadData("unknown"));
	}

	/**
	 * A value changed from elsewhere is shown at once; a file still there keeps its chip.
	 */
	public void testModelChange() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A));
		Chips chips = chips(model);
		String keyA = chips.key(0);

		model.setValue(Arrays.asList(B, A));

		assertEquals(2, chips.chips().size());
		assertEquals("b.xml", chips.chips().get(0).get(ReactFileChipsControl.CHIP_NAME));
		assertEquals(keyA, chips.key(1));
	}

	/**
	 * A field that is not editable takes neither uploads nor removals.
	 */
	public void testNotEditable() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList(A));
		model.setEditable(false);
		Chips chips = chips(model);
		assertEquals(Boolean.FALSE, chips.state(FieldState.EDITABLE__PROP));

		chips.handleUpload(null, Arrays.asList(part("c.txt", "C")));
		chips.remove(chips.key(0));

		assertEquals(Arrays.asList(A), model.getValue());
	}

	/**
	 * The editability of the model is that of the chips.
	 */
	public void testEditabilityFollowsModel() {
		AbstractFieldModel model = new AbstractFieldModel(Arrays.asList(A));
		Chips chips = chips(model);
		assertEquals(Boolean.TRUE, chips.state(FieldState.EDITABLE__PROP));

		model.setEditable(false);

		assertEquals(Boolean.FALSE, chips.state(FieldState.EDITABLE__PROP));
	}

	/**
	 * The chips learn that they are displayed in little room, and keep the flag out of the headless
	 * projection, being presentation only.
	 */
	public void testCompact() {
		Chips chips = chips(new AbstractFieldModel(Arrays.asList(A)));
		assertFalse("A field has its room by default", chips.isCompact());

		chips.setCompact(true);

		assertTrue(chips.isCompact());
		assertEquals(Boolean.TRUE, chips.state(FieldState.COMPACT__PROP));
		assertFalse(chips.scriptingScalarState().containsKey(FieldState.COMPACT__PROP));
	}

	/**
	 * The accepted file types reach the file picker in the form of the HTML accept attribute: a
	 * file pattern becomes a file extension.
	 */
	public void testAcceptedTypes() {
		Chips chips = chips(new AbstractFieldModel(null));
		assertNull("Every file is offered by default", chips.state(UploadSupport.ACCEPT));

		chips.setAcceptedTypes("*.xml");
		assertEquals(".xml", chips.state(UploadSupport.ACCEPT));

		chips.setAcceptedTypes("image/*");
		assertEquals("image/*", chips.state(UploadSupport.ACCEPT));

		chips.setAcceptedTypes(null);
		assertNull(chips.state(UploadSupport.ACCEPT));
	}

	/**
	 * The single binary field takes the accepted file types in the same form.
	 */
	public void testBinaryFieldAcceptedTypes() {
		Binary binary = new Binary(context(), new AbstractFieldModel(null));
		assertNull("Every file is offered by default", binary.state(UploadSupport.ACCEPT));

		binary.setAcceptedTypes("*.pdf, *.docx");

		assertEquals(".pdf,.docx", binary.state(UploadSupport.ACCEPT));
	}

	/**
	 * The conversion of accepted file types to the HTML accept attribute.
	 */
	public void testAcceptAttribute() {
		assertNull(UploadSupport.acceptAttribute(null));
		assertNull(UploadSupport.acceptAttribute(""));
		assertNull("Every file is accepted", UploadSupport.acceptAttribute("*.*"));
		assertNull("Every file is accepted", UploadSupport.acceptAttribute("*/*"));
		assertNull("Every file is accepted", UploadSupport.acceptAttribute("*"));
		assertNull("Every file is accepted", UploadSupport.acceptAttribute("text/csv, *"));
		assertEquals(".xml", UploadSupport.acceptAttribute("*.xml"));
		assertEquals(".xml,.json", UploadSupport.acceptAttribute(" *.xml , *.json "));
		assertEquals("image/jpeg", UploadSupport.acceptAttribute("image/jpeg"));
		assertEquals("image/*,.xml", UploadSupport.acceptAttribute("*.xml,image/*"));
	}

	/**
	 * The client learns the server's upload limit, so that it refuses a larger selection before
	 * transmitting it.
	 */
	public void testMaxUploadSize() {
		Chips chips = chips(new AbstractFieldModel(null));

		assertEquals(Long.valueOf(UploadSupport.maxUploadSize()), chips.state(UploadSupport.MAX_UPLOAD_SIZE));
		assertEquals(UploadSupport.maxUploadSize(), chips.maxUploadSize());
	}

	/**
	 * A limit of the field below the application-wide one is what the control accepts and what the
	 * client learns.
	 */
	public void testFieldLimitBelowTheGlobalLimit() {
		long global = UploadSupport.maxUploadSize();
		long limit = global / 2;
		Chips chips = chips(new AbstractFieldModel(null));

		chips.setMaxUploadSize(limit);

		assertEquals(Long.valueOf(limit), chips.state(UploadSupport.MAX_UPLOAD_SIZE));
		assertEquals(limit, chips.maxUploadSize());
	}

	/**
	 * A limit of the field above the application-wide one is capped by it.
	 */
	public void testFieldLimitAboveTheGlobalLimit() {
		long global = UploadSupport.maxUploadSize();
		Chips chips = chips(new AbstractFieldModel(null));

		chips.setMaxUploadSize(global * 2);

		assertEquals(Long.valueOf(global), chips.state(UploadSupport.MAX_UPLOAD_SIZE));
		assertEquals(global, chips.maxUploadSize());
	}

	/**
	 * A field without a limit of its own accepts files up to the application-wide limit.
	 */
	public void testNoFieldLimit() {
		long global = UploadSupport.maxUploadSize();
		Chips chips = chips(new AbstractFieldModel(null));
		chips.setMaxUploadSize(global / 2);

		chips.setMaxUploadSize(0);

		assertEquals(Long.valueOf(global), chips.state(UploadSupport.MAX_UPLOAD_SIZE));
		assertEquals(global, chips.maxUploadSize());
	}

	/**
	 * The chips provider takes the limit from the description of the field.
	 */
	public void testProviderTakesTheLimitOfTheFieldSpec() {
		long limit = UploadSupport.maxUploadSize() / 4;
		FieldSpec spec = FieldSpec.of(BinaryData.class, "files").setMultiple(true).setMaxUploadSize(limit);

		ReactControl control =
			FieldControlRegistry.FILE_CHIPS.createControl(context(), spec, new AbstractFieldModel(null));

		assertTrue(control instanceof ReactFileChipsControl);
		assertEquals(limit, ((ReactFileChipsControl) control).maxUploadSize());
	}

	/**
	 * The single binary field publishes its limit under the key every upload control uses.
	 */
	public void testBinaryFieldLimit() {
		long limit = UploadSupport.maxUploadSize() / 2;
		Binary binary = new Binary(context(), new AbstractFieldModel(null));
		assertEquals(Long.valueOf(UploadSupport.maxUploadSize()), binary.state(UploadSupport.MAX_UPLOAD_SIZE));

		binary.setMaxUploadSize(limit);

		assertEquals(Long.valueOf(limit), binary.state(UploadSupport.MAX_UPLOAD_SIZE));
		assertEquals(limit, binary.maxUploadSize());
	}

	/**
	 * A failed upload reports that it failed and leaves the files unchanged; the next successful
	 * upload clears the message.
	 */
	public void testUploadError() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A));
		Chips chips = chips(model);
		assertNull("No error before an upload", chips.state(UploadSupport.ERROR));

		chips.handleUpload(null, Arrays.asList(part("c.txt", "C"), failingPart("broken.txt")));

		assertEquals(Resources.getInstance().getString(I18NConstants.FILE_UPLOAD_FAILED),
			chips.state(UploadSupport.ERROR));
		assertEquals("A failed upload adds no file", Arrays.asList(A), model.getValue());
		assertEquals(1, chips.chips().size());

		chips.handleUpload(null, Arrays.asList(part("d.txt", "D")));

		assertNull("A successful upload clears the error", chips.state(UploadSupport.ERROR));
		assertEquals(2, ((List<?>) model.getValue()).size());
	}

	/**
	 * A field stating a maximum number of files publishes it; an upload of more files than there is
	 * room for is refused as a whole with a message naming the maximum, the number of files and the
	 * room left, and an upload that fits is taken and clears the message.
	 */
	public void testUploadBeyondMaximum() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A));
		Chips chips = chips(model);
		assertEquals("No maximum by default", Integer.valueOf(0), chips.state(ValueCountLimit.MAX_COUNT));
		chips.setMaxCount(3);
		assertEquals(Integer.valueOf(3), chips.state(ValueCountLimit.MAX_COUNT));

		chips.handleUpload(null, Arrays.asList(part("c.txt", "C"), part("d.txt", "D"), part("e.txt", "E")));

		assertEquals(Resources.getInstance()
			.getString(I18NConstants.ERROR_TOO_MANY_VALUES_ADDED__MAX_SELECTED_ROOM.fill(3, 3, 2)),
			chips.state(UploadSupport.ERROR));
		assertEquals("Nothing of a refused upload is added", Arrays.asList(A), model.getValue());

		chips.handleUpload(null, Arrays.asList(part("c.txt", "C"), part("d.txt", "D")));

		assertNull(chips.state(UploadSupport.ERROR));
		assertEquals(3, ((List<?>) model.getValue()).size());
	}

	/**
	 * The chips provider takes the maximum number of files from the description of the field.
	 */
	public void testProviderTakesTheMaxCountOfTheFieldSpec() {
		FieldSpec spec = FieldSpec.of(BinaryData.class, "files").setMultiple(true).setMaxCount(2);

		ReactControl control =
			FieldControlRegistry.FILE_CHIPS.createControl(context(), spec, new AbstractFieldModel(null));

		assertEquals(Integer.valueOf(2), control.scriptingScalarState().get(ValueCountLimit.MAX_COUNT));
	}

	private static BinaryData file(String name, String content) {
		return BinaryDataFactory.createBinaryData(content.getBytes(StandardCharsets.UTF_8), "text/plain", name);
	}

	/**
	 * A {@value UploadSupport#FILE_PART} part of a multipart upload holding the given text.
	 */
	static Part part(String fileName, String content) {
		return new TextPart(UploadSupport.FILE_PART, fileName, content);
	}

	private static final String BROKEN_MESSAGE = "Connection reset.";

	/**
	 * A {@value UploadSupport#FILE_PART} part whose content cannot be read.
	 */
	private static Part failingPart(String fileName) {
		return new TextPart(UploadSupport.FILE_PART, fileName, "") {
			@Override
			public InputStream getInputStream() throws IOException {
				throw new IOException(BROKEN_MESSAGE);
			}
		};
	}

	private static Chips chips(FieldModel model) {
		return new Chips(context(), model);
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * A {@link ReactFileChipsControl} exposing its server-side state, and the gestures of its
	 * client, for assertions.
	 */
	private static final class Chips extends ReactFileChipsControl {

		Chips(ReactContext context, FieldModel model) {
			super(context, model);
		}

		/** The chips, in file order. */
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> chips() {
			return (List<Map<String, Object>>) getState(CHIPS);
		}

		/** The key of the chip at the given position. */
		String key(int index) {
			return (String) chips().get(index).get(CHIP_KEY);
		}

		/** The value of the given state property. */
		Object state(String key) {
			return getState(key);
		}

		/** Removes the file of the chip with the given key, as the client's remove button does. */
		void remove(String key) {
			executeClientCommand(CMD_REMOVE_CHIP, Map.of(RemoveChipArguments.KEY, key));
		}
	}

	/**
	 * A {@link ReactBinaryFieldControl} exposing its server-side state for assertions.
	 */
	private static final class Binary extends ReactBinaryFieldControl {

		Binary(ReactContext context, FieldModel model) {
			super(context, model);
		}

		/** The value of the given state property. */
		Object state(String key) {
			return getState(key);
		}
	}

	/**
	 * The test suite, started with the resource bundles a field's messages need.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactFileChipsControl.class, ResourcesModule.Module.INSTANCE));
	}
}
