/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.parameter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.activation.MimeType;
import jakarta.activation.MimeTypeParseException;
import jakarta.mail.internet.ContentDisposition;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.fileupload2.core.MultipartInput;
import org.apache.commons.fileupload2.core.MultipartInput.MalformedStreamException;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyInitializer;
import com.top_logic.basic.config.annotation.Derived;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.ValueInitializer;
import com.top_logic.basic.config.json.JsonUtilities;
import com.top_logic.basic.config.order.DisplayInherited;
import com.top_logic.basic.config.order.DisplayInherited.DisplayStrategy;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.func.misc.AlwaysFalse;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.ByteArrayStream;
import com.top_logic.basic.io.binary.InMemoryBinaryData;
import com.top_logic.basic.json.JSON;
import com.top_logic.service.openapi.common.conf.HttpMethod;
import com.top_logic.service.openapi.common.document.ParameterLocation;
import com.top_logic.service.openapi.common.layout.WithMultiPartBodyTransferType;
import com.top_logic.service.openapi.server.schema.JsonSchemaCompiler;
import com.top_logic.service.openapi.server.schema.JsonSchemaValidator;
import com.top_logic.util.error.TopLogicException;

/**
 * Interprets the request multipart body as parameter.
 * 
 * <p>
 * This allows to read the resource contents e.g. in a {@link HttpMethod#PUT} request from the
 * method body.
 * </p>
 * 
 * @see RequestBodyParameter
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@ParameterUsedIn(ParameterLocation.QUERY)
public class MultiPartBodyParameter extends ConcreteRequestParameter<MultiPartBodyParameter.Config> {

	private static final String CONTENT_DISPOSITION_NAME_PARAM = "name";

	private static final String CONTENT_DISPOSITION_FILENAME_PARAM = "filename";

	private static final MimeType MIME_TYPE_ANY_TEXT;

	private static final MimeType MIME_TYPE_JSON;
	static {
		try {
			MIME_TYPE_ANY_TEXT = new MimeType("text/*");
			MIME_TYPE_JSON = new MimeType(JsonUtilities.JSON_CONTENT_TYPE);
		} catch (MimeTypeParseException ex) {
			throw new UnreachableAssertion(ex);
		}
	}

	private static final String CONTENT_TYPE_HEADER = "Content-Type";

	/**
	 * Header of a request or of a part of a multi-part body that may name the file its content
	 * comes from.
	 * 
	 * @see #fileName(String)
	 */
	static final String CONTENT_DISPOSITION_HEADER = "Content-Disposition";

	private static final String FORM_DATA_DISPOSITION = "form-data";

	private static final Pattern HEADER = Pattern.compile("([^:]*):\\s*(.*)\\R?");

	/**
	 * Configuration options for {@link MultiPartBodyParameter}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	@DisplayOrder({
		Config.NAME_ATTRIBUTE,
		Config.VARIABLE_NAME,
		Config.DESCRIPTION,
		Config.PARTS,
		Config.TRANSFER_TYPE,
		Config.REQUIRED,
	})
	@DisplayInherited(DisplayStrategy.IGNORE)
	@TagName("multipart-request-body")
	public interface Config
			extends ConcreteRequestParameter.Config<MultiPartBodyParameter>, WithMultiPartBodyTransferType {

		/** @see com.top_logic.basic.reflect.DefaultMethodInvoker */
		Lookup LOOKUP = MethodHandles.lookup();

		/**
		 * Configuration name of the value {@link #getParts()}.
		 */
		String PARTS = "parts";

		/**
		 * The name of the {@link MultiPartBodyParameter} is the name of the variable to access all
		 * parts of the body, unless a separate variable name is given. It is possible to access
		 * both the declared parts and the undeclared parts.
		 * 
		 * <p>
		 * The value is a mapping from the field name in the body request to the value of the field.
		 * </p>
		 */
		@Override
		@ValueInitializer(BodyNameInitializer.class)
		String getName();

		/**
		 * There is only one body.
		 */
		@Override
		@Hidden
		@Derived(fun = AlwaysFalse.class, args = {})
		boolean isMultiple();

		@Override
		default boolean isBodyParameter() {
			return true;
		}

		/**
		 * The variable of the whole body followed by the variables of the declared
		 * {@link #getParts() parts}.
		 */
		@Override
		default List<String> scriptVariableNames() {
			Map<String, BodyPart> parts = getParts();
			if (parts.isEmpty()) {
				return ConcreteRequestParameter.Config.super.scriptVariableNames();
			}
			List<String> result = new ArrayList<>(parts.size() + 1);
			result.add(effectiveVariableName());
			for (BodyPart part : parts.values()) {
				result.add(part.effectiveVariableName());
			}
			return result;
		}

		/**
		 * The parts that are allowed for this {@link MultiPartBodyParameter}.
		 */
		@Name(PARTS)
		@Key(BodyPart.NAME_ATTRIBUTE)
		Map<String, BodyPart> getParts();

		/**
		 * Initializer for the name of a {@link MultiPartBodyParameter}.
		 * 
		 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
		 */
		public class BodyNameInitializer implements PropertyInitializer {

			@Override
			public Object getInitialValue(PropertyDescriptor property) {
				return "body";
			}

		}

	}

	/**
	 * Part configuration for {@link MultiPartBodyParameter}.
	 * 
	 * <p>
	 * A {@link BodyPart} defines the name of the field that can be contained in a
	 * multipart/form-data request, whether the field is mandatory, and the format which the content
	 * must have.
	 * </p>
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface BodyPart extends ParameterConfiguration {

		/**
		 * The name of the field in the request body.
		 * 
		 * <p>
		 * Unless a separate variable name is given, it is also the name of the variable to access
		 * the field value in the service method implementation.
		 * </p>
		 */
		@Override
		String getName();

	}

	/**
	 * Validators for the values of the {@link Config#getParts() parts} indexed by the part name.
	 * Parts without validation are not contained.
	 */
	private Map<String, JsonSchemaValidator> _partValidators = Collections.emptyMap();

	/**
	 * Creates a {@link MultiPartBodyParameter} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public MultiPartBodyParameter(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * Compiles the schemas of the {@link Config#getParts() parts} in addition to the own schema.
	 */
	@Override
	public void compileSchemas(JsonSchemaCompiler compiler) throws TopLogicException {
		super.compileSchemas(compiler);

		Map<String, JsonSchemaValidator> partValidators = new HashMap<>();
		for (BodyPart part : getConfig().getParts().values()) {
			JsonSchemaValidator validator;
			try {
				validator = compileSchema(compiler, part);
			} catch (TopLogicException ex) {
				throw new TopLogicException(I18NConstants.ERROR_INVALID_PART_SCHEMA__PART.fill(part.getName()), ex);
			}
			if (validator != null) {
				partValidators.put(part.getName(), validator);
			}
		}
		_partValidators = partValidators;
	}

	@Override
	public void parse(Map<String, Object> parameters, HttpServletRequest req, Map<String, String> parametersRaw)
			throws InvalidValueException {
		Map<?, ?> value = getValue(req, parametersRaw);
		if (value.isEmpty()) {
			checkNonMandatory(getConfig());
		}
		parameters.put(getVariableName(), value);
		for (ParameterConfiguration part : parts().values()) {
			String partName = part.getName();
			Object partValue = value.get(partName);
			if (partValue == null) {
				checkNonMandatory(part);
			}
			if (part.isMultiple()) {
				if (partValue == null) {
					partValue = new MultipleParameterValues();
				}
				assert partValue instanceof MultipleParameterValues : "#getValue(...) ensures that the value is a MultipleParameterValues";
			} else {
				if (partValue instanceof MultipleParameterValues) {
					throw new InvalidValueException(
						"Received multiple values for single parameter '" + partName + "'.");
				}
			}
			parameters.put(part.effectiveVariableName(), partValue);
		}
	}

	private Map<String, ? extends ParameterConfiguration> parts() {
		return getConfig().getParts();
	}

	@Override
	protected Map<?, ?> getValue(HttpServletRequest req, Map<String, String> parametersRaw)
			throws InvalidValueException {
		try {
			switch (getConfig().getTransferType()) {
				case URL_ENCODED: {
					return parseURLEncodedData(req);
				}
				case FORM_DATA: {
					return parseMultiPartFormData(req);
				}
			}
			throw new UnreachableAssertion("Uncovered case: " + getConfig().getTransferType());
		} catch (IOException ex) {
			throw new InvalidValueException("Unable to read content from stream.", ex);
		}
		
	}

	private Map<?, ?> parseURLEncodedData(HttpServletRequest req) throws InvalidValueException, IOException {
		Charset characterEncoding = Charset.forName(req.getCharacterEncoding());
		Map<String, Object> values = new HashMap<>();
		StringBuilder name = new StringBuilder();
		StringBuilder value = new StringBuilder();
		boolean nameProcessing = true;
		try (BufferedReader reader = req.getReader()) {
			while (true) {
				int current = reader.read();
				if (current == -1) {
					break;
				}
				char c = (char) current;
				if (nameProcessing) {
					switch (c) {
						case '&': {
							throw new InvalidValueException(
								"Invalid URL encoded data: Unexpected character '&' when processing name '" + name
										+ "'.");
						}
						case '=': {
							nameProcessing = false;
							break;
						}
						default: {
							name.append(c);
							break;
						}
					}
				} else {
					switch (c) {
						case '&': {
							addEncodedValue(values, name.toString(), value.toString(), characterEncoding);
							name.setLength(0);
							value.setLength(0);
							nameProcessing = true;
							break;
						}
						case '=': {
							throw new InvalidValueException(
								"Invalid URL encoded data: Unexpected character '=' when processing value '" + value
										+ "' for name '" + name
										+ "'.");
						}
						default: {
							value.append(c);
							break;
						}
					}
				}
			}
			if (!nameProcessing) {
				addEncodedValue(values, name.toString(), value.toString(), characterEncoding);
			} else if (name.length() > 0) {
				throw new InvalidValueException("Missing value for name: " + name);
			}
		}
		return values;
	}

	private void addEncodedValue(Map<String, Object> values, String name, String value, Charset encoding)
			throws InvalidValueException {
		String decodedValue;
		try {
			decodedValue = URLDecoder.decode(value, encoding);
		} catch (IllegalArgumentException ex) {
			// Illegal strings are encountered.
			throw new InvalidValueException("Illegal URL encoded value: " + value, ex);
		}
		BodyPart bodyPart = getConfig().getParts().get(name);
		if (bodyPart == null) {
			addValue(values, name, decodedValue, false);
		} else {
			ParameterFormat format = bodyPart.getFormat();
			addValue(values, name, parse(decodedValue, format, name, _partValidators.get(name)),
				bodyPart.isMultiple());
		}
	}

	private Map<?, ?> parseMultiPartFormData(HttpServletRequest req) throws IOException, InvalidValueException {
		String characterEncoding = req.getCharacterEncoding();
		Map<String, Object> values = new HashMap<>();
		try {
			MultipartInput multipartStream = parseMultipartBody(req, characterEncoding);
			boolean nextPart = multipartStream.skipPreamble();
			while (nextPart) {
				addValue(values, multipartStream, characterEncoding);
				nextPart = multipartStream.readBoundary();
			}
		} catch (RuntimeException | InvalidValueException e) {
			throw e;
		}
		return values;
	}

	private void addValue(Map<String, Object> values, MultipartInput stream, String defaultEncoding)
			throws IOException, InvalidValueException {
		String sContentDisposition = StringServices.EMPTY_STRING;
		String contentType = StringServices.EMPTY_STRING;
		String headers = stream.readHeaders();
		Matcher headerMatcher = HEADER.matcher(headers);
		while (headerMatcher.find()) {
			String headerName = headerMatcher.group(1);
			if (headerName.equalsIgnoreCase(CONTENT_DISPOSITION_HEADER)) {
				sContentDisposition = headerMatcher.group(2);
			} else if (headerName.equalsIgnoreCase(CONTENT_TYPE_HEADER)) {
				contentType = headerMatcher.group(2);
			}
		}
		if (sContentDisposition.isEmpty()) {
			throw new InvalidValueException(
				"Missing header '" + CONTENT_DISPOSITION_HEADER + "' for multi-part request.");
		}
		ContentDisposition contentDisposition = parseContentDisposition(sContentDisposition);

		if (!FORM_DATA_DISPOSITION.equals(contentDisposition.getDisposition())) {
			throw new InvalidValueException("Expected content disposition '" + FORM_DATA_DISPOSITION + "' but got "
					+ contentDisposition.getDisposition());
		}
		String fieldName = contentDisposition.getParameter(CONTENT_DISPOSITION_NAME_PARAM);
		if (fieldName == null) {
			throw new InvalidValueException("Missing parameter '" + CONTENT_DISPOSITION_NAME_PARAM
					+ "' in content disposition header:  " + sContentDisposition);
		}
		ParameterConfiguration bodyPartDefinition = parts().get(fieldName);
		if (bodyPartDefinition == null) {
			// Unspecified content.
			Object value;
			if (contentType.isEmpty()) {
				value = readBinary(stream, fileName(contentDisposition), BinaryData.CONTENT_TYPE_OCTET_STREAM);
			} else {
				MimeType mimeType = parseMimeType(contentType);
				String charSet = mimeType.getParameter("charset");
				if (charSet == null) {
					charSet = defaultEncoding;
				}
				if (MIME_TYPE_ANY_TEXT.match(mimeType)) {
					value = readString(stream, charSet);
				} else if (MIME_TYPE_JSON.match(mimeType)) {
					String stringValue = readString(stream, charSet);
					try {
						value = JSON.fromString(stringValue);
					} catch (com.top_logic.basic.json.JSON.ParseException ex) {
						throw new InvalidValueException("Invalid JSON value: " + stringValue, ex);
					}
				} else {
					value = readBinary(stream, fileName(contentDisposition), mimeType.getBaseType());
				}
			}
			addValue(values, fieldName, value, false);
		} else {
			Object value;
			if (bodyPartDefinition.getFormat() == ParameterFormat.BINARY) {
				if (contentType.isEmpty()) {
					value = readBinary(stream, fileName(contentDisposition), BinaryData.CONTENT_TYPE_OCTET_STREAM);
				} else {
					MimeType mimeType = parseMimeType(contentType);
					String charSet = mimeType.getParameter("charset");
					if (charSet == null) {
						charSet = defaultEncoding;
					}
					value = readBinary(stream, fileName(contentDisposition), mimeType.getBaseType());
				}
			} else {
				String charSet;
				if (contentType.isEmpty()) {
					charSet = defaultEncoding;
				} else {
					MimeType mimeType = parseMimeType(contentType);
					charSet = mimeType.getParameter("charset");
					if (charSet == null) {
						charSet = defaultEncoding;
					}
				}
				/* ParameterFormat#BINARY is handled above. */
				ParameterFormat format = bodyPartDefinition.getFormat();
				String partName = bodyPartDefinition.getName();
				value = parse(readString(stream, charSet), format, partName, _partValidators.get(partName));
			}
			addValue(values, fieldName, value, bodyPartDefinition.isMultiple());
		}

	}

	private void addValue(Map<String, Object> values, String fieldName, Object value, boolean forceListValue) {
		Object knownFieldValue = values.get(fieldName);
		if (knownFieldValue != null || values.containsKey(fieldName)) {
			if (knownFieldValue instanceof MultipleParameterValues) {
				((MultipleParameterValues) knownFieldValue).add(value);
			} else {
				values.put(fieldName, MultipleParameterValues.create(knownFieldValue, value));
			}
		} else if (forceListValue) {
			values.put(fieldName, MultipleParameterValues.create(value));
		} else {
			values.put(fieldName, value);
		}
	}

	/**
	 * The file name given in a {@link #CONTENT_DISPOSITION_HEADER} value.
	 *
	 * @param contentDisposition
	 *        The value of a {@link #CONTENT_DISPOSITION_HEADER}, <code>null</code> or empty if the
	 *        header is not given.
	 * @return The file name, <code>null</code> if the header is not given or names no file.
	 * @throws InvalidValueException
	 *         If the header value cannot be parsed.
	 */
	static String fileName(String contentDisposition) throws InvalidValueException {
		if (StringServices.isEmpty(contentDisposition)) {
			return null;
		}
		return fileName(parseContentDisposition(contentDisposition));
	}

	private static ContentDisposition parseContentDisposition(String contentDisposition)
			throws InvalidValueException {
		try {
			return new ContentDisposition(contentDisposition);
		} catch (jakarta.mail.internet.ParseException ex) {
			throw new InvalidValueException("Invalid content disposition: " + contentDisposition, ex);
		}
	}

	private static String fileName(ContentDisposition contentDisposition) {
		return contentDisposition.getParameter(CONTENT_DISPOSITION_FILENAME_PARAM);
	}

	private String readString(MultipartInput stream, String charSet)
			throws MalformedStreamException, IOException, UnsupportedEncodingException {
		ByteArrayStream out = new ByteArrayStream();
		stream.readBodyData(out);
		String value;
		if (charSet == null) {
			value = new String(out.getOrginalByteBuffer(), 0, out.size());
		} else {
			value = new String(out.getOrginalByteBuffer(), 0, out.size(), charSet);
		}
		return value;
	}

	private ByteArrayStream readBinary(MultipartInput stream, String name, String contentType)
			throws MalformedStreamException, IOException {
		ByteArrayStream content;
		if (name == null) {
			content = new ByteArrayStream();
		} else {
			content = new InMemoryBinaryData(contentType, name);
		}
		stream.readBodyData(content);
		return content;
	}

	private MultipartInput parseMultipartBody(HttpServletRequest req, String characterEncoding)
			throws IOException, InvalidValueException {
		String contentType = req.getContentType();
		MimeType mimeType = parseMimeType(contentType);
		return new MultipartInput.Builder()
			.setInputStream(req.getInputStream())
			.setBoundary(getBoundary(mimeType, characterEncoding))
			.get();
	}

	private MimeType parseMimeType(String contentType) throws InvalidValueException {
		MimeType mimeType;
		try {
			mimeType = new MimeType(contentType);
		} catch (MimeTypeParseException ex) {
			throw new InvalidValueException("Invalid mime type: " + contentType, ex);
		}
		return mimeType;
	}

	private byte[] getBoundary(MimeType mimeType, String characterEncoding)
			throws UnsupportedEncodingException, InvalidValueException {
		String boundaryParam = mimeType.getParameter("boundary");
		if (boundaryParam == null) {
			throw new InvalidValueException("Missing boundary in mime type: " + mimeType);
		}
		byte[] boundary;
		if (characterEncoding != null) {
			boundary = boundaryParam.getBytes(characterEncoding);
		} else {
			boundary = boundaryParam.getBytes();
		}
		return boundary;
	}

	/**
	 * Special {@link ArrayList} extension to determine multiple values for a field name.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	private static class MultipleParameterValues extends ArrayList<Object> {

		public static MultipleParameterValues create(Object o1) {
			MultipleParameterValues multipleParameterValues = new MultipleParameterValues();
			multipleParameterValues.add(o1);
			return multipleParameterValues;
		}

		public static MultipleParameterValues create(Object o1, Object o2) {
			MultipleParameterValues multipleParameterValues = new MultipleParameterValues();
			multipleParameterValues.add(o1);
			multipleParameterValues.add(o2);
			return multipleParameterValues;
		}
	}
}
