/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.util.List;

import com.top_logic.basic.config.ConfigUtil;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;

/**
 * A collection of {@link ConfigurationItem}s the {@link ConfigListEditorControl} edits, seen as
 * rows: read them, address them by index, add, remove, reorder and replace them.
 *
 * <p>
 * The point of the interface is that the editor never learns where the rows come from.
 * {@link ConfigCollectionValue} holds a collection-valued property of a surrounding configuration,
 * where the shape (list, array or map) decides how a change is written back. A collection that is a
 * model attribute's value has no surrounding configuration and no property at all - and yet the same
 * editor should render it. Everything that differs between the two lives behind this interface;
 * everything the editor does is the same either way.
 * </p>
 *
 * <p>
 * The mutating methods are what a caller must go through. What {@link #elements()} hands out may or
 * may not be the live collection - only these pair a change with whatever write-back the underlying
 * shape needs.
 * </p>
 */
public interface ConfigCollection {

	/**
	 * The elements currently held, in the order they are rendered.
	 *
	 * <p>
	 * May be the live collection or a detached copy, depending on the implementation - which is
	 * exactly why a caller must not change it directly, see the class comment.
	 * </p>
	 */
	List<ConfigurationItem> elements();

	/** The position of the given element, or {@code -1} if it is not in the collection. */
	int indexOf(ConfigurationItem item);

	/**
	 * Whether the collection has an order the user can rearrange.
	 */
	boolean isReorderable();

	/**
	 * Whether the collection is indexed by a property of its entries.
	 *
	 * <p>
	 * A keyed collection cannot hold an entry whose key is already taken, nor one whose key is empty
	 * unless it {@link #acceptsAnonymous(ConfigurationItem) accepts anonymous entries}. This is what
	 * makes a freshly created entry pending until the user has confirmed its key - see
	 * {@link ConfigPendingEntries}. An unkeyed collection takes a new entry straight away.
	 * </p>
	 */
	boolean isKeyed();

	/**
	 * The key property of the given entry, or {@code null} if the collection is not
	 * {@link #isKeyed() keyed}.
	 *
	 * <p>
	 * Resolved against the entry's own {@link ConfigurationItem#descriptor() descriptor}: for a
	 * polymorphic collection an entry's actual type is typically a subtype of the declared element
	 * type, and its descriptor creates a fresh {@link PropertyDescriptor} instance even for a
	 * property inherited unchanged. {@link PropertyDescriptor} has no
	 * {@link Object#equals(Object) equals}, so callers comparing key properties by identity only
	 * agree if every one of them asks here.
	 * </p>
	 */
	PropertyDescriptor keyProperty(ConfigurationItem entry);

	/**
	 * Whether the given entry may join the collection without a key, as an anonymous entry.
	 *
	 * <p>
	 * A keyed list accepts any number of entries whose key is unset (see
	 * {@link ConfigUtil#isAnonymousKey(Object)}), unless its key property is
	 * {@link PropertyDescriptor#isMandatory() mandatory}. Such an entry is matched by no key lookup,
	 * it is identified by its position.
	 * </p>
	 *
	 * @param entry
	 *        The entry to add; its key property is resolved as by
	 *        {@link #keyProperty(ConfigurationItem)}.
	 */
	default boolean acceptsAnonymous(ConfigurationItem entry) {
		return false;
	}

	/**
	 * Whether some element of the collection carries the given key.
	 *
	 * @param key
	 *        The candidate key. Never {@code null} or empty.
	 */
	boolean hasEntryWithKey(Object key);

	/**
	 * The configuration the elements of this collection are parts of, or {@code null} where they
	 * are part of none.
	 *
	 * <p>
	 * An element joining the collection gets it as its
	 * {@link com.top_logic.basic.config.container.ConfigPart#container() container}. An entry
	 * that is still {@link ConfigPendingEntries pending} gets it in advance, so that what it
	 * computes from its surroundings - its options, derived values and constraints - is the same
	 * while it is filled in as once it is part of the collection.
	 * </p>
	 */
	default ConfigurationItem container() {
		return null;
	}

	/**
	 * Whether the collection holds as many elements as it can, so that none can be added.
	 */
	default boolean isFull() {
		return false;
	}

	/**
	 * Whether an element may be removed from the collection.
	 */
	default boolean isRemovable() {
		return true;
	}

	/**
	 * Whether every entry is displayed open, without the option to close it, and with the label of
	 * its key in front of the key.
	 *
	 * <p>
	 * For a collection of short entries, which are read as rows. Otherwise an entry is a group that
	 * is closed until the user opens it, headed by its key or title alone.
	 * </p>
	 *
	 * @see com.top_logic.layout.form.values.edit.annotation.OpenEntries
	 */
	default boolean showsEntriesOpen() {
		return false;
	}

	/**
	 * A fixed title of the given entry, heading its group, or {@code null} to title the entry by
	 * itself - its key, its {@link #titleProperty(ConfigurationItem) title property} or its type.
	 */
	default String entryTitle(ConfigurationItem entry) {
		return null;
	}

	/**
	 * The help text of the {@link #entryTitle(ConfigurationItem) fixed title} of the entries, as
	 * HTML, displayed with that title. {@code null}, if the entries have no fixed title or the title
	 * has no help text.
	 */
	default String entryTitleHelp() {
		return null;
	}

	/** Appends the given element. */
	void add(ConfigurationItem entry);

	/** Removes the element at the given position. */
	void remove(int index);

	/**
	 * Moves the element at the given position by the given number of places.
	 *
	 * @param delta
	 *        How far to move, negative towards the front. A move that would leave the collection is
	 *        ignored.
	 */
	void move(int index, int delta);

	/** Puts the given element in the place of the one at the given position. */
	void replace(int index, ConfigurationItem replacement);

	/**
	 * Creates an element of the collection's own element type, not yet part of it.
	 */
	ConfigurationItem newElement();

	/**
	 * What the collection is called, for the label of the button that adds to it.
	 */
	String label();

	/**
	 * The property the collection itself declares as the title of its entries, or {@code null} if
	 * it declares none.
	 *
	 * <p>
	 * Only the collection's own opinion - a {@code @TitleProperty} on the edited property, say. What
	 * an entry's own type says about its title, and the fallback to a conventional name, is the
	 * editor's business and the same whatever the collection is.
	 * </p>
	 *
	 * @param entry
	 *        The entry the title is resolved for; the answer is a property of its own descriptor,
	 *        for the reason {@link #keyProperty(ConfigurationItem)} explains.
	 */
	PropertyDescriptor titleProperty(ConfigurationItem entry);

}
