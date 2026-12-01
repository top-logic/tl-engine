/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.util.Utils;

/**
 * The changes that turn a base configuration into an edited configuration.
 *
 * <p>
 * Read onto the base configuration, the overlay produces the edited configuration, see
 * {@link ConfigurationOverlayWriter}. Properties whose value is the same in both configurations
 * are not part of the overlay, so that they keep following the base configuration when it
 * changes. A changed property is described as follows:
 * </p>
 * <ul>
 * <li>A plain value is stated with its edited value, see {@link ValueChange}.</li>
 * <li>An item of the same type in both configurations is updated with the overlay of its own
 * changes, see {@link ItemChange}. An item of another type, or of one of the replaced types (see
 * {@link #create(ConfigurationItem, ConfigurationItem, Collection)}), replaces the base item.</li>
 * <li>A list with {@link PropertyDescriptor#getKeyProperty() key property} and a map are changed
 * entry by entry, see {@link EntriesChange}: an entry missing in the base configuration is added,
 * an entry of the base configuration missing in the edited configuration is removed, and an entry
 * present in both is updated with the overlay of its own changes, or replaced if its type has
 * changed. List entries are moved to their edited position, where it differs.</li>
 * <li>A list without key property, or with an entry without key value, is replaced as a whole
 * if it differs from the base list.</li>
 * </ul>
 *
 * @see #create(ConfigurationItem, ConfigurationItem)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class ConfigurationOverlay {

	private final ConfigurationItem _base;

	private final ConfigurationItem _edited;

	private final List<PropertyChange> _changes;

	private ConfigurationOverlay(ConfigurationItem base, ConfigurationItem edited, List<PropertyChange> changes) {
		_base = base;
		_edited = edited;
		_changes = changes;
	}

	/**
	 * Computes the overlay that turns the given base configuration into the given edited one.
	 *
	 * @param base
	 *        The configuration the overlay is read onto.
	 * @param edited
	 *        The configuration that results from reading the overlay onto the base configuration.
	 * @return The changes of the edited configuration compared to the base configuration.
	 * @throws IllegalArgumentException
	 *         If both configurations are not of the same type, see
	 *         {@link #isSameType(ConfigurationItem, ConfigurationItem)}: an overlay cannot change
	 *         the type of the configuration it is read onto.
	 */
	public static ConfigurationOverlay create(ConfigurationItem base, ConfigurationItem edited) {
		return create(base, edited, Collections.emptySet());
	}

	/**
	 * Computes the overlay that turns the given base configuration into the given edited one,
	 * replacing changed items of the given types completely.
	 *
	 * @param base
	 *        The configuration the overlay is read onto.
	 * @param edited
	 *        The configuration that results from reading the overlay onto the base configuration.
	 * @param replacedTypes
	 *        The configuration types whose items are not updated with their changed properties,
	 *        but replaced as a whole when they differ from the base item: an item property holding
	 *        such an item changes by a {@link ValueChange}, a list or map entry of such a type by an
	 *        {@link EntryChange} without {@link EntryChange#getOverlay() overlay}. An item is of
	 *        such a type, if its configuration interface is one of the given types or a sub type
	 *        of one of them.
	 * @return The changes of the edited configuration compared to the base configuration.
	 * @throws IllegalArgumentException
	 *         If both configurations are not of the same type, see
	 *         {@link #create(ConfigurationItem, ConfigurationItem)}.
	 */
	public static ConfigurationOverlay create(ConfigurationItem base, ConfigurationItem edited,
			Collection<Class<?>> replacedTypes) {
		if (!isSameType(base, edited)) {
			throw new IllegalArgumentException("An overlay cannot change the type of a configuration from '"
				+ base.descriptor().getConfigurationInterface().getName() + "' to '"
				+ edited.descriptor().getConfigurationInterface().getName() + "'.");
		}
		List<PropertyChange> changes = new ArrayList<>();
		for (PropertyDescriptor property : edited.descriptor().getProperties()) {
			PropertyChange change = diffProperty(base, edited, property, replacedTypes);
			if (change != null) {
				changes.add(change);
			}
		}
		return new ConfigurationOverlay(base, edited, Collections.unmodifiableList(changes));
	}

	/**
	 * Whether the given item is of one of the given types.
	 *
	 * @see #create(ConfigurationItem, ConfigurationItem, Collection)
	 */
	public static boolean isReplacedType(ConfigurationItem item, Collection<Class<?>> replacedTypes) {
		Class<?> configInterface = item.descriptor().getConfigurationInterface();
		for (Class<?> replaced : replacedTypes) {
			if (replaced.isAssignableFrom(configInterface)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether an overlay can update the first configuration to the second one without replacing
	 * it.
	 *
	 * @return Whether both configurations have the same {@link ConfigurationItem#descriptor() type}
	 *         and, for {@link PolymorphicConfiguration}s, the same implementation class.
	 */
	public static boolean isSameType(ConfigurationItem config1, ConfigurationItem config2) {
		if (config1.descriptor() != config2.descriptor()) {
			return false;
		}
		if (config1 instanceof PolymorphicConfiguration<?>) {
			return Utils.equals(((PolymorphicConfiguration<?>) config1).getImplementationClass(),
				((PolymorphicConfiguration<?>) config2).getImplementationClass());
		}
		return true;
	}

	/**
	 * The configuration the overlay is read onto.
	 */
	public ConfigurationItem getBase() {
		return _base;
	}

	/**
	 * The configuration that results from reading the overlay onto {@link #getBase()}.
	 */
	public ConfigurationItem getEdited() {
		return _edited;
	}

	/**
	 * The changed properties, in the order of the properties of the configuration type.
	 */
	public List<PropertyChange> getChanges() {
		return _changes;
	}

	/**
	 * Whether {@link #getEdited()} does not differ from {@link #getBase()}.
	 */
	public boolean isEmpty() {
		return _changes.isEmpty();
	}

	private static PropertyChange diffProperty(ConfigurationItem base, ConfigurationItem edited,
			PropertyDescriptor property, Collection<Class<?>> replacedTypes) {
		if (ConfigurationItem.CONFIGURATION_INTERFACE_NAME.equals(property.getPropertyName())) {
			// Determined by the type, which is the same in both configurations.
			return null;
		}
		switch (property.kind()) {
			case DERIVED:
			case REF:
				// Not configured.
				return null;
			default:
				break;
		}
		if (property.isMandatory()) {
			if (!edited.valueSet(property)) {
				// The value of an unset mandatory property cannot be accessed.
				return null;
			}
			if (!base.valueSet(property)) {
				return new ValueChange(property);
			}
		}

		Object baseValue = base.value(property);
		Object editedValue = edited.value(property);
		if (isFormatted(property, editedValue)) {
			return sameSpecification(property, baseValue, editedValue) ? null : new ValueChange(property);
		}
		switch (property.kind()) {
			case ITEM:
				return diffItem(property, baseValue, editedValue, replacedTypes);
			case LIST:
				return diffList(property, (List<?>) baseValue, (List<?>) editedValue, replacedTypes);
			case ARRAY:
				return diffList(property, PropertyDescriptorImpl.arrayAsList(baseValue),
					PropertyDescriptorImpl.arrayAsList(editedValue), replacedTypes);
			case MAP:
				return diffMap(property, (Map<?, ?>) baseValue, (Map<?, ?>) editedValue, replacedTypes);
			default:
				return Utils.equals(baseValue, editedValue) ? null : new ValueChange(property);
		}
	}

	/**
	 * Whether the given value of the given non-plain property is written in the format of the
	 * property.
	 */
	static boolean isFormatted(PropertyDescriptor property, Object value) {
		if (property.kind() == PropertyKind.PLAIN) {
			return false;
		}
		ConfigurationValueProvider<?> format = property.getValueProvider();
		return format != null && format.isLegalValue(value);
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static boolean sameSpecification(PropertyDescriptor property, Object baseValue, Object editedValue) {
		ConfigurationValueProvider format = property.getValueProvider();
		if (!format.isLegalValue(baseValue)) {
			return false;
		}
		return Utils.equals(format.getSpecification(baseValue), format.getSpecification(editedValue));
	}

	private static PropertyChange diffItem(PropertyDescriptor property, Object baseValue, Object editedValue,
			Collection<Class<?>> replacedTypes) {
		if (baseValue == editedValue) {
			return null;
		}
		if (!hasConfig(property, baseValue) || !hasConfig(property, editedValue)) {
			// An instance without configuration cannot be written.
			return null;
		}
		ConfigurationItem baseConfig = config(property, baseValue);
		ConfigurationItem editedConfig = config(property, editedValue);
		if (baseConfig == null || editedConfig == null) {
			return new ValueChange(property);
		}
		if (!isSameType(baseConfig, editedConfig)) {
			return new ValueChange(property);
		}
		ConfigurationOverlay overlay = create(baseConfig, editedConfig, replacedTypes);
		if (overlay.isEmpty()) {
			return null;
		}
		if (isReplacedType(editedConfig, replacedTypes)) {
			return new ValueChange(property);
		}
		return new ItemChange(property, overlay);
	}

	private static PropertyChange diffList(PropertyDescriptor property, List<?> baseList, List<?> editedList,
			Collection<Class<?>> replacedTypes) {
		baseList = nonNull(baseList);
		editedList = nonNull(editedList);
		if (!allConfigured(property, baseList) || !allConfigured(property, editedList)) {
			// An instance without configuration cannot be written.
			return null;
		}
		PropertyDescriptor keyProperty = property.getKeyProperty();
		if (keyProperty != null) {
			Map<Object, ConfigurationItem> baseEntries = entriesByKey(property, baseList);
			Map<Object, ConfigurationItem> editedEntries = entriesByKey(property, editedList);
			if (baseEntries != null && editedEntries != null) {
				return diffKeyedList(property, baseEntries, editedEntries, replacedTypes);
			}
		}
		return sameEntries(property, baseList, editedList) ? null : new ValueChange(property);
	}

	/**
	 * The entries of the given keyed list by their key, <code>null</code> if an entry has no key
	 * value or the key value of another entry.
	 */
	private static Map<Object, ConfigurationItem> entriesByKey(PropertyDescriptor property, List<?> list) {
		String keyName = property.getKeyProperty().getPropertyName();
		Map<Object, ConfigurationItem> result = new LinkedHashMap<>();
		for (Object value : list) {
			ConfigurationItem entry = config(property, value);
			Object key = entry.value(entry.descriptor().getProperty(keyName));
			if (ConfigUtil.isAnonymousKey(key)) {
				return null;
			}
			if (result.put(key, entry) != null) {
				return null;
			}
		}
		return result;
	}

	private static PropertyChange diffKeyedList(PropertyDescriptor property,
			Map<Object, ConfigurationItem> baseEntries, Map<Object, ConfigurationItem> editedEntries,
			Collection<Class<?>> replacedTypes) {
		List<EntryChange> changes = new ArrayList<>();
		addRemovals(changes, baseEntries, editedEntries);

		// The keys of the list in the order they have when reading the changes so far.
		List<Object> order = new ArrayList<>(baseEntries.keySet());
		order.retainAll(editedEntries.keySet());

		Object predecessor = null;
		for (Map.Entry<Object, ConfigurationItem> editedEntry : editedEntries.entrySet()) {
			Object key = editedEntry.getKey();
			ConfigurationItem entry = editedEntry.getValue();
			ConfigurationItem baseEntry = baseEntries.get(key);

			Position position;
			Object reference;
			if (baseEntry == null) {
				int index = insertIndex(order, predecessor);
				if (index == order.size()) {
					// Added at the end by default.
					position = null;
				} else {
					position = predecessor == null ? Position.BEGIN : Position.AFTER;
				}
				reference = position == Position.AFTER ? predecessor : null;
				order.add(index, key);
				changes.add(new EntryChange(ListOperation.ADD, key, entry, null, position, reference));
			} else {
				int currentIndex = order.indexOf(key);
				if (currentIndex == insertIndex(order, predecessor)) {
					position = null;
					reference = null;
				} else {
					order.remove(currentIndex);
					order.add(insertIndex(order, predecessor), key);
					position = predecessor == null ? Position.BEGIN : Position.AFTER;
					reference = predecessor;
				}
				EntryChange update = update(key, baseEntry, entry, position, reference, replacedTypes);
				if (update != null) {
					changes.add(update);
				}
			}
			predecessor = key;
		}
		return changes.isEmpty() ? null : new EntriesChange(property, changes);
	}

	private static int insertIndex(List<Object> order, Object predecessor) {
		return predecessor == null ? 0 : order.indexOf(predecessor) + 1;
	}

	private static PropertyChange diffMap(PropertyDescriptor property, Map<?, ?> baseMap, Map<?, ?> editedMap,
			Collection<Class<?>> replacedTypes) {
		baseMap = nonNull(baseMap);
		editedMap = nonNull(editedMap);
		if (!allConfigured(property, baseMap.values()) || !allConfigured(property, editedMap.values())) {
			// An instance without configuration cannot be written.
			return null;
		}
		Map<Object, ConfigurationItem> baseEntries = configsByKey(property, baseMap);
		Map<Object, ConfigurationItem> editedEntries = configsByKey(property, editedMap);

		List<EntryChange> changes = new ArrayList<>();
		addRemovals(changes, baseEntries, editedEntries);
		for (Map.Entry<Object, ConfigurationItem> editedEntry : editedEntries.entrySet()) {
			Object key = editedEntry.getKey();
			ConfigurationItem entry = editedEntry.getValue();
			ConfigurationItem baseEntry = baseEntries.get(key);
			if (baseEntry == null) {
				changes.add(new EntryChange(ListOperation.ADD, key, entry, null, null, null));
			} else {
				EntryChange update = update(key, baseEntry, entry, null, null, replacedTypes);
				if (update != null) {
					changes.add(update);
				}
			}
		}
		return changes.isEmpty() ? null : new EntriesChange(property, changes);
	}

	private static Map<Object, ConfigurationItem> configsByKey(PropertyDescriptor property, Map<?, ?> map) {
		Map<Object, ConfigurationItem> result = new LinkedHashMap<>();
		for (Map.Entry<?, ?> entry : map.entrySet()) {
			result.put(entry.getKey(), config(property, entry.getValue()));
		}
		return result;
	}

	private static void addRemovals(List<EntryChange> changes, Map<Object, ConfigurationItem> baseEntries,
			Map<Object, ConfigurationItem> editedEntries) {
		for (Map.Entry<Object, ConfigurationItem> baseEntry : baseEntries.entrySet()) {
			Object key = baseEntry.getKey();
			if (!editedEntries.containsKey(key)) {
				changes.add(new EntryChange(ListOperation.REMOVE, key, baseEntry.getValue(), null, null, null));
			}
		}
	}

	/**
	 * The update of the given base entry to the given edited entry, <code>null</code> if there is
	 * nothing to change.
	 */
	private static EntryChange update(Object key, ConfigurationItem baseEntry, ConfigurationItem entry,
			Position position, Object reference, Collection<Class<?>> replacedTypes) {
		if (!isSameType(baseEntry, entry)) {
			return new EntryChange(ListOperation.UPDATE, key, entry, null, position, reference);
		}
		ConfigurationOverlay overlay = create(baseEntry, entry, replacedTypes);
		if (overlay.isEmpty() && position == null) {
			return null;
		}
		if (!overlay.isEmpty() && isReplacedType(entry, replacedTypes)) {
			return new EntryChange(ListOperation.UPDATE, key, entry, null, position, reference);
		}
		return new EntryChange(ListOperation.UPDATE, key, entry, overlay, position, reference);
	}

	private static boolean sameEntries(PropertyDescriptor property, List<?> baseList, List<?> editedList) {
		if (baseList.size() != editedList.size()) {
			return false;
		}
		for (int n = 0, cnt = baseList.size(); n < cnt; n++) {
			Object baseValue = baseList.get(n);
			Object editedValue = editedList.get(n);
			if (baseValue == editedValue) {
				continue;
			}
			ConfigurationItem baseEntry = config(property, baseValue);
			ConfigurationItem editedEntry = config(property, editedValue);
			if (baseEntry == null || editedEntry == null) {
				return false;
			}
			if (!isSameType(baseEntry, editedEntry) || !create(baseEntry, editedEntry).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private static boolean allConfigured(PropertyDescriptor property, Collection<?> values) {
		for (Object value : values) {
			if (!hasConfig(property, value)) {
				return false;
			}
		}
		return true;
	}

	private static boolean hasConfig(PropertyDescriptor property, Object value) {
		return value == null || !property.isInstanceValued() || value instanceof ConfiguredInstance<?>;
	}

	private static ConfigurationItem config(PropertyDescriptor property, Object value) {
		if (value == null) {
			return null;
		}
		return property.getConfigurationAccess().getConfig(value);
	}

	private static List<?> nonNull(List<?> list) {
		return list == null ? Collections.emptyList() : list;
	}

	private static Map<?, ?> nonNull(Map<?, ?> map) {
		return map == null ? Collections.emptyMap() : map;
	}

	/**
	 * The change of a single property.
	 */
	public abstract static class PropertyChange {

		private final PropertyDescriptor _property;

		PropertyChange(PropertyDescriptor property) {
			_property = property;
		}

		/**
		 * The changed property.
		 */
		public PropertyDescriptor getProperty() {
			return _property;
		}

	}

	/**
	 * The value of the edited configuration replaces the value of the base configuration.
	 */
	public static final class ValueChange extends PropertyChange {

		ValueChange(PropertyDescriptor property) {
			super(property);
		}

	}

	/**
	 * The item of the base configuration is updated with the changes of its own properties.
	 */
	public static final class ItemChange extends PropertyChange {

		private final ConfigurationOverlay _overlay;

		ItemChange(PropertyDescriptor property, ConfigurationOverlay overlay) {
			super(property);
			_overlay = overlay;
		}

		/**
		 * The changes of the item.
		 */
		public ConfigurationOverlay getOverlay() {
			return _overlay;
		}

	}

	/**
	 * The entries of a keyed list or map are added, updated, moved, or removed.
	 */
	public static final class EntriesChange extends PropertyChange {

		private final List<EntryChange> _entries;

		EntriesChange(PropertyDescriptor property, List<EntryChange> entries) {
			super(property);
			_entries = Collections.unmodifiableList(entries);
		}

		/**
		 * The changed entries, in the order they must be read: removals first, then the added and
		 * updated entries in their edited order.
		 */
		public List<EntryChange> getEntries() {
			return _entries;
		}

	}

	/**
	 * The change of a single entry of a keyed list or map.
	 */
	public static final class EntryChange {

		private final ListOperation _operation;

		private final Object _key;

		private final ConfigurationItem _entry;

		private final ConfigurationOverlay _overlay;

		private final Position _position;

		private final Object _reference;

		EntryChange(ListOperation operation, Object key, ConfigurationItem entry, ConfigurationOverlay overlay,
				Position position, Object reference) {
			_operation = operation;
			_key = key;
			_entry = entry;
			_overlay = overlay;
			_position = position;
			_reference = reference;
		}

		/**
		 * How the entry changes the base list or map: {@link ListOperation#ADD},
		 * {@link ListOperation#UPDATE}, or {@link ListOperation#REMOVE}.
		 */
		public ListOperation getOperation() {
			return _operation;
		}

		/**
		 * The key of the entry.
		 */
		public Object getKey() {
			return _key;
		}

		/**
		 * The entry of the edited configuration, for a {@link ListOperation#REMOVE} the removed
		 * entry of the base configuration.
		 */
		public ConfigurationItem getEntry() {
			return _entry;
		}

		/**
		 * The changes of an updated entry, <code>null</code> if {@link #getEntry()} replaces the
		 * base entry, or if the operation is no {@link ListOperation#UPDATE}.
		 */
		public ConfigurationOverlay getOverlay() {
			return _overlay;
		}

		/**
		 * The position an added entry is inserted at or an updated entry is moved to,
		 * <code>null</code> for adding at the end or keeping the position.
		 */
		public Position getPosition() {
			return _position;
		}

		/**
		 * The key of the entry {@link #getPosition()} refers to, <code>null</code> for an absolute
		 * position.
		 */
		public Object getReference() {
			return _reference;
		}

	}

}
