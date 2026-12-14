/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.service.openapi.server.parameter;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.json.JSON;
import com.top_logic.service.openapi.server.parameter.ConcreteRequestParameter;
import com.top_logic.service.openapi.server.parameter.InvalidValueException;
import com.top_logic.service.openapi.server.parameter.ParameterFormat;
import com.top_logic.service.openapi.server.parameter.QueryParameter;
import com.top_logic.service.openapi.server.parameter.RequestBodyParameter;

/**
 * Test for a {@link RequestBodyParameter} in the format {@link ParameterFormat#BINARY}.
 */
public class TestBinaryRequestBody extends BasicTestCase {

	private static final String BODY = "body";

	private static final String CONTENT_TYPE_HEADER = "Content-Type";

	private static final String CONTENT_DISPOSITION_HEADER = "Content-Disposition";

	private static final String CONTENT_TYPE_ZIP = "application/zip";

	/**
	 * Bytes that are no valid UTF-8.
	 */
	private static final byte[] NON_UTF8 = { (byte) 0xFF, (byte) 0xFE, 0x00, (byte) 0x80 };

	/**
	 * The bytes of the body arrive unchanged with the content type of the request.
	 */
	public void testBytesAndContentType() throws Exception {
		BinaryData value = parseBinary(true, request(NON_UTF8, Map.of(CONTENT_TYPE_HEADER, CONTENT_TYPE_ZIP)));
		assertTrue(Arrays.equals(NON_UTF8, content(value)));
		assertEquals(NON_UTF8.length, value.getSize());
		assertEquals(CONTENT_TYPE_ZIP, value.getContentType());
		assertNull(value.getName());
	}

	/**
	 * Without content type, the value has the content type <code>application/octet-stream</code>.
	 */
	public void testMissingContentType() throws Exception {
		BinaryData value = parseBinary(true, request(NON_UTF8, Map.of()));
		assertTrue(Arrays.equals(NON_UTF8, content(value)));
		assertEquals(BinaryData.CONTENT_TYPE_OCTET_STREAM, value.getContentType());
	}

	/**
	 * The value has the file name of a <code>Content-Disposition</code> header.
	 */
	public void testFileName() throws Exception {
		BinaryData value = parseBinary(true, request(NON_UTF8, Map.of(
			CONTENT_TYPE_HEADER, CONTENT_TYPE_ZIP,
			CONTENT_DISPOSITION_HEADER, "attachment; filename=\"a.zip\"")));
		assertEquals("a.zip", value.getName());
		assertEquals(CONTENT_TYPE_ZIP, value.getContentType());
	}

	/**
	 * An invalid <code>Content-Disposition</code> header is reported as invalid request.
	 */
	public void testInvalidContentDisposition() throws Exception {
		try {
			parseBinary(true, request(NON_UTF8, Map.of(CONTENT_DISPOSITION_HEADER, "attachment; filename=\"a.zip")));
			fail("Invalid content disposition expected.");
		} catch (InvalidValueException ex) {
			assertContains("Invalid content disposition", ex.getMessage());
		}
	}

	/**
	 * An empty body of a mandatory parameter is reported as missing value.
	 */
	public void testEmptyMandatoryBody() throws Exception {
		try {
			parse(binaryBody(true), request(new byte[0], Map.of(CONTENT_TYPE_HEADER, CONTENT_TYPE_ZIP)));
			fail("Missing value expected.");
		} catch (InvalidValueException ex) {
			assertEquals("Parameter '" + BODY + "' is mandatory but no value is given.", ex.getMessage());
		}
	}

	/**
	 * An empty body of an optional parameter has no value.
	 */
	public void testEmptyOptionalBody() throws Exception {
		Map<String, Object> arguments =
			parse(binaryBody(false), request(new byte[0], Map.of(CONTENT_TYPE_HEADER, CONTENT_TYPE_ZIP)));
		assertNull(arguments.get(BODY));
		assertFalse(arguments.containsKey(BODY));
	}

