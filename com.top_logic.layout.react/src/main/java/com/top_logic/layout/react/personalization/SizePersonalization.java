/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.personalization;

import java.util.List;

/**
 * The size a user gave a resizable surface (a window, a docked panel) by dragging its edges,
 * remembered per user under a personalization key.
 *
 * <p>
 * The size is kept in a {@link PersonalValueStore}, by default the
 * {@link PersonalValueStore#PERSONAL_CONFIGURATION personal configuration} of the current user, as
 * the JSON list {@code [width, height]} of pixel values under the key. Without a key, or without a
 * current user, nothing is remembered, and the surface takes its configured size.
 * </p>
 */
public class SizePersonalization {

	/**
	 * A size in pixels.
	 *
	 * @param width
	 *        The width in pixels.
	 * @param height
	 *        The height in pixels.
	 */
	public record Size(int width, int height) {
		// Pure value.
	}

	private final String _key;

	private final PersonalValueStore _store;

	/**
	 * Creates a {@link SizePersonalization} stored in the
	 * {@link PersonalValueStore#PERSONAL_CONFIGURATION}.
	 *
	 * @see #SizePersonalization(String, PersonalValueStore)
	 */
	public SizePersonalization(String key) {
		this(key, PersonalValueStore.PERSONAL_CONFIGURATION);
	}

	/**
	 * Creates a {@link SizePersonalization}.
	 *
	 * @param key
	 *        The personalization key the size is stored under; {@code null} for a surface whose
	 *        size is not remembered.
	 * @param store
	 *        Where the size is kept.
	 */
	public SizePersonalization(String key, PersonalValueStore store) {
		_key = key;
		_store = store;
	}

	/**
	 * The remembered size, or {@code null} if there is none.
	 */
	public Size load() {
		if (_key == null) {
			return null;
		}
		Object value = _store.load(_key);
		if (!(value instanceof List<?> list) || list.size() != 2
			|| !(list.get(0) instanceof Number width) || !(list.get(1) instanceof Number height)) {
			return null;
		}
		if (width.intValue() <= 0 || height.intValue() <= 0) {
			return null;
		}
		return new Size(width.intValue(), height.intValue());
	}

	/**
	 * Remembers the size the user gave the surface.
	 *
	 * <p>
	 * A dimension given as {@code null} keeps its remembered value. Nothing is remembered as long as
	 * one of the dimensions has no value at all.
	 * </p>
	 *
	 * @param width
	 *        The width in pixels, {@code null} if it did not change.
	 * @param height
	 *        The height in pixels, {@code null} if it did not change.
	 */
	public void save(Integer width, Integer height) {
		if (_key == null || (width == null && height == null)) {
			return;
		}
		Size stored = load();
		int newWidth = width != null ? width.intValue() : stored != null ? stored.width() : -1;
		int newHeight = height != null ? height.intValue() : stored != null ? stored.height() : -1;
		if (newWidth > 0 && newHeight > 0) {
			_store.save(_key, List.of(newWidth, newHeight));
		}
	}

	/**
	 * Forgets the remembered size, so that the surface takes its configured size again.
	 */
	public void forget() {
		if (_key == null) {
			return;
		}
		_store.save(_key, null);
	}

}
