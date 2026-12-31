/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.selection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.identity.DisplayedEntries;
import com.top_logic.layout.react.control.identity.DisplayedObjectId;
import com.top_logic.layout.react.control.identity.ObjectIdentities;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.table.SelectionMode;

/**
 * The selection among the objects a control displays as items, each under a client key.
 *
 * <p>
 * The control hands the displayed objects over in display order ({@link #setItems(Collection)}); an
 * object keeps its {@link #keyOf(Object) client key} across updates for as long as it is displayed,
 * so the client reuses what it renders for it. The {@link #getSelection() selection} is a set of
 * objects, also of objects that are not displayed at the moment; the {@link #selectedKeys() keys}
 * name those that are.
 * </p>
 *
 * <p>
 * Equal objects may be displayed as several items, each under a {@link #itemKeys() client key} of
 * its own. They are selected together, since the selection cannot tell them apart; which one the
 * user clicked only decides where a range starts and ends.
 * </p>
 *
 * <p>
 * A user selection ({@link #select(String, boolean, boolean)}) is reported to the
 * {@link #setListener(Consumer) listener}; a programmatic one ({@link #setSelection(Collection)}) is
 * not. In the {@link #setMode(SelectionMode) selection mode} {@link SelectionMode#MULTI}, a
 * selection that toggles adds an item to the selection or takes it out again, and one that extends
 * adds the items from the one selected last up to the selected one, in display order.
 * </p>
 *
 * <p>
 * A {@link #setSelectable(Predicate) condition} excludes single items from the selection: such a
 * {@link #isLocked(Object) locked} item is displayed, but the user cannot select it.
 * </p>
 *
 * <p>
 * The control owning a selection publishes it: it passes a {@link #ItemSelection(Supplier, Consumer)
 * publisher} receiving the selected keys whenever the selection changes, and publishes
 * {@link #selectedKeys()} and {@link #lockedKeys()} itself after {@link #setItems(Collection)
 * displaying other items}.
 * </p>
 *
 * <p>
 * The client keys are the ids the commands of the owning control take the items by: the control
 * offers the {@link #identities() identities} of the items as its object identities and marks the
 * key argument of its selection command {@link DisplayedObjectId}, so a recorded selection names
 * the business key of the selected object and replays by the client key it has in the replaying
 * session.
 * </p>
 */
public class ItemSelection {

	private final Consumer<List<String>> _publisher;

	/** The displayed items with their client keys. */
	private DisplayedEntries _entries;

	/** The identities of the items displayed at the moment, see {@link #identities()}. */
	private final ObjectIdentities _identities = new ObjectIdentities() {
		@Override
		public Object objectOf(String id) {
			return _entries.objectOf(id);
		}

		@Override
		public String idOf(Object object) {
			return _entries.idOf(object);
		}
	};

	/** Whether one item or several may be selected. */
	private SelectionMode _mode = SelectionMode.SINGLE;

	/** The selected objects, also those that are not displayed. */
	private final Set<Object> _selection = new LinkedHashSet<>();

	/**
	 * The client key of the item selected last without extending the selection, also when the
	 * selection took it out of the selection: where a range starts. {@code null} for none.
	 */
	private String _anchor;

	private Consumer<Set<Object>> _listener;

	/** @see #setSelectable(Predicate) */
	private Predicate<Object> _selectable;

	/**
	 * Creates an {@link ItemSelection} displaying no items.
	 *
	 * @param keyAllocator
	 *        Allocates the client key of an object that is displayed and has none.
	 * @param publisher
	 *        Receives the {@link #selectedKeys() keys of the displayed selected objects} whenever the
	 *        selection changes.
	 */
	public ItemSelection(Supplier<String> keyAllocator, Consumer<List<String>> publisher) {
		_entries = new DisplayedEntries(keyAllocator);
		_publisher = publisher;
	}

	/**
	 * Sets the displayed objects.
	 *
	 * <p>
	 * An object that was displayed before keeps its client key, one that is no longer displayed
	 * loses it. The selection is kept. The caller publishes the {@link #selectedKeys()} afterwards,
	 * since they may have changed.
	 * </p>
	 *
	 * @param items
	 *        The object of each displayed item, in display order. Equal objects are an item each,
	 *        see {@link DisplayedEntries#valuesOf(Collection)}.
	 */
	public void setItems(Collection<?> items) {
		_entries = _entries.next(new ArrayList<>(items));
	}

