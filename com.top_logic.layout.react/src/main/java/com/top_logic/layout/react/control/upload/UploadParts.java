/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.upload;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.Part;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataPart;
import com.top_logic.layout.react.DataProvider;
import com.top_logic.layout.react.control.ReactCommand;

/**
 * Converts between the parts of a multipart upload and its typed {@link UploadArguments}.
 *
 * <p>
 * A part with a {@link Part#getSubmittedFileName() file name} transmits a file, any other part a text.
 * </p>
 */
public final class UploadParts {

	/** The text part naming the control an upload is sent to. */
	public static final String CONTROL_ID_PART = DataProvider.CONTROL_ID_PARAM;

	/** The text part naming the window an upload is sent from. */
	public static final String WINDOW_NAME_PART = DataProvider.WINDOW_NAME_PARAM;

	/** The parts addressing the upload, which are no arguments of it. */
	private static final Set<String> ENVELOPE_PARTS = Set.of(CONTROL_ID_PART, WINDOW_NAME_PART);

	/** The properties describing the upload itself, none of which is transmitted as text part. */
	private static final Set<String> COMMON_PROPERTIES = Set.of(ReactCommand.ADDRESS, ReactCommand.NAME,
		ReactCommand.TARGET, UploadArguments.FILES, UploadArguments.PARAMETERS, FileRequestUploadArguments.OPENED_BY,
		ConfigurationItem.CONFIGURATION_INTERFACE_NAME);

	/**
	 * A part of an upload that no servlet container has received.
	 */
	private static final class ProvidedPart extends BinaryDataPart {

		private final String _name;

		private final String _fileName;

		private final String _contentType;

		ProvidedPart(String name, String fileName, String contentType, BinaryData data) {
			super(null, data);
			_name = name;
			_fileName = fileName;
			_contentType = contentType;
		}

		@Override
		public String getName() {
			return _name;
		}

		@Override
		public String getSubmittedFileName() {
			return _fileName;
		}

		@Override
		public String getContentType() {
			return _contentType;
		}

		@Override
		public String getHeader(String name) {
			return null;
		}

		@Override
		public Collection<String> getHeaders(String name) {
			return List.of();
		}

		@Override
		public Collection<String> getHeaderNames() {
			return List.of();
		}
	}

	private UploadParts() {
		// Static utility.
	}

	/**
	 * The given parts in a form in which each of them can be read any number of times.
	 */
	public static List<Part> rereadable(Collection<Part> parts) throws IOException {
		List<Part> result = new ArrayList<>(parts.size());
		for (Part part : parts) {
			result.add(part instanceof BinaryDataPart ? part
				: new BinaryDataPart(part, UploadSupport.toBinaryData(part)));
		}
		return result;
	}

	/**
	 * The arguments of the upload with the given parts.
	 *
	 * @param type
	 *        See {@link com.top_logic.layout.react.UploadHandler#uploadArgumentsType()}.
	 * @param parts
	 *        The parts of the upload.
	 */
	public static <A extends UploadArguments> A toArguments(Class<A> type, Collection<Part> parts)
			throws IOException {
		A result = readParameters(type, parts);
		result.setName(UploadArguments.COMMAND_NAME);
		for (Part part : parts) {
			String name = part.getName();
			if (isFile(part)) {
				UploadedFile file = TypedConfiguration.newConfigItem(UploadedFile.class);
				file.setPart(name);
				file.setContent(UploadSupport.toBinaryData(part));
				result.getFiles().add(file);
			} else if (!ENVELOPE_PARTS.contains(name) && parameterProperty(result.descriptor(), name) == null) {
				UploadParameter parameter = TypedConfiguration.newConfigItem(UploadParameter.class);
				parameter.setName(name);
				parameter.setValue(text(part));
				result.getParameters().add(parameter);
			}
		}
		return result;
	}

	/**
	 * Reads the text parts of an upload the given argument interface declares properties for.
	 *
	 * @param type
	 *        The argument interface.
	 * @param parts
	 *        The parts of the upload.
	 * @return The arguments with only those properties set.
	 */
	public static <A extends ReactCommand> A readParameters(Class<A> type, Collection<Part> parts)
			throws IOException {
		A result = TypedConfiguration.newConfigItem(type);
		for (Part part : parts) {
			if (isFile(part)) {
				continue;
			}
			String name = part.getName();
			PropertyDescriptor property = parameterProperty(result.descriptor(), name);
			if (property == null) {
				continue;
			}
			String value = text(part);
			try {
				result.update(property, property.getValueProvider().getValue(name, value));
			} catch (ConfigurationException ex) {
				throw new IllegalArgumentException("Invalid value of '" + name + "' in an upload: " + value, ex);
			}
		}
		return result;
	}

	/**
	 * The parts transmitting the given upload: its texts, followed by its files.
	 *
	 * <p>
	 * A property with its default value is not transmitted.
	 * </p>
	 */
	@SuppressWarnings("unchecked")
	public static List<Part> toParts(UploadArguments arguments) {
		List<Part> result = new ArrayList<>();
		for (PropertyDescriptor property : arguments.descriptor().getProperties()) {
			String name = property.getPropertyName();
			if (parameterProperty(arguments.descriptor(), name) == null) {
				continue;
			}
			Object value = arguments.value(property);
			if (value == null || value.equals(property.getDefaultValue())) {
				continue;
			}
			result.add(textPart(name, property.getValueProvider().getSpecification(value)));
		}
		for (UploadParameter parameter : arguments.getParameters()) {
			result.add(textPart(parameter.getName(), parameter.getValue()));
		}
		for (UploadedFile file : arguments.getFiles()) {
			BinaryData content = file.getContent();
			result.add(new ProvidedPart(file.getPart(), content.getName(), content.getContentType(), content));
		}
		return result;
	}

	private static Part textPart(String name, String value) {
		return new ProvidedPart(name, null, null,
			BinaryDataFactory.createBinaryData(value.getBytes(StandardCharsets.UTF_8)));
	}

	/**
	 * The property the text part of the given name is the value of, {@code null} if there is none.
	 */
	private static PropertyDescriptor parameterProperty(ConfigurationDescriptor descriptor, String name) {
		if (COMMON_PROPERTIES.contains(name)) {
			return null;
		}
		PropertyDescriptor property = descriptor.getProperty(name);
		return property != null && property.kind() == PropertyKind.PLAIN ? property : null;
	}

	private static boolean isFile(Part part) {
		return part.getSubmittedFileName() != null;
	}

	private static String text(Part part) throws IOException {
		return new String(part.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
	}

}
