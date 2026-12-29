/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Tests editing attributes holding files in a form: a file with equal content and another name is
 * another value.
 */
public class TestFileFields extends AbstractModelAccessTest {

	private static final String CONTRACT = "contract";

	private static final String PHOTOS = "photos";

	@Override
	protected Person initialUser() {
		return _responsible;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		store(CONTRACT, file("one.txt"));
	}

	/** A renamed file is a change of the form, which the save stores. */
	public void testSaveRenamedFile() {
		FormControl form = newForm();
		assertTrue(form.enterEditMode());
		AttributeFieldModel field = field(form.getOverlay(), CONTRACT, form);

		field.setValue(file("one.txt"));
		assertFalse(field.isDirty());
		assertFalse(form.getOverlay().isDirty());

		field.setValue(file("renamed.txt"));
		assertTrue(field.isDirty());
		assertTrue(form.getOverlay().isDirty());
		assertEquals("renamed.txt", name(field.getValue()));

		form.executeSave();
		assertFalse(form.isEditMode());
		assertEquals("renamed.txt", name(_project.tValueByName(CONTRACT)));
	}

	/** Giving a file its former name back leaves nothing to store. */
	public void testRenameTakenBack() {
		TLObjectOverlay overlay = new TLObjectOverlay(_project);
		AttributeFieldModel field = field(overlay, CONTRACT, null);

		field.setValue(file("renamed.txt"));
		field.setValue(file("one.txt"));

		assertFalse(field.isDirty());
		assertFalse(overlay.isDirty());
	}

	/** An unchanged field shows the name of a file that was stored meanwhile. */
	public void testFollowStoredName() {
		for (boolean follow : new boolean[] { true, false }) {
			store(CONTRACT, file("one.txt"));
			AttributeFieldModel field = field(_project, CONTRACT, null);
			List<String> shown = record(field);

			store(CONTRACT, file("stored.txt"));
			update(field, follow);
			assertEquals(List.of("stored.txt"), shown);

			update(field, follow);
			assertEquals("No further change.", List.of("stored.txt"), shown);
		}
	}

	private static void update(AttributeFieldModel field, boolean follow) {
		if (follow) {
			field.followObject();
		} else {
			field.refreshFromObject();
		}
	}

	/** A computed value is taken over, if it is a file with another name. */
	public void testTakeComputedName() {
		AttributeFieldModel field = field(_project, CONTRACT, null);
		List<String> shown = record(field);

		field.takeComputedValue(file("one.txt"));
		assertEquals(List.of(), shown);

		field.takeComputedValue(file("computed.txt"));
		assertEquals(List.of("computed.txt"), shown);
	}

	/** Files with equal content and another name in an unordered attribute are all stored. */
	public void testSaveUnorderedFiles() {
		store(PHOTOS, List.of(file("one.txt"), file("two.txt")));
		TLObjectOverlay overlay = new TLObjectOverlay(_project);

		List<Object> photos = new ArrayList<>((Collection<?>) overlay.tValueByName(PHOTOS));
		overlay.tUpdateByName(PHOTOS, List.of(photos.get(1), photos.get(0)));
		assertFalse("The order does not count.", overlay.isDirty());

		overlay.tUpdateByName(PHOTOS, List.of(photos.get(0), file("three.txt")));
		assertTrue("One of the files has another name.", overlay.isDirty());

		overlay.tUpdateByName(PHOTOS, storedPhotos());
		try (Transaction tx = kb().beginTransaction()) {
			BufferSave.save(overlay);
			tx.commit();
		}
		assertEquals(Set.of("one.txt", "two.txt", "three.txt"), names(_project.tValueByName(PHOTOS)));
	}

	/** A set of files as another object holds it. */
	private Object storedPhotos() {
		try (Transaction tx = kb().beginTransaction()) {
			_otherProject.tUpdateByName(PHOTOS, List.of(file("one.txt"), file("two.txt"), file("three.txt")));
			tx.commit();
		}
		Object result = _otherProject.tValueByName(PHOTOS);
		assertInstanceof(result, Set.class);
		return result;
	}

	private void store(String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction()) {
			_project.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	private static AttributeFieldModel field(TLObject object, String attribute, FormControl form) {
		TLStructuredTypePart part = part(PROJECT, attribute);
		return new AttributeFieldModel(object, part, form);
	}

	/** The names of the files the given field announces. */
	private static List<String> record(FieldModel field) {
		List<String> result = new ArrayList<>();
		field.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				result.add(name(newValue));
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Not recorded.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Not recorded.
			}
		});
		return result;
	}

	private static String name(Object file) {
		return ((BinaryData) file).getName();
	}

	private static Set<String> names(Object files) {
		Set<String> result = new HashSet<>();
		for (Object file : (Collection<?>) files) {
			result.add(name(file));
		}
		return result;
	}

	private static BinaryData file(String name) {
		return BinaryDataFactory.createBinaryData(new byte[] { 1, 2, 3 }, "text/plain", name);
	}

	private FormControl newForm() {
		return new FormControl(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")), _project,
			"no model", NoTokenHandling.INSTANCE);
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suite(TestFileFields.class);
	}

}