	/**
	 * The object of each displayed item, in display order.
	 */
	public List<Object> getItems() {
		return _entries.values();
	}

	/**
	 * The client key of each displayed item, aligned with {@link #getItems()}.
	 */
	public List<String> itemKeys() {
		return _entries.ids();
	}

	/**
	 * The client key of the given object, {@code null} if it is not displayed. The key of the first
	 * item where equal objects are displayed as several ones.
	 *
	 * @see #keysOf(Object)
	 */
	public String keyOf(Object item) {
		return _entries.idOf(item);
	}

	/**
	 * The client keys of all items displaying the given object or an equal one, in display order.
	 */
	public List<String> keysOf(Object item) {
		return _entries.idsOf(item);
	}

	/**
	 * The object displayed under the given client key, {@code null} if none is.
	 */
	public Object item(String key) {
		return _entries.objectOf(key);
	}

	/**
	 * The identities of the displayed objects: the client key each one is displayed under, and its
	 * global business key.
	 *
	 * <p>
	 * A key resolves only to a displayed object, to the first item where equal objects are displayed
	 * as several ones. The identities follow the {@link #setItems(Collection) displayed items}.
	 * </p>
	 */
	public ObjectIdentities identities() {
		return _identities;
	}

	/**
	 * Whether the given object is displayed.
	 */
	public boolean displays(Object item) {
		return _entries.contains(item);
	}

	/**
	 * Whether one item or several may be selected.
	 */
	public SelectionMode getMode() {
		return _mode;
	}

	/**
	 * Sets whether one item or several may be selected.
	 */
	public void setMode(SelectionMode mode) {
		_mode = mode;
	}

	/**
	 * Whether the {@link #getMode() selection mode} is {@link SelectionMode#MULTI}.
	 */
	public boolean isMulti() {
		return _mode == SelectionMode.MULTI;
	}

	/**
	 * Restricts which items the user can select.
	 *
	 * <p>
	 * An item the condition refuses is {@link #isLocked(Object) locked}, whatever the
	 * {@link #getMode() selection mode} is: a click on it leaves the selection as it is, and a range
	 * leaves it out, but reaches the items behind it.
	 * </p>
	 *
	 * <p>
	 * A selected item that is locked by a change stays selected until the owner of the control
	 * takes it out: a binding to a selection channel together with the value of the channel, a
	 * control without one by {@link #dropLocked()}.
	 * </p>
	 *
	 * @param selectable
	 *        Accepts the objects that can be selected, {@code null} for all objects. Asked whenever
	 *        it matters, so its answer may change; the owner then publishes the
	 *        {@link #lockedKeys()} again.
	 */
	public void setSelectable(Predicate<Object> selectable) {
		_selectable = selectable;
	}

	/**
	 * Whether the given object is displayed, but cannot be {@link #setSelectable(Predicate)
	 * selected}.
	 */
	public boolean isLocked(Object item) {
		return _selectable != null && displays(item) && !_selectable.test(item);
	}

	/**
	 * The client keys of the {@link #isLocked(Object) locked} items, in display order.
	 */
	public List<String> lockedKeys() {
		if (_selectable == null) {
			return List.of();
		}
		List<String> keys = new ArrayList<>();
		for (String key : _entries.ids()) {
			if (isLocked(_entries.objectOf(key))) {
				keys.add(key);
			}
		}
		return keys;
	}

	/**
	 * Takes the {@link #isLocked(Object) locked} items out of the selection, without reporting it
	 * to the {@link #setListener(Consumer) listener}.
	 */
	public void dropLocked() {
		List<Object> kept = new ArrayList<>(_selection);
		if (kept.removeIf(this::isLocked)) {
			setSelection(kept);
		}
	}

	/**
	 * The selected objects, empty if there are none; also those that are not displayed.
	 */
	public Set<Object> getSelection() {
		return Collections.unmodifiableSet(_selection);
	}

