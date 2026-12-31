/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.layout;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.message.BasicClassicHttpRequest;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.json.JsonConfigurationReader;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.character.StringContent;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.service.openapi.client.registry.AbstractClientFunctionTest;
import com.top_logic.service.openapi.client.registry.ServiceMethodRegistry;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;
import com.top_logic.service.openapi.client.registry.conf.ParameterDefinition;
import com.top_logic.service.openapi.client.registry.impl.call.Call;
import com.top_logic.service.openapi.client.registry.impl.call.CallBuilder;
import com.top_logic.service.openapi.client.registry.impl.call.CallBuilderFactory;
import com.top_logic.service.openapi.client.registry.impl.call.MethodSpec;
import com.top_logic.service.openapi.client.registry.impl.call.request.JSONRequestBody;
import com.top_logic.service.openapi.client.registry.impl.call.request.MultiPartRequestBody;
import com.top_logic.service.openapi.client.registry.impl.call.request.MultiPartRequestBody.MultiPartContent;
import com.top_logic.service.openapi.client.registry.impl.call.uri.QueryArgument;
import com.top_logic.service.openapi.client.registry.impl.call.uri.UriBuilder;
import com.top_logic.service.openapi.client.registry.impl.value.ComputedValue;
import com.top_logic.service.openapi.common.document.OpenapiDocument;

/**
 * Test of {@link ImportOpenAPIClient#importDocument}: the scripts of the imported methods read the
 * parameters the import created.
 */
public class TestImportOpenAPIClient extends AbstractClientFunctionTest {

	private static final String BASE_URL = "http://localhost/api";

	private static final String UPLOAD = "upload";

	private static final String SEND = "send";

	private static final String SEND_BYTES = "sendBytes";

	private static final String FIND = "find";

	private static final String FILE_NAME = "file-name";

	private static final String DATA = "data";

	private static final String NAME = "name";

	private static final String DOCUMENT = "{"
		+ "\"openapi\": \"3.0.3\","
		+ "\"info\": {\"title\": \"Imported\", \"version\": \"1.0\"},"
		+ "\"servers\": [{\"url\": \"" + BASE_URL + "\"}],"
		+ "\"paths\": {"
		+ "\"/upload\": {\"post\": {"
		+ "  \"operationId\": \"" + UPLOAD + "\","
		+ "  \"parameters\": ["
		+ "    {\"name\": \"" + NAME + "\", \"in\": \"query\", \"schema\": {\"type\": \"string\"}}"
		+ "  ],"
		+ "  \"requestBody\": {\"content\": {\"multipart/form-data\": {\"schema\": {"
		+ "    \"type\": \"object\","
		+ "    \"properties\": {"
		+ "      \"" + FILE_NAME + "\": {\"type\": \"string\"},"
		+ "      \"" + DATA + "\": {\"type\": \"string\", \"format\": \"byte\"},"
		+ "      \"" + NAME + "\": {\"type\": \"string\"}"
		+ "    }"
		+ "  }}}},"
		+ "  \"responses\": {\"200\": {\"description\": \"OK\"}}"
		+ "}},"
		+ "\"/send\": {\"post\": {"
		+ "  \"operationId\": \"" + SEND + "\","
		+ "  \"requestBody\": {\"content\": {\"application/json\": {\"schema\": {\"type\": \"object\"}}}},"
		+ "  \"responses\": {\"200\": {\"description\": \"OK\"}}"
		+ "}},"
		+ "\"/sendBytes\": {\"post\": {"
		+ "  \"operationId\": \"" + SEND_BYTES + "\","
		+ "  \"requestBody\": {\"content\": {\"application/json\": {\"schema\":"
		+ "    {\"type\": \"string\", \"format\": \"byte\"}}}},"
		+ "  \"responses\": {\"200\": {\"description\": \"OK\"}}"
		+ "}},"
		+ "\"/find\": {\"get\": {"
		+ "  \"operationId\": \"" + FIND + "\","
		+ "  \"parameters\": ["
		+ "    {\"name\": \"key\", \"in\": \"query\", \"schema\": {\"type\": \"string\", \"format\": \"byte\"}}"
		+ "  ],"
		+ "  \"responses\": {\"200\": {\"description\": \"OK\"}}"
		+ "}}"
		+ "}"
		+ "}";

