/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import java.util.function.Supplier;

import com.top_logic.layout.react.dirty.DirtyChannel;

/**
 * What a navigation control displays in place of the content of an entry while no entry is open,
 * because the user sees none.
 *
 * <p>
 * The content is created when it is displayed, {@link #dispose() disposed} when an entry is opened,
 * and created anew when it is displayed again.
 * </p>
 */
public final class EmptyContent {

	/** Displays nothing. */
	public static final EmptyContent NONE = new EmptyContent(() -> null, null);

	private final Supplier<ReactControl> _factory;

	private final DirtyChannel _dirtyChannel;

	/** The content displayed, {@code null} while it is not. */
	private ReactControl _content;

	/**
	 * Creates an {@link EmptyContent}.
	 *
	 * @param factory
	 *        Creates the content.
	 * @param dirtyChannel
	 *        The channel holding the unsaved changes made in the content, {@code null} for none. The
	 *        content is not left while there are any, unless the user agrees.
	 */
	public EmptyContent(Supplier<ReactControl> factory, DirtyChannel dirtyChannel) {
		_factory = factory;
		_dirtyChannel = dirtyChannel;
	}

	/**
	 * The content to display, created unless it is displayed already.
	 *
	 * @return {@code null} to display nothing.
	 */
	public ReactControl getOrCreate() {
		if (_content == null) {
			_content = _factory.get();
		}
		return _content;
	}

	/**
	 * Disposes the content, if it was created.
	 */
	public void dispose() {
		ReactControl content = _content;
		if (content != null) {
			_content = null;
			content.cleanupTree();
		}
	}

	/**
	 * The channel holding the unsaved changes made in the content, {@code null} for none.
	 */
	public DirtyChannel getDirtyChannel() {
		return _dirtyChannel;
	}

	/**
	 * Whether the content holds unsaved changes.
	 */
	public boolean hasUnsavedChanges() {
		return _dirtyChannel != null && _dirtyChannel.hasDirtyHandlers();
	}

}