	/**
	 * Sets the selected objects, without reporting them to the {@link #setListener(Consumer)
	 * listener}.
	 *
	 * @param items
	 *        The selected objects, empty for no selection. In the selection mode
	 *        {@link SelectionMode#SINGLE}, the caller passes at most one.
	 */
	public void setSelection(Collection<?> items) {
		_selection.clear();
		_selection.addAll(items);
		_publisher.accept(selectedKeys());
	}

	/**
	 * Sets the listener informed when the user changes the selection.
	 *
	 * @param listener
	 *        Receives the selected objects; {@code null} for no listener.
	 */
	public void setListener(Consumer<Set<Object>> listener) {
		_listener = listener;
	}

	/**
	 * The client keys of the displayed selected objects, in selection order. Of several items
	 * displaying equal objects, the one the user clicked comes first.
	 */
	public List<String> selectedKeys() {
		List<String> keys = new ArrayList<>(_selection.size());
		for (Object item : _selection) {
			List<String> equal = _entries.idsOf(item);
			if (_anchor != null && equal.contains(_anchor)) {
				keys.add(_anchor);
			}
			for (String key : equal) {
				if (!key.equals(_anchor)) {
					keys.add(key);
				}
			}
		}
		return keys;
	}

	/**
	 * Replaces the client keys in the given lists of a headless projection by the business keys of
	 * their objects, unless the projection {@link ProjectionMode#projectsIds(ObjectIdentities) shows
	 * ids}.
	 *
	 * <p>
	 * A client key is allocated per session, so an assertion on a projection holding it would fail
	 * in every other session. An object without a business key keeps its client key.
	 * </p>
	 *
	 * @param projection
	 *        The projected state of the control owning this selection.
	 * @param mode
	 *        How the projection identifies objects.
	 * @param identities
	 *        The {@link com.top_logic.layout.react.control.ScriptingControl#objectIdentities()
	 *        object identities} of the control owning this selection, {@code null} if it offers
	 *        none.
	 * @param properties
	 *        The properties of the projection holding lists of client keys.
	 */
	@SuppressWarnings("unchecked")
	public void identifyKeys(Map<String, Object> projection, ProjectionMode mode, ObjectIdentities identities,
			String... properties) {
		if (mode.projectsIds(identities)) {
			return;
		}
		for (String property : properties) {
			if (projection.get(property) instanceof List<?> keys) {
				List<Object> result = new ArrayList<>(keys.size());
				for (String key : (List<String>) keys) {
					Object item = _entries.objectOf(key);
					result.add(item == null ? key : ScriptingModelKey.identity(identities().keyContext(), item, key));
				}
				projection.put(property, result);
			}
		}
	}

	/**
	 * Replaces the client keys in the given list of a headless projection by an entry for each
	 * displayed object, see {@link #identifyItem(String, ProjectionMode, ObjectIdentities)}.
	 *
	 * @param projection
	 *        The projected state of the control owning this selection.
	 * @param mode
	 *        How the projection identifies objects.
	 * @param identities
	 *        The {@link com.top_logic.layout.react.control.ScriptingControl#objectIdentities()
	 *        object identities} of the control owning this selection, {@code null} if it offers
	 *        none.
	 * @param property
	 *        The property of the projection holding the list of client keys.
	 */
	@SuppressWarnings("unchecked")
	public void identifyItems(Map<String, Object> projection, ProjectionMode mode, ObjectIdentities identities,
			String property) {
		if (projection.get(property) instanceof List<?> keys) {
			List<Object> result = new ArrayList<>(keys.size());
			for (String key : (List<String>) keys) {
				result.add(identifyItem(key, mode, identities));
			}
			projection.put(property, result);
		}
	}

