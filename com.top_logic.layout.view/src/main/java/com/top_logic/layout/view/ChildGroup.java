/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.Arrays;
import java.util.List;

/**
 * A group of content a {@link UIElement} holds according to its configuration.
 *
 * <p>
 * A container reports its content as groups through {@link UIElement#getChildGroups()}. A container
 * that addresses parts of its content by a key of its own (a sidebar item id, a tab id, the
 * selector or detail side of a master-detail element) reports each part under that key; a container
 * that displays all of its content at once reports it under {@link #NO_KEY}.
 * </p>
 *
 * <p>
 * Revealing a keyed group either replaces the content the container showed before (a tab of a tab
 * bar, an item of a sidebar, the frame of a tile stack) or shows the group on top of what is
 * displayed, without replacing anything (the content of a popover). The latter is an
 * {@link #overlay() overlay}. Navigation prefers a place reached through overlays alone, because
 * displaying something there leaves the page the user is on as it is.
 * </p>
 *
 * <p>
 * The content is either a list of nested {@link UIElement}s ({@link Elements}) or the reference to
 * another view file ({@link EmbeddedView}). A reference is reported as {@link ViewRef} only: whoever
 * traverses the element tree decides how a view file is resolved.
 * </p>
 */
public sealed interface ChildGroup {

	/** The key of a group whose content is not separately addressable within its container. */
	String NO_KEY = "";

	/**
	 * The key under which the container addresses this group, or {@link #NO_KEY}.
	 */
	String key();

	/**
	 * Whether revealing this group shows it on top of what its container displays, instead of
	 * replacing the content displayed before.
	 *
	 * <p>
	 * A group under {@link #NO_KEY} is displayed with its container and is never revealed, so it is
	 * no overlay.
	 * </p>
	 */
	boolean overlay();

	/**
	 * A group of nested elements.
	 *
	 * @param key
	 *        See {@link ChildGroup#key()}.
	 * @param children
	 *        The nested elements, in configuration order.
	 * @param overlay
	 *        See {@link ChildGroup#overlay()}.
	 */
	record Elements(String key, List<UIElement> children, boolean overlay) implements ChildGroup {
		// Pure data.
	}

	/**
	 * A group whose content is the referenced view file.
	 *
	 * @param key
	 *        See {@link ChildGroup#key()}.
	 * @param view
	 *        The referenced view file, as written in the configuration.
	 * @param overlay
	 *        See {@link ChildGroup#overlay()}.
	 */
	record EmbeddedView(String key, ViewRef view, boolean overlay) implements ChildGroup {
		// Pure data.
	}

	/**
	 * A group of nested elements displayed as part of their container.
	 *
	 * @param children
	 *        The nested elements, in configuration order.
	 * @return The group.
	 */
	static ChildGroup elements(List<UIElement> children) {
		return new Elements(NO_KEY, children, false);
	}

	/**
	 * A group of nested elements displayed as part of their container.
	 *
	 * @param children
	 *        The nested elements, in configuration order. A {@code null} entry is dropped, so that a
	 *        container with an optional content element can pass it directly.
	 * @return The group.
	 */
	static ChildGroup elements(UIElement... children) {
		return elements(Arrays.stream(children).filter(child -> child != null).toList());
	}

	/**
	 * A group of nested elements the container addresses by the given key, replacing what it
	 * displayed before when the group is revealed.
	 *
	 * @param key
	 *        See {@link ChildGroup#key()}.
	 * @param children
	 *        The nested elements, in configuration order.
	 * @return The group.
	 */
	static ChildGroup keyed(String key, List<UIElement> children) {
		return new Elements(key, children, false);
	}

	/**
	 * A reference to another view file, displayed as part of its container.
	 *
	 * @param view
	 *        See {@link EmbeddedView#view()}.
	 * @return The group.
	 */
	static ChildGroup view(ViewRef view) {
		return new EmbeddedView(NO_KEY, view, false);
	}

	/**
	 * A reference to another view file the container addresses by the given key, replacing what it
	 * displayed before when the group is revealed.
	 *
	 * @param key
	 *        See {@link ChildGroup#key()}.
	 * @param view
	 *        See {@link EmbeddedView#view()}.
	 * @return The group.
	 */
	static ChildGroup view(String key, ViewRef view) {
		return new EmbeddedView(key, view, false);
	}

	/**
	 * A group of nested elements the container addresses by the given key and shows on top of what
	 * is displayed when the group is revealed, see {@link ChildGroup#overlay()}.
	 *
	 * @param key
	 *        See {@link ChildGroup#key()}.
	 * @param children
	 *        The nested elements, in configuration order.
	 * @return The group.
	 */
	static ChildGroup overlay(String key, List<UIElement> children) {
		return new Elements(key, children, true);
	}

	/**
	 * A reference to another view file the container addresses by the given key and shows on top of
	 * what is displayed when the group is revealed, see {@link ChildGroup#overlay()}.
	 *
	 * @param key
	 *        See {@link ChildGroup#key()}.
	 * @param view
	 *        See {@link EmbeddedView#view()}.
	 * @return The group.
	 */
	static ChildGroup overlay(String key, ViewRef view) {
		return new EmbeddedView(key, view, true);
	}
}
