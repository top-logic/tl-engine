/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.service.openapi.server.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.json.JsonUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResKey;
import com.top_logic.service.openapi.common.OpenAPIConstants;
import com.top_logic.service.openapi.server.OpenApiServer;
import com.top_logic.service.openapi.server.conf.OperationByMethod;
import com.top_logic.service.openapi.server.layout.I18NConstants;
import com.top_logic.service.openapi.server.parameter.ConcreteRequestParameter;
import com.top_logic.service.openapi.server.parameter.ParameterFormat;
import com.top_logic.service.openapi.server.parameter.RequestBodyParameter;

/**
 * Test for the transport of a {@link RequestBodyParameter} in the format
 * {@link ParameterFormat#BINARY} through an <i>OpenAPI</i> document.
 */
public class TestOpenAPIBinaryBodyRoundTrip extends BasicTestCase {

	private static final String BODY = "requestBody";

	/**
	 * A binary body is exported as <code>application/octet-stream</code> with a binary string
	 * schema and imported with the same configuration.
	 */
	public void testRoundTrip() throws Exception {
		OpenApiServer.Config<?> server = TestOpenAPIVariableNameRoundTrip.server();
		OperationByMethod operation = TestOpenAPIVariableNameRoundTrip.operation(server);
		RequestBodyParameter.Config body = TypedConfiguration.newConfigItem(RequestBodyParameter.Config.class);
		body.setName(BODY);
		body.setFormat(ParameterFormat.BINARY);
		body.setRequired(true);
		body.setDescription("The archive to upload.");
		operation.getParameters().add(body);

		String json = TestOpenAPIVariableNameRoundTrip.export(server);
		Map<?, ?> content = (Map<?, ?>) path(JSON.fromString(json),
			"paths", TestOpenAPIVariableNameRoundTrip.PATH, "post", "requestBody", "content");
		assertEquals(1, content.size());
		Map<?, ?> schema = (Map<?, ?>) path(content, BinaryData.CONTENT_TYPE_OCTET_STREAM, "schema");
		assertEquals("string", schema.get("type"));
		assertEquals("binary", schema.get("format"));

		ConcreteRequestParameter.Config<?> imported = importedBody(json);
		assertInstanceof(imported, RequestBodyParameter.Config.class);
		assertEquals(body.getFormat(), imported.getFormat());
		assertEquals(body.getRequired(), imported.getRequired());
		assertEquals(body.getDescription(), imported.getDescription());
		assertEquals(body.getSchema(), imported.getSchema());
		assertEquals(body.getExample(), imported.getExample());
		assertEquals(body.getVariableName(), imported.getVariableName());
	}

	/**
	 * A body of any media type with a binary string schema is imported as binary body.
	 */
	public void testImportForeignBinaryBody() throws ConfigurationException {
		String json = foreignDocument("application/zip", "{\"type\": \"string\", \"format\": \"binary\"}");

		ConcreteRequestParameter.Config<?> imported = importedBody(json);
		assertInstanceof(imported, RequestBodyParameter.Config.class);
		assertEquals(ParameterFormat.BINARY, imported.getFormat());
		assertFalse(imported.getRequired());
	}

	/**
	 * A body of a media type that is not supported is reported with the supported media types.
	 */
	public void testUnsupportedMediaType() throws ConfigurationException {
		String json = foreignDocument("application/xml", "{\"type\": \"object\"}");

		List<ResKey> warnings = new ArrayList<>();
		TestOpenAPIVariableNameRoundTrip.importedOperation(TestOpenAPIVariableNameRoundTrip.parse(json), warnings);

		assertEquals(1, warnings.size());
		ResKey warning = warnings.get(0);
		assertEquals(I18NConstants.UNSUPPORTED_BODY_TYPES__PATH_UNSUPPORTED_SUPPORTED, warning.plain());
		Object[] arguments = warning.arguments();
		assertEquals(List.of("application/xml"), arguments[1]);
		assertEquals(List.of(
			OpenAPIConstants.MULTIPART_FORM_DATA_CONTENT_TYPE,
			OpenAPIConstants.APPLICATION_URL_ENCODED_CONTENT_TYPE,
			JsonUtilities.JSON_CONTENT_TYPE), arguments[2]);
	}

	private static String foreignDocument(String mediaType, String schema) {
		return "{"
			+ "\"openapi\": \"3.0.3\","
			+ "\"info\": {\"title\": \"Foreign\", \"version\": \"1.0\"},"
			+ "\"paths\": {\"" + TestOpenAPIVariableNameRoundTrip.PATH + "\": {\"post\": {"
			+ "  \"requestBody\": {\"content\": {\"" + mediaType + "\": {\"schema\": " + schema + "}}},"
			+ "  \"responses\": {\"200\": {\"description\": \"OK\"}}"
			+ "}}}"
			+ "}";
	}

	private static ConcreteRequestParameter.Config<?> importedBody(String json) throws ConfigurationException {
		OperationByMethod operation =
			TestOpenAPIVariableNameRoundTrip.importedOperation(TestOpenAPIVariableNameRoundTrip.parse(json));
		return TestOpenAPIVariableNameRoundTrip.parameter(operation, BODY);
	}

	private static Object path(Object json, String... keys) {
		Object result = json;
		for (String key : keys) {
			assertInstanceof(result, Map.class);
			result = ((Map<?, ?>) result).get(key);
			assertNotNull("Missing '" + key + "'.", result);
		}
		return result;
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(new TestSuite(TestOpenAPIBinaryBodyRoundTrip.class));
	}
}