	/**
	 * A body in the format {@link ParameterFormat#OBJECT} is parsed as JSON.
	 */
	public void testJsonBody() throws Exception {
		RequestBodyParameter.Config config = body(ParameterFormat.OBJECT, true);
		String json = "{\"name\": \"tl\"}";
		Map<String, Object> arguments = parse(config, request(json.getBytes(StandardCharsets.UTF_8),
			Map.of(CONTENT_TYPE_HEADER, "application/json")));
		assertEquals(JSON.fromString(json), arguments.get(BODY));
	}

	/**
	 * A body in the format {@link ParameterFormat#STRING} is passed as text.
	 */
	public void testTextBody() throws Exception {
		RequestBodyParameter.Config config = body(ParameterFormat.STRING, true);
		Map<String, Object> arguments = parse(config, request("Hello äöü".getBytes(StandardCharsets.UTF_8),
			Map.of(CONTENT_TYPE_HEADER, "text/plain; charset=utf-8")));
		assertEquals("Hello äöü", arguments.get(BODY));
	}

	/**
	 * A parameter that is no body cannot be binary.
	 */
	public void testBinaryQueryParameter() throws Exception {
		QueryParameter.Config config = TypedConfiguration.newConfigItem(QueryParameter.Config.class);
		config.setName("data");
		config.setFormat(ParameterFormat.BINARY);
		try {
			parse(config, request(new byte[0], Map.of(), Map.of("data", "abc")));
			fail("Invalid parameter expected.");
		} catch (InvalidValueException ex) {
			assertContains("'data'", ex.getMessage());
		}
	}

	private static BinaryData parseBinary(boolean required, HttpServletRequest request)
			throws InvalidValueException {
		Object value = parse(binaryBody(required), request).get(BODY);
		assertInstanceof(value, BinaryData.class);
		return (BinaryData) value;
	}

	private static byte[] content(BinaryData data) throws IOException {
		try (InputStream in = data.getStream()) {
			return StreamUtilities.readStreamContents(in);
		}
	}

	private static Map<String, Object> parse(ConcreteRequestParameter.Config<?> config, HttpServletRequest request)
			throws InvalidValueException {
		ConcreteRequestParameter<?> parameter = TypedConfigUtil.createInstance(config);
		Map<String, Object> arguments = new HashMap<>();
		parameter.parse(arguments, request, Collections.emptyMap());
		return arguments;
	}

	private static RequestBodyParameter.Config binaryBody(boolean required) {
		return body(ParameterFormat.BINARY, required);
	}

	private static RequestBodyParameter.Config body(ParameterFormat format, boolean required) {
		RequestBodyParameter.Config config = TypedConfiguration.newConfigItem(RequestBodyParameter.Config.class);
		config.setName(BODY);
		config.setFormat(format);
		config.setRequired(required);
		return config;
	}

	private static HttpServletRequest request(byte[] body, Map<String, String> headers) {
		return request(body, headers, Map.of());
	}

	/**
	 * A {@link HttpServletRequest} with the given body, headers and query parameters.
	 */
	private static HttpServletRequest request(byte[] body, Map<String, String> headers,
			Map<String, String> parameters) {
		return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> {
				switch (method.getName()) {
					case "getInputStream":
						return new BytesInputStream(body);
					case "getReader":
						return new BufferedReader(
							new InputStreamReader(new ByteArrayInputStream(body), StandardCharsets.UTF_8));
					case "getContentType":
						return headers.get(CONTENT_TYPE_HEADER);
					case "getHeader":
						return headers.get(args[0]);
					case "getCharacterEncoding":
						return "utf-8";
					case "getParameter":
						return parameters.get(args[0]);
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	/**
	 * {@link ServletInputStream} reading from a byte array.
	 */
	private static class BytesInputStream extends ServletInputStream {

		private final ByteArrayInputStream _in;

		BytesInputStream(byte[] bytes) {
			_in = new ByteArrayInputStream(bytes);
		}

		@Override
		public int read() {
			return _in.read();
		}

		@Override
		public int read(byte[] b, int off, int len) {
			return _in.read(b, off, len);
		}

		@Override
		public boolean isFinished() {
			return _in.available() == 0;
		}

		@Override
		public boolean isReady() {
			return true;
		}

		@Override
		public void setReadListener(ReadListener readListener) {
			throw new UnsupportedOperationException();
		}
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(new TestSuite(TestBinaryRequestBody.class));
	}
}
