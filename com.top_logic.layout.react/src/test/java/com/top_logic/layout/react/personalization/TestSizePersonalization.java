/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.personalization;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.layout.react.personalization.SizePersonalization.Size;

/**
 * Tests {@link SizePersonalization} against an in-memory {@link PersonalValueStore}, and against the
 * {@link PersonalValueStore#PERSONAL_CONFIGURATION} of a thread without a user.
 */
public class TestSizePersonalization extends TestCase {

	private static final String KEY = "window.reactDialogSize";

	private final Map<String, Object> _values = new HashMap<>();

	private final PersonalValueStore _store = new PersonalValueStore() {
		@Override
		public Object load(String key) {
			return _values.get(key);
		}

		@Override
		public void save(String key, Object value) {
			if (value == null) {
				_values.remove(key);
			} else {
				_values.put(key, value);
			}
		}
	};

	private SizePersonalization create() {
		return new SizePersonalization(KEY, _store);
	}

	/** Without a stored value there is no remembered size. */
	public void testNothingRemembered() {
		assertNull(create().load());
	}

	/** Both dimensions saved are loaded again, also by an instance created later. */
	public void testSaveAndLoadBothDimensions() {
		create().save(640, 480);

		assertEquals(new Size(640, 480), create().load());
		assertEquals("The stored value keeps the shape [width, height] of sizes remembered before.",
			List.of(640, 480), _values.get(KEY));
	}

	/** Saving one dimension keeps the remembered value of the other one. */
	public void testSaveOneDimensionKeepsTheOther() {
		SizePersonalization size = create();
		size.save(640, 480);

		size.save(800, null);
		assertEquals(new Size(800, 480), size.load());

		size.save(null, 300);
		assertEquals(new Size(800, 300), size.load());
	}

	/** One dimension alone is not remembered while the other one has no value. */
	public void testOneDimensionWithoutRememberedSize() {
		SizePersonalization size = create();
		size.save(800, null);

		assertNull(size.load());
		assertFalse(_values.containsKey(KEY));
	}

	/** Forgetting the size removes the stored value. */
	public void testForget() {
		SizePersonalization size = create();
		size.save(640, 480);

		size.forget();

		assertNull(size.load());
		assertFalse(_values.containsKey(KEY));
	}

	/** A value that is not a size in pixels is no remembered size. */
	public void testCorruptValue() {
		_values.put(KEY, List.of(640));
		assertNull(create().load());

		_values.put(KEY, List.of("640", "480"));
		assertNull(create().load());

		_values.put(KEY, List.of(0, 480));
		assertNull(create().load());
	}

	/** Without a key nothing is remembered. */
	public void testWithoutKey() {
		SizePersonalization size = new SizePersonalization(null, _store);
		size.save(640, 480);

		assertNull(size.load());
		assertTrue(_values.isEmpty());

		size.forget();
	}

	/** Without a user (no session in this thread), nothing is stored, and forgetting does no harm. */
	public void testWithoutUser() {
		SizePersonalization size = new SizePersonalization(KEY);
		size.save(640, 480);

		assertNull(size.load());
		assertNull(new SizePersonalization(KEY).load());

		size.forget();
		assertNull(size.load());
	}

}