	/**
	 * The entry of the headless projection identifying the object displayed under the given client
	 * key.
	 *
	 * <p>
	 * Where the projection {@link ProjectionMode#projectsIds(ObjectIdentities) shows ids}, the entry
	 * holds the client key under {@link ScriptingModelKey#ID} - the id the selection command takes -
	 * and the label of the object; otherwise the business key of the object, see
	 * {@link ScriptingModelKey#putIdentity(Map, ProjectionMode, ObjectIdentities, Object, Object, String, Object)}.
	 * </p>
	 *
	 * @param key
	 *        The client key of a displayed object.
	 * @param mode
	 *        How the projection identifies objects.
	 * @param identities
	 *        The {@link com.top_logic.layout.react.control.ScriptingControl#objectIdentities()
	 *        object identities} of the control owning this selection, {@code null} if it offers
	 *        none.
	 */
	public Map<String, Object> identifyItem(String key, ProjectionMode mode, ObjectIdentities identities) {
		Map<String, Object> entry = new LinkedHashMap<>();
		Object item = _entries.objectOf(key);
		if (item == null) {
			entry.put(ScriptingModelKey.ID, key);
		} else {
			ScriptingModelKey.putIdentity(entry, mode, identities, identities().keyContext(), item,
				ScriptingModelKey.ID, key);
		}
		return entry;
	}

	/**
	 * The client keys of the displayed selected items, in display order.
	 */
	public List<String> displayedSelectedKeys() {
		return _entries.ids().stream().filter(key -> _selection.contains(_entries.objectOf(key))).toList();
	}

	/**
	 * Selects the item with the given client key as the user clicks it, and reports the new
	 * selection to the {@link #setListener(Consumer) listener}.
	 *
	 * <p>
	 * A key that names no displayed item - the item went away while the click was on its way -
	 * changes nothing, and neither does a {@link #isLocked(Object) locked} item.
	 * </p>
	 *
	 * <p>
	 * A report the listener refuses by an exception - unsaved changes the selection would replace,
	 * say - restores the selection before and propagates.
	 * </p>
	 *
	 * @param key
	 *        The client key of the item. The items displaying an equal object are selected, or taken
	 *        out of the selection, with it.
	 * @param toggle
	 *        Whether the object is added to the selection, or taken out of it when it is selected,
	 *        instead of replacing the selection. In the selection mode {@link SelectionMode#SINGLE},
	 *        a toggle of the selected object gives the selection up.
	 * @param range
	 *        Whether the objects from the item selected last up to the given one are added to the
	 *        selection; only in the selection mode {@link SelectionMode#MULTI}. Locked objects in
	 *        between are left out.
	 * @return Whether the key named a displayed item.
	 */
	public boolean select(String key, boolean toggle, boolean range) {
		Object item = _entries.objectOf(key);
		if (item == null) {
			return false;
		}
		if (isLocked(item)) {
			return true;
		}
		Set<Object> next = new LinkedHashSet<>();
		String anchor = _anchor;
		if (isMulti()) {
			if (range && anchor != null && _entries.objectOf(anchor) != null) {
				next.addAll(_selection);
				List<Object> added = itemsBetween(anchor, key);
				added.removeIf(this::isLocked);
				next.addAll(added);
			} else if (toggle) {
				next.addAll(_selection);
				if (!next.remove(item)) {
					next.add(item);
				}
				anchor = key;
			} else {
				next.add(item);
				anchor = key;
			}
		} else {
			if (!(toggle && _selection.contains(item))) {
				next.add(item);
			}
			anchor = key;
		}

		List<Object> before = new ArrayList<>(_selection);
		String anchorBefore = _anchor;
		// The published keys name the clicked item first.
		_anchor = anchor;
		setSelection(next);
		if (_listener != null) {
			try {
				_listener.accept(getSelection());
			} catch (RuntimeException ex) {
				_anchor = anchorBefore;
				setSelection(before);
				if (ex instanceof ChannelVetoException veto) {
					// Not only the write: the clicked item is the one the next range starts at.
					throw veto.withContinuation(() -> select(key, toggle, range));
				}
				throw ex;
			}
		}
		return true;
	}

	/**
	 * The objects of the items from one of the given ones up to the other, both included, in display
	 * order.
	 *
	 * @param first
	 *        The client key of a displayed item.
	 * @param last
	 *        The client key of a displayed item, displayed before or after the first one.
	 */
	public List<Object> itemsBetween(String first, String last) {
		int start = _entries.ids().indexOf(first);
		int end = _entries.ids().indexOf(last);
		return new ArrayList<>(_entries.values().subList(Math.min(start, end), Math.max(start, end) + 1));
	}

}
