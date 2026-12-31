/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config;

import java.io.Writer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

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
 * ({@link ConfigurationSchemaConstants#LIST_OPERATION}) {@link ListOperation#ADD_OR_UPDATE} with its
 * complete content if it is not part of the base, {@link ListOperation#UPDATE} with its key and changed properties only (or completely
 * and marked with {@link ConfigurationSchemaConstants#CONFIG_OVERLOADING_OVERRIDE} if it replaces
 * the base entry), or {@link ListOperation#REMOVE} with its key only. A moved or inserted list
 * entry states its position ({@link ConfigurationSchemaConstants#LIST_POSITION},
 * {@link ConfigurationSchemaConstants#LIST_REFERENCE_ATTR_NAME}).</li>
 * </ul>
 *
 * <p>
 * The base an overlay is applied to may differ from the one it was created for, e.g. after an
 * application is updated. The two operations react differently:
 * </p>
 * <ul>
 * <li>An added entry that has become part of the base is no conflict: the added entry is merged into
 * the one of the base. Its values win, values it leaves at their default are those of the base, and
 * the entries of its own keyed lists are combined with those of the base. It takes the position the
 * overlay states, or keeps the one of the base if the overlay states none.</li>
 * <li>An updated entry that is no longer part of the base is an error. The overlay only holds the
 * changed properties: creating the entry from them would hide that the rest of it is lost.</li>
 * </ul>
 *
 * @see #writeOverlay(String, ConfigurationOverlay)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ConfigurationOverlayWriter extends ConfigurationWriter {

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
		writeOperation(property, writtenOperation(change));
		switch (change.getOperation()) {
			case REMOVE: {
				writeKey(property, change.getKey());
				break;
			}
			case ADD: {
				writePosition(property, change);
				writeEntryContent(property, tag, entry);
				break;
			}
			case UPDATE: {
				writePosition(property, change);
				ConfigurationOverlay overlay = change.getOverlay();
				if (overlay == null) {
					writeOverride();
					writeEntryContent(property, tag, entry);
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

	/**
	 * The operation to write for the given change.
	 *
	 * <p>
	 * An added entry may have become part of the base when the overlay is read, which
	 * {@link ListOperation#ADD} would reject.
	 * </p>
	 */
	private static ListOperation writtenOperation(EntryChange change) {
		ListOperation operation = change.getOperation();
		return operation == ListOperation.ADD ? ListOperation.ADD_OR_UPDATE : operation;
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

}
