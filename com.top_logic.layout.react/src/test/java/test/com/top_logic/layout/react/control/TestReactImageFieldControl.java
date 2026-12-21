/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
import com.top_logic.layout.react.control.ReactCommands;
import com.top_logic.layout.react.control.form.ImageValues;
import com.top_logic.layout.react.control.form.MoveElementArguments;
import com.top_logic.layout.react.control.form.ReactImageFieldControl;
import com.top_logic.layout.react.control.form.RemoveChipArguments;
import com.top_logic.layout.react.control.form.ValueCountLimit;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.Resources;

/**
 * Tests the {@link ReactImageFieldControl}: where uploaded images go, and what the control tells
 * its client about the size of its stage and the room it takes in a form.
 */
public class TestReactImageFieldControl extends TestCase {

	private static final BinaryData A = image("a.png");

	private static final BinaryData B = image("b.png");

	private static final BinaryData C = image("c.png");

	/**
	 * Files uploaded after the image of a tile are inserted right after it, in the order they were
	 * sent.
	 */
	public void testUploadInsertsAfterNamedImage() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A, B, C));
		Images images = images(model, true);

		images.handleUpload(null, Arrays.asList(
			TestReactFileChipsControl.part("x.png", "X"),
			TestReactFileChipsControl.part("y.png", "Y"),
			after(images.key(0))));

		assertEquals(List.of("a.png", "x.png", "y.png", "b.png", "c.png"), names(model));
	}

	/**
	 * Files uploaded after the last image are appended.
	 */
	public void testUploadAfterLastImageAppends() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A, B));
		Images images = images(model, true);

		images.handleUpload(null, Arrays.asList(TestReactFileChipsControl.part("x.png", "X"), after(images.key(1))));

		assertEquals(List.of("a.png", "b.png", "x.png"), names(model));
	}

	/**
	 * Files uploaded without naming an image, or after an image no longer shown, are appended.
	 */
	public void testUploadWithoutShownImageAppends() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A, B));
		Images images = images(model, true);

		images.handleUpload(null, Arrays.asList(TestReactFileChipsControl.part("x.png", "X")));
		images.handleUpload(null, Arrays.asList(TestReactFileChipsControl.part("y.png", "Y"), after("gone")));

		assertEquals(List.of("a.png", "b.png", "x.png", "y.png"), names(model));
	}

	/**
	 * A file uploaded for the image of a tile replaces that image, at its position.
	 */
	public void testUploadReplacesNamedImage() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A, B, C));
		Images images = images(model, true);

		images.handleUpload(null, Arrays.asList(TestReactFileChipsControl.part("x.png", "X"),
			new TextPart(ReactImageFieldControl.REPLACE_PART, ReactImageFieldControl.REPLACE_PART, images.key(1))));

		assertEquals(List.of("a.png", "x.png", "c.png"), names(model));
	}

	/**
	 * A field holding a single image takes the first uploaded file as its image, wherever the
	 * client puts it.
	 */
	public void testSingleImageIsReplaced() {
		FieldModel model = new AbstractFieldModel(A);
		Images images = images(model, false);

		images.handleUpload(null, Arrays.asList(TestReactFileChipsControl.part("x.png", "X"), after(images.key(0))));

		assertEquals("x.png", ((BinaryData) model.getValue()).getName());
	}

	/**
	 * Reading the value again answers new but equal files; they keep the keys of their tiles, so the
	 * client neither loads them again nor asks for a key that is gone. Two equal images are still
	 * two tiles.
	 */
	public void testEqualValuesKeepTheirKeys() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A, B, image("a.png")));
		Images images = images(model, true);
		List<String> keys = List.of(images.key(0), images.key(1), images.key(2));
		assertEquals("Equal images are separate tiles.", 3, Set.copyOf(keys).size());

		model.setValue(Arrays.asList(image("a.png"), image("b.png"), image("a.png")));

		assertEquals(keys, List.of(images.key(0), images.key(1), images.key(2)));
	}

	/**
	 * A field stating a maximum number of images publishes it; an upload adding more images than
	 * there is room for is refused as a whole with a message naming the maximum, the number of
	 * images and the room left, while replacing an image at the maximum is taken.
	 */
	public void testUploadBeyondMaximum() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A, B));
		Images images = images(model, true);
		assertEquals("No maximum by default", Integer.valueOf(0), images.state(ValueCountLimit.MAX_COUNT));
		images.setMaxCount(3);
		assertEquals(Integer.valueOf(3), images.state(ValueCountLimit.MAX_COUNT));

		images.handleUpload(null, Arrays.asList(
			TestReactFileChipsControl.part("x.png", "X"),
			TestReactFileChipsControl.part("y.png", "Y"),
			after(images.key(0))));

		assertEquals(Resources.getInstance()
			.getString(I18NConstants.ERROR_TOO_MANY_VALUES_ADDED__MAX_SELECTED_ROOM.fill(3, 2, 1)),
			images.state(UploadSupport.ERROR));
		assertEquals("Nothing of a refused upload is added", List.of("a.png", "b.png"), names(model));

		images.handleUpload(null, Arrays.asList(TestReactFileChipsControl.part("x.png", "X"), after(images.key(1))));
		assertNull(images.state(UploadSupport.ERROR));
		assertEquals(List.of("a.png", "b.png", "x.png"), names(model));

		images.handleUpload(null, Arrays.asList(TestReactFileChipsControl.part("y.png", "Y"),
			new TextPart(ReactImageFieldControl.REPLACE_PART, ReactImageFieldControl.REPLACE_PART, images.key(0))));
		assertNull(images.state(UploadSupport.ERROR));
		assertEquals("An image is replaced at the maximum", List.of("y.png", "b.png", "x.png"), names(model));
	}

	/**
	 * The dimensions given to the control are the size of its stage; without them the client takes
	 * the width of the field and the height of the theme.
	 */
	public void testDimensions() {
		Images images = images(new AbstractFieldModel(null), false);
		assertNull(images.state(ReactImageFieldControl.WIDTH));
		assertNull(images.state(ReactImageFieldControl.HEIGHT));

		images.setDimensions("50%", "300px");

		assertEquals("50%", images.state(ReactImageFieldControl.WIDTH));
		assertEquals("300px", images.state(ReactImageFieldControl.HEIGHT));
	}

	/**
	 * An image is shown as wide as the form.
	 */
	public void testPrefersWholeLine() {
		assertTrue(images(new AbstractFieldModel(null), true).prefersWholeLine());
	}

	/**
	 * A move naming an image by the key of its tile reaches this image wherever it stands by then,
	 * and no other one once the image is gone. Equal images keep their own keys.
	 */
	public void testMoveNamedImage() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A, B, C, image("a.png")));
		Images images = images(model, true);
		String a1 = images.key(0);
		String b = images.key(1);
		String c = images.key(2);
		String a2 = images.key(3);

		images.remove(b);
		images.move(c, 0);
		assertEquals(List.of("c.png", "a.png", "a.png"), names(model));

		images.move(b, 0);
		assertEquals("An image that is gone names no other one", List.of("c.png", "a.png", "a.png"), names(model));

		images.move(a1, 0);
		assertEquals(List.of("a.png", "c.png", "a.png"), names(model));
		assertEquals(List.of(a1, c, a2), List.of(images.key(0), images.key(1), images.key(2)));

		images.remove(a1);
		images.remove(a2);
		assertEquals(List.of("c.png"), names(model));
	}

	/**
	 * A recorded step names the moved image by its position, and is carried out by it.
	 */
	public void testRecordedByPosition() {
		FieldModel model = new AbstractFieldModel(Arrays.asList(A, B, C));
		Images images = images(model, true);

		MoveElementArguments move = (MoveElementArguments) images.recordCommand(ReactImageFieldControl.CMD_MOVE_IMAGE,
			Map.of(MoveElementArguments.KEY, images.key(2), MoveElementArguments.TARGET_INDEX, Integer.valueOf(0)))
			.command();
		assertNull(move.getKey());
		assertEquals(2, move.getIndex());

		images.executeClientCommand(ReactImageFieldControl.CMD_MOVE_IMAGE, ReactCommands.arguments(move));
		assertEquals(List.of("c.png", "a.png", "b.png"), names(model));
	}

	private static TextPart after(String key) {
		return new TextPart(ReactImageFieldControl.AFTER_PART, ReactImageFieldControl.AFTER_PART, key);
	}

	private static List<String> names(FieldModel model) {
		return ((List<?>) model.getValue()).stream().map(value -> ((BinaryData) value).getName()).toList();
	}

	private static BinaryData image(String name) {
		return BinaryDataFactory.createBinaryData(name.getBytes(StandardCharsets.UTF_8), "image/png", name);
	}

	private static Images images(FieldModel model, boolean multiple) {
		return new Images(context(), model, multiple);
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * A {@link ReactImageFieldControl} of image files exposing its server-side state for
	 * assertions.
	 */
	private static final class Images extends ReactImageFieldControl {

		Images(ReactContext context, FieldModel model, boolean multiple) {
			super(context, model, ImageValues.FILES, multiple, true);
		}

		/** The key of the tile at the given position. */
		@SuppressWarnings("unchecked")
		String key(int index) {
			return (String) ((List<Map<String, Object>>) getState(IMAGES)).get(index).get(IMAGE_KEY);
		}

		/** Removes the image of the tile with the given key, as the client does. */
		void remove(String key) {
			executeClientCommand(CMD_REMOVE_IMAGE, Map.of(RemoveChipArguments.KEY, key));
		}

		/** Moves the image of the tile with the given key to the given position, as the client does. */
		void move(String key, int targetIndex) {
			executeClientCommand(CMD_MOVE_IMAGE, Map.of(MoveElementArguments.KEY, key,
				MoveElementArguments.TARGET_INDEX, Integer.valueOf(targetIndex)));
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
			ServiceTestSetup.createSetup(TestReactImageFieldControl.class, ResourcesModule.Module.INSTANCE));
	}
}
