/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.identity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.model.TLObject;

/**
 * The entries a list, a board or another arrangement displays for given values, each with an id of
 * its own.
 *
 * <p>
 * A stored object is one entry, however often it is given. Any other value - a dictionary, a text, a
 * number, a transient object - is an entry each time it is given, also when it equals another one.
 * {@link #valuesOf(Collection)} applies this rule.
 * </p>
 *
 * <p>
 * An entry keeps its id across an {@link #next(List) update} for as long as its value is among the
 * given ones; of several equal values, the first one keeps the id of the first one, the second one
 * that of the second one, and so on. The entries themselves never change: an owner that fails to
 * display the next ones still has those it displays.
 * </p>
 *
 * <p>
 * As {@link ObjectIdentities}, the entries identify their values by their global business keys. A
 * value of several entries {@link #idOf(Object) resolves} to the first of them.
 * </p>
 */
public final class DisplayedEntries implements ObjectIdentities {

	/**
	 * One of several equal keys.
	 *
	 * @param key
	 *        The key.
	 * @param number
	 *        The number of the occurrence, starting with 1.
	 */
	public record Occurrence(Object key, int number) {

		/**
		 * The given keys, each with the number of its occurrence.
		 */
		public static List<Occurrence> of(Collection<?> keys) {
			Map<Object, Integer> counts = new HashMap<>();
			List<Occurrence> result = new ArrayList<>(keys.size());
			for (Object key : keys) {
				result.add(new Occurrence(key, counts.merge(key, Integer.valueOf(1), Integer::sum)));
			}
			return result;
		}

	}

	private final Supplier<String> _idAllocator;

	private final List<Object> _values;

	/** The ids of the entries, aligned with {@link #_values}. */
	private final List<String> _ids;

	private final Map<String, Object> _valueById = new HashMap<>();

	private final Map<Object, List<String>> _idsByValue = new HashMap<>();

	/** The allocated ids by the entries they were allocated for. */
	private final Map<Occurrence, String> _allocated;

	/**
	 * Creates {@link DisplayedEntries} without any entry.
	 *
	 * @param idAllocator
	 *        Allocates the id of an entry that is added, e.g. the id allocation of the control's
	 *        {@link com.top_logic.layout.react.ReactContext}.
	 */
	public DisplayedEntries(Supplier<String> idAllocator) {
		this(idAllocator, List.of(), List.of(), Map.of());
	}

	private DisplayedEntries(Supplier<String> idAllocator, List<Object> values, List<String> ids,
			Map<Occurrence, String> allocated) {
		_idAllocator = idAllocator;
		_values = Collections.unmodifiableList(values);
		_ids = Collections.unmodifiableList(ids);
		_allocated = allocated;
		for (int n = 0; n < values.size(); n++) {
			_valueById.put(ids.get(n), values.get(n));
			_idsByValue.computeIfAbsent(values.get(n), x -> new ArrayList<>()).add(ids.get(n));
		}
	}

	/**
	 * The values that are entries: the given ones, a stored object only where it is given first.
	 */
	public static List<Object> valuesOf(Collection<?> values) {
		Set<Object> stored = new HashSet<>();
		List<Object> result = new ArrayList<>(values.size());
		for (Object value : values) {
			if (!isStored(value) || stored.add(value)) {
				result.add(value);
			}
		}
		return result;
	}

	/**
	 * Whether the given value is a stored object.
	 */
	public static boolean isStored(Object value) {
		return value instanceof TLObject object && !object.tTransient() && object.tHandle() != null;
	}

	/**
	 * The entries after an update, a value being recognized by being equal.
	 *
	 * @param values
	 *        The values of the entries in display order, see {@link #valuesOf(Collection)}.
	 */
	public DisplayedEntries next(List<?> values) {
		return next(values, Function.identity(), value -> null);
	}

	/**
	 * The entries after an update.
	 *
	 * @param values
	 *        The values of the entries in display order, see {@link #valuesOf(Collection)}.
	 * @param key
	 *        Computes what a value is recognized by after an update.
	 * @param name
	 *        Computes the id of a value that has one by itself, <code>null</code> for an allocated id.
	 *        The first value of a name is identified by it, a further one by its key.
	 */
	public DisplayedEntries next(List<?> values, Function<Object, ?> key, Function<Object, String> name) {
		Set<String> names = new HashSet<>();
		List<String> ids = new ArrayList<>(values.size());
		List<Object> keys = new ArrayList<>();
		for (Object value : values) {
			String id = name.apply(value);
			if (id != null && !names.add(id)) {
				id = null;
			}
			ids.add(id);
			if (id == null) {
				keys.add(key.apply(value));
			}
		}

		Map<Occurrence, String> allocated = new HashMap<>();
		int index = 0;
		for (Occurrence occurrence : Occurrence.of(keys)) {
			while (ids.get(index) != null) {
				index++;
			}
			String existing = _allocated.get(occurrence);
			String id = existing != null ? existing : _idAllocator.get();
			allocated.put(occurrence, id);
			ids.set(index, id);
		}
		return new DisplayedEntries(_idAllocator, new ArrayList<>(values), ids, allocated);
	}

	/**
	 * The values of the entries in display order.
	 */
	public List<Object> values() {
		return _values;
	}

	/**
	 * The ids of the entries in display order.
	 */
	public List<String> ids() {
		return _ids;
	}

	/**
	 * The ids of the entries displaying the given value or an equal one, in display order.
	 */
	public List<String> idsOf(Object value) {
		return Collections.unmodifiableList(_idsByValue.getOrDefault(value, List.of()));
	}

	/**
	 * Whether there is an entry for the given value.
	 */
	public boolean contains(Object value) {
		return _idsByValue.containsKey(value);
	}

	@Override
	public Object objectOf(String id) {
		return _valueById.get(id);
	}

	@Override
	public String idOf(Object value) {
		List<String> ids = _idsByValue.get(value);
		return ids == null ? null : ids.get(0);
	}

}
