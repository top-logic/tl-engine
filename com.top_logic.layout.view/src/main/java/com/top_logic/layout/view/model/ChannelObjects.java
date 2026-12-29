/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * How the keys of the elements of a selector are represented on the {@link ViewChannel}s it
 * publishes them on: the channel of its selection and the one of its
 * {@link DisplayedRowsBinding displayed rows}.
 *
 * <p>
 * A selector knows its elements by their keys: the row keys of a table, the business objects of the
 * nodes of a tree. By default, a key stands for itself on the channel. A selector whose keys are
 * known to itself only - a table keying its rows by the buffers it edits them in - publishes the
 * objects the application works with instead.
 * </p>
 *
 * <p>
 * An element may have no representation on the channel, see {@link #toChannel(Object)}: it can be
 * selected in the selector, but the channel does not name it. A channel value therefore
 * {@link #isDisplayed(Set, Object) matches} a selection that holds such elements in addition to
 * the ones the value names.
 * </p>
 *
 * @see SelectionChannelBinding
 * @see TreeSelectionBinding
 * @see DisplayedRowsBinding
 */
public interface ChannelObjects {

	/**
	 * Keys stand for themselves on the channel.
	 */
	ChannelObjects IDENTITY = new ChannelObjects() {
		@Override
		public Object toChannel(Object key) {
			return key;
		}

		@Override
		public Object fromChannel(Object channelObject) {
			return channelObject;
		}
	};

	/**
	 * The object written to the channel for the element with the given key.
	 *
	 * @return The object standing for the element, {@code null} if the element has no
	 *         representation on the channel.
	 */
	Object toChannel(Object key);

	/**
	 * The key of the element the given object read from the channel stands for: an object
	 * {@link #toChannel(Object) written} for an element, or one another writer put there.
	 *
	 * @return The key of the element. An object the selector has no element for is returned as it
	 *         is.
	 */
	Object fromChannel(Object channelObject);

	/**
	 * Whether the element with the given key can be selected without the channel naming it.
	 *
	 * @see #toChannel(Object)
	 */
	default boolean isUnpublished(Object key) {
		return key != null && toChannel(key) == null;
	}

	/**
	 * The channel value for the selection of the elements with the given keys: one object as
	 * itself, several as their {@link Set}, none as {@code null}. {@link #isUnpublished(Object)
	 * Unpublished} elements are left out.
	 */
	default Object toValue(Collection<?> keys) {
		Set<Object> result = new LinkedHashSet<>();
		for (Object key : keys) {
			if (!isUnpublished(key)) {
				result.add(toChannel(key));
			}
		}
		return switch (result.size()) {
			case 0 -> null;
			case 1 -> result.iterator().next();
			default -> result;
		};
	}

	/**
	 * The keys of the elements the given channel value names: a single object, a {@link Collection}
	 * of objects, or {@code null} for none.
	 */
	default Set<Object> toKeys(Object value) {
		Set<Object> result = new LinkedHashSet<>();
		if (value instanceof Collection<?> objects) {
			for (Object object : objects) {
				result.add(fromChannel(object));
			}
		} else if (value != null) {
			result.add(fromChannel(value));
		}
		return result;
	}

	/**
	 * Whether the given selection is the one the given channel value names, apart from
	 * {@link #isUnpublished(Object) unpublished} elements.
	 *
	 * <p>
	 * A selection of unpublished elements only is matched by the value {@code null}. The value does
	 * not match a selection holding a published element it does not name.
	 * </p>
	 *
	 * @param selectedKeys
	 *        The keys of the selected elements.
	 * @param value
	 *        The value of the channel.
	 */
	default boolean isDisplayed(Set<?> selectedKeys, Object value) {
		Set<Object> named = toKeys(value);
		if (!selectedKeys.containsAll(named)) {
			return false;
		}
		for (Object key : selectedKeys) {
			if (!named.contains(key) && !isUnpublished(key)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * What a context menu opened on the element with the given key acts on where there is no
	 * selection channel: the object standing for that element alone.
	 */
	default ContextMenuTarget contextMenuTarget(Object key) {
		return ContextMenuTarget.only(toChannel(key));
	}

	/**
	 * What a context menu opened on the element with the given key acts on: the whole selection when
	 * the element is selected, the object standing for that element alone otherwise.
	 *
	 * <p>
	 * The whole selection is the given value as it is, including objects the selector has no element
	 * for.
	 * </p>
	 *
	 * @param key
	 *        The key of the element the menu is opened on.
	 * @param selectedKeys
	 *        The keys of the selected elements.
	 * @param value
	 *        The value of the channel holding the selection.
	 */
	default ContextMenuTarget contextMenuTarget(Object key, Set<?> selectedKeys, Object value) {
		if (selectedKeys.contains(key) && (isUnpublished(key) || toKeys(value).contains(key))) {
			return new ContextMenuTarget(toChannel(key), value);
		}
		return contextMenuTarget(key);
	}

	/**
	 * Whether the given channel value only announces that selected objects were deleted, see
	 * {@link DeletedObjects#dropsDeletedOnly(Collection, Object)}.
	 *
	 * @param selectedKeys
	 *        The keys of the selected elements; {@link #isUnpublished(Object) unpublished} ones do
	 *        not count, since no value names them.
	 * @param value
	 *        The value of the channel.
	 */
	default boolean dropsDeletedOnly(Collection<?> selectedKeys, Object value) {
		Set<Object> published = new LinkedHashSet<>(selectedKeys);
		published.removeIf(this::isUnpublished);
		return DeletedObjects.dropsDeletedOnly(published, toKeys(value));
	}

}
