/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config;

import java.io.Writer;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

import com.top_logic.basic.NamedConstant;
import com.top_logic.basic.config.ConfigurationOverlay.EntriesChange;
import com.top_logic.basic.config.ConfigurationOverlay.EntryChange;
import com.top_logic.basic.config.ConfigurationOverlay.ItemChange;
import com.top_logic.basic.config.ConfigurationOverlay.PropertyChange;
import com.top_logic.basic.config.ConfigurationOverlay.ValueChange;
import com.top_logic.basic.config.script.ScriptImplementations;

/**
 * {@link ConfigurationWriter} writing a {@link ConfigurationOverlay} as configuration source that
 * is read onto the base configuration of the overlay.
 *
 * <p>
 * Only the changes of the overlay are written:
 * </p>
 * <ul>
 * <li>A changed plain value is written as usual and replaces the base value.</li>
 * <li>A changed item, list without key, map, or complex value that replaces the base value is
 * written completely and marked with {@link ConfigurationSchemaConstants#CONFIG_OVERLOADING_OVERRIDE}.
 * </li>
 * <li>An updated item is written with its changed properties only and merged into the base
 * item.</li>
 * <li>A changed entry of a keyed list or map is written with the operation
 * ({@link ConfigurationSchemaConstants#LIST_OPERATION}) {@link ListOperation#ADD} with its complete
 * content, {@link ListOperation#UPDATE} with its key and changed properties only (or completely
 * and marked with {@link ConfigurationSchemaConstants#CONFIG_OVERLOADING_OVERRIDE} if it replaces
 * the base entry), or {@link ListOperation#REMOVE} with its key only. A moved or inserted list
 * entry states its position ({@link ConfigurationSchemaConstants#LIST_POSITION},
 * {@link ConfigurationSchemaConstants#LIST_REFERENCE_ATTR_NAME}).</li>
 * </ul>
 *
 * <p>
 * A complete configuration written with {@link #write(String, ConfigurationDescriptor, ConfigurationItem)}
 * is read onto the configuration of earlier sources as well. Such a source updates the items of the
 * earlier sources, except for the items of the {@link #setReplacedTypes(Collection) replaced types}, and
 * removes the {@link #setRemovedEntries(Map) removed entries} from them.
 * </p>
 *
 * @see #writeOverlay(String, ConfigurationOverlay)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ConfigurationOverlayWriter extends ConfigurationWriter {

	private Collection<Class<?>> _replacedTypes = Collections.emptySet();

	private Map<NamedConstant, Collection<?>> _removedEntries = Collections.emptyMap();

	/**
	 * Creates a {@link ConfigurationOverlayWriter}.
	 *
	 * @param writer
	 *        The writer to write the generated XML to.
	 */
	public ConfigurationOverlayWriter(Writer writer) throws XMLStreamException {
		super(writer);
	}

	/**
	 * Creates a {@link ConfigurationOverlayWriter}.
	 *
	 * @param out
	 *        The {@link XMLStreamWriter} to write to.
	 */
	public ConfigurationOverlayWriter(XMLStreamWriter out) {
		super(out);
	}

	/**
	 * Sets the configuration types whose items are written completely and marked with
	 * {@link ConfigurationSchemaConstants#CONFIG_OVERLOADING_OVERRIDE}, so that they replace the
	 * item of the earlier configuration sources instead of being merged into it.
	 *
	 * <p>
	 * An item is of such a type, if its configuration interface is one of the given types or a sub
	 * type of one of them, see {@link ConfigurationOverlay#isReplacedType(ConfigurationItem, Collection)}.
	 * The overlay to write must have been created with the same types, see
	 * {@link ConfigurationOverlay#create(ConfigurationItem, ConfigurationItem, Collection)}.
	 * </p>
	 *
	 * @param replacedTypes
	 *        The replaced types, empty by default.
	 * @return This writer for call chaining.
	 */
	public ConfigurationOverlayWriter setReplacedTypes(Collection<Class<?>> replacedTypes) {
		_replacedTypes = replacedTypes;
		return this;
	}

	/**
	 * Sets the entries to remove from keyed lists of the earlier configuration sources when a
	 * complete configuration is written.
	 *
	 * <p>
	 * The removal entries ({@link ConfigurationSchemaConstants#LIST_OPERATION}
	 * {@link ListOperation#REMOVE}) are written after the entries of the list, so the list must be
	 * written: its value must be set, even if it is empty.
	 * </p>
	 *
	 * @param removedEntries
	 *        The keys of the entries to remove, by the keyed list property they are removed from.
	 *        Each list must be a {@link PropertyDescriptor#isDefaultContainer() default container}.
	 * @return This writer for call chaining.
	 */
	public ConfigurationOverlayWriter setRemovedEntries(Map<PropertyDescriptor, ? extends Collection<?>> removedEntries) {
		Map<NamedConstant, Collection<?>> removals = new HashMap<>();
		for (Map.Entry<PropertyDescriptor, ? extends Collection<?>> entry : removedEntries.entrySet()) {
			PropertyDescriptor list = entry.getKey();
			if (!list.isDefaultContainer() || list.getKeyProperty() == null) {
				throw new IllegalArgumentException(
					"Removal entries can only be written into a keyed list that is a default container: " + list);
			}
			removals.put(list.identifier(), entry.getValue());
		}
		_removedEntries = removals;
		return this;
	}

	/**
	 * Writes the given overlay as complete XML document.
	 *
	 * <p>
	 * The type of the root element is the type of the base configuration the document is read
	 * onto, see {@link AbstractConfigurationReader#setBaseConfig(ConfigurationItem)}.
	 * </p>
	 *
	 * @param localName
	 *        The name of the root element.
	 * @param overlay
	 *        The changes to write.
	 */
	public void writeOverlay(String localName, ConfigurationOverlay overlay) throws XMLStreamException {
		startDocument();
		writeOverlayElement(localName, overlay);
		getXMLWriter().writeEndDocument();
	}

	/**
	 * Writes the given overlay as root element.
	 *
	 * @see #writeOverlay(String, ConfigurationOverlay)
	 */
	public void writeOverlayElement(String localName, ConfigurationOverlay overlay) throws XMLStreamException {
		writeStartElement(localName);
		writeNamespace();
		writeOverlayContent(overlay);
		getXMLWriter().writeEndElement();
	}

	/**
	 * Writes the attributes and contents of the element updating the base configuration of the
	 * given overlay.
	 */
	protected void writeOverlayContent(ConfigurationOverlay overlay) throws XMLStreamException {
		ConfigurationItem edited = overlay.getEdited();
		List<PropertyChange> changes = overlay.getChanges();

		// Formatted values that contain characters that cannot be written into an attribute.
		Map<PropertyChange, String> contents = new HashMap<>();
		for (PropertyChange change : changes) {
			if (!(change instanceof ValueChange)) {
				continue;
			}
			PropertyDescriptor property = change.getProperty();
			String specification = specification(property, edited.value(property));
			if (specification == null) {
				continue;
			}
			if (containsAttributeSpecial(specification)) {
				contents.put(change, specification);
			} else {
				getXMLWriter().writeAttribute(property.getPropertyName(), specification);
			}
		}

		for (PropertyChange change : changes) {
			PropertyDescriptor property = change.getProperty();
			if (change instanceof ValueChange) {
				String content = contents.get(change);
				if (content != null) {
					writeStartElement(property.getPropertyName());
					writeStringAsTagContent(content);
					getXMLWriter().writeEndElement();
				} else if (property.kind() != PropertyKind.PLAIN
					&& !ConfigurationOverlay.isFormatted(property, edited.value(property))) {
					writeReplacement(property, edited.value(property));
				}
			} else if (change instanceof ItemChange) {
				ConfigurationOverlay itemOverlay = ((ItemChange) change).getOverlay();
				String tag = getItemTag(property, itemOverlay.getEdited());
				writeStartElement(tag);
				writeOverlayContent(itemOverlay);
				getXMLWriter().writeEndElement();
			} else {
				writeEntries((EntriesChange) change);
			}
		}
	}

	/**
	 * The formatted value of the given property, <code>null</code> if the value is not written
	 * in the format of the property.
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static String specification(PropertyDescriptor property, Object value) throws XMLStreamException {
		ConfigurationValueProvider format = property.getValueProvider();
		if (property.kind() == PropertyKind.PLAIN) {
			if (format == null || !format.isLegalValue(value)) {
				throw new XMLStreamException("Plain property '" + property + "' with format '" + format
					+ "' that does not accept property value '" + value + "'.");
			}
			return format.getSpecification(value);
		}
		if (!ConfigurationOverlay.isFormatted(property, value)) {
			return null;
		}
		return format.getSpecification(value);
	}

	/**
	 * Writes the given value of the given property as element replacing the base value.
	 */
	private void writeReplacement(PropertyDescriptor property, Object value) throws XMLStreamException {
		switch (property.kind()) {
			case ITEM: {
				if (value == null) {
					writeNullItem(property);
				} else {
					writeItemTag(property, property.getConfigurationAccess().getConfig(value), true);
				}
				break;
			}
			case LIST:
			case ARRAY: {
				writeStartElement(property.getPropertyName());
				writeOverride();
				List<?> list = property.kind() == PropertyKind.ARRAY ? PropertyDescriptorImpl.arrayAsList(value)
					: (List<?>) value;
				if (list != null) {
					writeCollectionContents(property, list);
				}
				getXMLWriter().writeEndElement();
				break;
			}
			case MAP: {
				writeStartElement(property.getPropertyName());
				writeOverride();
				if (value != null) {
					writeMapContents(property, (Map<?, ?>) value);
				}
				getXMLWriter().writeEndElement();
				break;
			}
			case COMPLEX: {
				writeStartElement(property.getPropertyName());
				writeOverride();
				if (value != null) {
					@SuppressWarnings("unchecked")
					ConfigurationValueBinding<Object> valueBinding = property.getValueBinding();
					valueBinding.saveConfigItem(getXMLWriter(), value);
				}
				getXMLWriter().writeEndElement();
				break;
			}
			default:
				throw new XMLStreamException("Cannot write value of property '" + property + "'.");
		}
	}

	private void writeEntries(EntriesChange change) throws XMLStreamException {
		PropertyDescriptor property = change.getProperty();
		boolean wrapped = !property.isDefaultContainer();
		if (wrapped) {
			writeStartElement(property.getPropertyName());
		}
		for (EntryChange entryChange : change.getEntries()) {
			writeEntry(property, entryChange);
		}
		if (wrapped) {
			getXMLWriter().writeEndElement();
		}
	}

	private void writeEntry(PropertyDescriptor property, EntryChange change) throws XMLStreamException {
		ConfigurationItem entry = change.getEntry();
		String tag = getElementTag(property, entry);
		writeStartElement(tag);
		writeOperation(property, change.getOperation());
		switch (change.getOperation()) {
			case REMOVE: {
				writeKey(property, change.getKey());
				break;
			}
			case ADD: {
				writePosition(property, change);
				super.writeContent(tag, property.getElementDescriptor(tag), entry);
				break;
			}
			case UPDATE: {
				writePosition(property, change);
				ConfigurationOverlay overlay = change.getOverlay();
				if (overlay == null) {
					writeOverride();
					super.writeContent(tag, property.getElementDescriptor(tag), entry);
				} else {
					writeKey(property, change.getKey());
					writeImplementationClass(property, entry);
					writeOverlayContent(overlay);
				}
				break;
			}
			default:
				throw new XMLStreamException("Unsupported entry operation: " + change.getOperation());
		}
		getXMLWriter().writeEndElement();
	}

	private void writeOperation(PropertyDescriptor property, ListOperation operation) throws XMLStreamException {
		String externalName;
		if (property.kind() == PropertyKind.MAP) {
			externalName = MapOperation.valueOf(operation.name()).getExternalName();
		} else {
			externalName = operation.getExternalName();
		}
		getXMLWriter().writeAttribute(ConfigurationSchemaConstants.CONFIG_NS,
			ConfigurationSchemaConstants.LIST_OPERATION, externalName);
	}

	private void writePosition(PropertyDescriptor property, EntryChange change) throws XMLStreamException {
		Position position = change.getPosition();
		if (position == null) {
			return;
		}
		XMLStreamWriter out = getXMLWriter();
		out.writeAttribute(ConfigurationSchemaConstants.CONFIG_NS, ConfigurationSchemaConstants.LIST_POSITION,
			position.getExternalName());
		Object reference = change.getReference();
		if (reference != null) {
			out.writeAttribute(ConfigurationSchemaConstants.CONFIG_NS,
				ConfigurationSchemaConstants.LIST_REFERENCE_ATTR_NAME, keySpecification(property, reference));
		}
	}

	private void writeKey(PropertyDescriptor property, Object key) throws XMLStreamException {
		String keyName = property.getKeyProperty().getPropertyName();
		if (ConfigurationItem.CONFIGURATION_INTERFACE_NAME.equals(keyName)) {
			getXMLWriter().writeAttribute(ConfigurationSchemaConstants.CONFIG_NS,
				ConfigurationSchemaConstants.CONFIG_INTERFACE_ATTR, keySpecification(property, key));
		} else {
			getXMLWriter().writeAttribute(keyName, keySpecification(property, key));
		}
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static String keySpecification(PropertyDescriptor property, Object key) {
		PropertyDescriptor keyProperty = property.getKeyProperty();
		if (ConfigurationItem.CONFIGURATION_INTERFACE_NAME.equals(keyProperty.getPropertyName())) {
			return ((Class<?>) key).getName();
		}
		ConfigurationValueProvider format = keyProperty.getValueProvider();
		return format.getSpecification(key);
	}

	/**
	 * Writes the implementation class of an updated entry, so that the entry is read with the
	 * type of the base entry and not with the default type of the list.
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private void writeImplementationClass(PropertyDescriptor property, ConfigurationItem entry)
			throws XMLStreamException {
		if (!(entry instanceof PolymorphicConfiguration<?>)) {
			return;
		}
		if (ScriptImplementations.isImpliedScriptElement(property, entry)) {
			return;
		}
		Class<?> implementationClass = ((PolymorphicConfiguration<?>) entry).getImplementationClass();
		if (implementationClass == null) {
			return;
		}
		PropertyDescriptor classProperty =
			entry.descriptor().getProperty(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME);
		ConfigurationValueProvider format = classProperty.getValueProvider();
		getXMLWriter().writeAttribute(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME,
			format.getSpecification(implementationClass));
	}

	@Override
	protected void writeContent(String tagName, ConfigurationDescriptor staticType, ConfigurationItem item)
			throws XMLStreamException {
		if (isReplaced(item)) {
			writeOverride();
		}
		super.writeContent(tagName, staticType, item);
	}

	@Override
	protected void writeItemTag(PropertyDescriptor property, ConfigurationItem valueConfig, boolean override)
			throws XMLStreamException {
		super.writeItemTag(property, valueConfig, override || isReplaced(valueConfig));
	}

	@Override
	protected void writeList(ConfigurationItem item, PropertyDescriptor property) throws XMLStreamException {
		super.writeList(item, property);

		Collection<?> removedKeys = _removedEntries.get(property.identifier());
		if (removedKeys == null) {
			return;
		}
		// The list is a default container, see setRemovedEntries(): its entries are written
		// directly into the element of the item, which is still open.
		String entryTag = property.getElementName(property.getDefaultDescriptor());
		for (Object key : removedKeys) {
			writeStartElement(entryTag);
			writeOperation(property, ListOperation.REMOVE);
			writeKey(property, key);
			getXMLWriter().writeEndElement();
		}
	}

	private boolean isReplaced(ConfigurationItem item) {
		return ConfigurationOverlay.isReplacedType(item, _replacedTypes);
	}

}