	private ServiceMethodRegistry.Config<?> _imported;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		ImportOpenAPIClient importer = new ImportOpenAPIClient(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			TypedConfiguration.newConfigItem(ImportOpenAPIClient.Config.class));
		_imported = TypedConfiguration.newConfigItem(ServiceMethodRegistry.Config.class);
		List<ResKey> warnings = new ArrayList<>();
		importer.importDocument(parse(DOCUMENT), _imported, warnings);
		assertEquals(List.of(), warnings);
	}

	@Override
	protected void tearDown() throws Exception {
		_imported = null;

		super.tearDown();
	}

	/**
	 * An operation with an event stream is skipped with a warning, all others are imported.
	 */
	public void testEventStream() throws Exception {
		String stream = "\"/events\": {\"get\": {"
			+ "  \"operationId\": \"events\","
			+ "  \"responses\": {\"200\": {\"description\": \"OK\","
			+ "    \"content\": {\"text/event-stream; charset=utf-8\": {\"itemSchema\": {\"type\": \"object\"}}}}}"
			+ "}},";
		String paths = "\"paths\": {";
		ImportOpenAPIClient importer = new ImportOpenAPIClient(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			TypedConfiguration.newConfigItem(ImportOpenAPIClient.Config.class));
		ServiceMethodRegistry.Config<?> imported = TypedConfiguration.newConfigItem(ServiceMethodRegistry.Config.class);
		List<ResKey> warnings = new ArrayList<>();
		importer.importDocument(parse(DOCUMENT.replace(paths, paths + stream)), imported, warnings);

		assertEquals(List.of(I18NConstants.EVENT_STREAM_NOT_IMPORTED__METHOD_PATH.fill("GET", "/events")), warnings);
		assertEquals(Set.of(UPLOAD, SEND, SEND_BYTES, FIND), imported.getMethodDefinitions().keySet());
	}

	/**
	 * The parameters created for the properties of a multi-part body have valid, unique names.
	 */
	public void testMultiPartParameterNames() {
		List<String> names = method(UPLOAD).getParameterNames();

		assertEquals(List.of(NAME, "file_name", DATA, "name1"), names);
		assertEquals("The names are unique.", names.size(), Set.copyOf(names).size());
		for (String name : names) {
			assertTrue("Valid parameter name: " + name, name.matches(ParameterDefinition.NAME_PATTERN));
		}
	}

	/**
	 * The parts of a multi-part body carry the property names of the imported document. The script
	 * of each part reads the parameter created for its property.
	 */
	public void testMultiPartScripts() throws Exception {
		List<MultiPartContent> parts = multiPartBody(method(UPLOAD)).getParts();

		assertEquals(List.of(FILE_NAME, DATA, NAME), parts.stream().map(MultiPartContent::getName).toList());
		assertScript("$file_name", parts.get(0), MultiPartContent.CONTENT);
		assertScript("$data.base64Encode()", parts.get(1), MultiPartContent.CONTENT);
		assertScript("$name1", parts.get(2), MultiPartContent.CONTENT);
	}

	/**
	 * The parameter of a base64 encoded property takes binary data.
	 */
	public void testBinaryParameterType() {
		ParameterDefinition data = method(UPLOAD).getParameters().get(2);

		assertEquals(DATA, data.getName());
		assertEquals(TypeSpec.BINARY_TYPE, data.getType().qualifiedName());
	}

	/**
	 * The script of a JSON body reads the parameter created for the body.
	 */
	public void testJSONBodyScripts() throws Exception {
		MethodDefinition send = method(SEND);
		assertEquals(List.of("body"), send.getParameterNames());
		assertScript("$body", jsonBody(send), JSONRequestBody.Config.JSON);

		MethodDefinition sendBytes = method(SEND_BYTES);
		assertEquals(List.of("body"), sendBytes.getParameterNames());
		assertScript("$body.base64Encode()", jsonBody(sendBytes), JSONRequestBody.Config.JSON);
	}

	/**
	 * A base64 encoded query parameter is computed from the parameter of the method.
	 */
	public void testComputedValueScript() throws Exception {
		QueryArgument.Config<?> query = builder(method(FIND), QueryArgument.Config.class);
		ComputedValue.Config<?> value = (ComputedValue.Config<?>) query.getValue();

		assertEquals("key", query.getName());
		assertEquals(1, value.getArguments().size());
		assertScript("param -> $param.base64Encode()", value, ComputedValue.Config.FUNCTION);
	}

	/**
	 * The imported configuration is a service configuration that can be started.
	 */
	public void testStartUp() throws Exception {
		assertEquals(Set.of(UPLOAD, SEND, SEND_BYTES, FIND), startedMethods(_imported));
	}

	/**
	 * The request of the method with the multi-part body sends each argument in the part of its
	 * property.
	 */
	public void testMultiPartRequest() throws Exception {
		byte[] bytes = "content".getBytes(StandardCharsets.UTF_8);
		BasicClassicHttpRequest request = new BasicClassicHttpRequest("POST", BASE_URL);
		String url = build(method(UPLOAD), request, call("queryName", "report.txt",
			BinaryDataFactory.createBinaryData(bytes), "partName"));

		assertTextContains(url, NAME + "=queryName");
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		request.getEntity().writeTo(buffer);
		String body = buffer.toString(StandardCharsets.UTF_8);
		assertTextContains(body, "name=\"" + FILE_NAME + "\"");
		assertTextContains(body, "report.txt");
		assertTextContains(body, "name=\"" + DATA + "\"");
		assertTextContains(body, java.util.Base64.getEncoder().encodeToString(bytes));
		assertTextContains(body, "name=\"" + NAME + "\"");
		assertTextContains(body, "partName");
	}

	/**
	 * The request of the method with the JSON body sends its argument, the request of the method
	 * with the computed parameter the encoded argument.
	 */
	public void testJSONAndComputedRequests() throws Exception {
		BasicClassicHttpRequest send = new BasicClassicHttpRequest("POST", BASE_URL);
		build(method(SEND), send, call("text"));
		assertEquals("\"text\"", EntityUtils.toString(send.getEntity()));

		byte[] bytes = "key".getBytes(StandardCharsets.UTF_8);
		String url = build(method(FIND), new BasicClassicHttpRequest("GET", BASE_URL),
			call(BinaryDataFactory.createBinaryData(bytes)));
		assertTextContains(url, "key=");
		assertTextContains(java.net.URLDecoder.decode(url, StandardCharsets.UTF_8),
			java.util.Base64.getEncoder().encodeToString(bytes));
	}

	/**
	 * Applies all call builders of the given method.
	 *
	 * @return The URL of the call.
	 */
	private static String build(MethodDefinition method, BasicClassicHttpRequest request, Call call)
			throws Exception {
		MethodSpec spec = spec(method);
		UriBuilder url = new UriBuilder(method.getBaseUrl());
		for (PolymorphicConfiguration<? extends CallBuilderFactory> config : method.getCallBuilders()) {
			CallBuilder builder = instance(config).createRequestModifier(spec);
			builder.buildUrl(url, call);
			builder.buildRequest(request, call);
		}
		return url.build().toString();
	}

	private MethodDefinition method(String name) {
		MethodDefinition result = _imported.getMethodDefinitions().get(name);
		assertNotNull("Method not imported: " + name, result);
		return result;
	}

	private static MultiPartRequestBody.Config multiPartBody(MethodDefinition method) {
		return builder(method, MultiPartRequestBody.Config.class);
	}

	private static JSONRequestBody.Config<?> jsonBody(MethodDefinition method) {
		return builder(method, JSONRequestBody.Config.class);
	}

	private static <C> C builder(MethodDefinition method, Class<C> type) {
		for (PolymorphicConfiguration<? extends CallBuilderFactory> builder : method.getCallBuilders()) {
			if (type.isInstance(builder)) {
				return type.cast(builder);
			}
		}
		throw new AssertionError("No " + type.getName() + " in method " + method.getName());
	}

	/**
	 * Asserts that the function in the given property is implemented by the given script.
	 */
	private static void assertScript(String expected, ConfigurationItem holder, String propertyName)
			throws ConfigurationException {
		PropertyDescriptor property = holder.descriptor().getProperty(propertyName);
		assertEquals(source(ScriptImplementations.getProvider().parse(property, expected)),
			source((PolymorphicConfiguration<?>) holder.value(property)));
	}

	/**
	 * The script of the given script implementation.
	 */
	private static Expr source(PolymorphicConfiguration<?> script) {
		assertNotNull(script);
		for (PropertyDescriptor candidate : script.descriptor().getProperties()) {
			if (ScriptImplementations.getProvider().getImplementedMethod(script, candidate) != null) {
				return (Expr) script.value(candidate);
			}
		}
		throw new AssertionError("No script implementation: " + script);
	}

	private static OpenapiDocument parse(String json) throws ConfigurationException {
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(OpenapiDocument.class);
		JsonConfigurationReader reader =
			new JsonConfigurationReader(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, descriptor);
		reader.treatUnexpectedEntriesAsWarn(true);
		reader.setSource(new StringContent(json));
		return (OpenapiDocument) reader.read();
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return suite(TestImportOpenAPIClient.class);
	}

}
