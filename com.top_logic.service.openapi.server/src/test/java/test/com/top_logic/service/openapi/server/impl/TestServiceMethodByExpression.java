/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.service.openapi.server.impl;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.servlet.ContentDisposition;
import com.top_logic.model.TLModel;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.service.openapi.server.impl.ComputationFailure;
import com.top_logic.service.openapi.server.impl.ServiceMethod;
import com.top_logic.service.openapi.server.impl.ServiceMethodBuilderByExpression;
import com.top_logic.service.openapi.server.impl.ServiceMethodByExpression;
import com.top_logic.service.openapi.server.parameter.ConcreteRequestParameter;
import com.top_logic.service.openapi.server.parameter.HeaderParameter;
import com.top_logic.service.openapi.server.script.Response;
import com.top_logic.service.openapi.server.script.ResponseFunctions;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests for {@link ServiceMethodByExpression}.
 */
@SuppressWarnings("javadoc")
public class TestServiceMethodByExpression extends TestCase {

	private final ServiceMethodByExpression _method =
		new ServiceMethodByExpression("/t", Collections.emptyList(), false, null);

	public void testRawStringIsTextPlain() throws Exception {
		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();

		_method.writeResponse(success("hello"), resp);

		assertEquals(200, resp.getStatus());
		assertEquals("text/plain", resp.getContentType());
		assertEquals("hello", resp.bodyString());
	}

	public void testRawMapIsJsonSerialized() throws Exception {
		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();

		_method.writeResponse(success(java.util.Map.of("greeting", "hello")), resp);

		assertEquals(200, resp.getStatus());
		assertEquals("application/json", resp.getContentType());
		assertEquals("{\"greeting\":\"hello\"}", resp.bodyString());
	}

	public void testWrappedBinaryDataWithoutContentTypeUsesBinaryDefault() throws Exception {
		byte[] payload = new byte[] { 1, 2, 3 };
		com.top_logic.basic.io.binary.BinaryData data =
			com.top_logic.basic.io.binary.BinaryDataFactory.createBinaryData(payload, "image/jpeg");

		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		_method.writeResponse(new Response(200, data, null), resp);

		assertEquals("image/jpeg", resp.getContentType());
		assertArrayEquals(payload, resp.bodyBytes());
	}

	public void testWrappedPlainTextUsesStringValueOf() throws Exception {
		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();

		_method.writeResponse(new Response(201, "hi", "text/plain; charset=utf-8"), resp);

		assertEquals(201, resp.getStatus());
		assertEquals("text/plain", resp.getContentType());
		assertEquals("utf-8", resp.getCharacterEncoding());
		assertEquals("hi", resp.bodyString());
	}

	public void testNullResultInWrapperSendsError() throws Exception {
		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();

		_method.writeResponse(new Response(404, null, "text/plain"), resp);

		assertTrue(resp.errorSent());
		assertEquals(404, resp.errorStatus());
	}

	public void testRawBinaryDataUsesOwnContentType() throws Exception {
		byte[] payload = new byte[] { (byte) 0x89, 'P', 'N', 'G' };
		com.top_logic.basic.io.binary.BinaryData data =
			com.top_logic.basic.io.binary.BinaryDataFactory.createBinaryData(payload, "image/png");

		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		_method.writeResponse(success(data), resp);

		assertEquals(200, resp.getStatus());
		assertEquals("image/png", resp.getContentType());
		assertArrayEquals(payload, resp.bodyBytes());
	}

	public void testWrappedBinaryDataStreamsRawBytes() throws Exception {
		byte[] payload = new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };
		com.top_logic.basic.io.binary.BinaryData data =
			com.top_logic.basic.io.binary.BinaryDataFactory.createBinaryData(payload, "image/png");

		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		_method.writeResponse(new Response(200, data, "image/png"), resp);

		assertEquals(200, resp.getStatus());
		assertEquals("image/png", resp.getContentType());
		assertArrayEquals(payload, resp.bodyBytes());
	}

	public void testWrappedByteArrayStreamsRawBytes() throws Exception {
		byte[] payload = "binary-bytes".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);

		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		_method.writeResponse(new Response(200, payload, "application/octet-stream"), resp);

		assertEquals("application/octet-stream", resp.getContentType());
		assertArrayEquals(payload, resp.bodyBytes());
	}

	public void testWrappedInputStreamStreamsRawBytes() throws Exception {
		byte[] payload = "stream-bytes".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
		java.io.InputStream in = new java.io.ByteArrayInputStream(payload);

		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		_method.writeResponse(new Response(200, in, "application/pdf"), resp);

		assertEquals("application/pdf", resp.getContentType());
		assertArrayEquals(payload, resp.bodyBytes());
	}

	public void testRawByteArrayDefaultsToOctetStream() throws Exception {
		byte[] payload = new byte[] { 1, 2, 3, 4, 5 };

		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		_method.writeResponse(success(payload), resp);

		assertEquals(200, resp.getStatus());
		assertEquals("application/octet-stream", resp.getContentType());
		assertArrayEquals(payload, resp.bodyBytes());
	}

	public void testWrappedBinaryHonorsExplicitContentType() throws Exception {
		byte[] payload = "Hello,World\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);

		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		_method.writeResponse(new Response(200, payload, "text/csv; charset=utf-8"), resp);

		assertEquals("text/csv; charset=utf-8", resp.getContentType());
		assertArrayEquals(payload, resp.bodyBytes());
	}

	/**
	 * A header whose name is not a TL-Script variable name is accessed through its variable name,
	 * a parameter without variable name through its parameter name.
	 */
	public void testParameterVariableName() throws Exception {
		HeaderParameter.Config eventConfig = header("X-Gitea-Event");
		eventConfig.setVariableName("event");
		HeaderParameter.Config plainConfig = header("plain");

		List<ConcreteRequestParameter<?>> parameters = List.of(
			TypedConfigUtil.createInstance(eventConfig),
			TypedConfigUtil.createInstance(plainConfig));
		List<String> variables = parameters.stream()
			.flatMap(parameter -> parameter.getScriptParameterNames().stream())
			.collect(Collectors.toList());
		assertEquals(List.of("event", "plain"), variables);

		HttpServletRequest request = requestWithHeaders(Map.of("X-Gitea-Event", "push", "plain", "value"));
		Map<String, Object> arguments = new HashMap<>();
		for (ConcreteRequestParameter<?> parameter : parameters) {
			parameter.parse(arguments, request, Collections.emptyMap());
		}

		ServiceMethodBuilderByExpression.Config impl =
			TypedConfiguration.newConfigItem(ServiceMethodBuilderByExpression.Config.class);
		impl.setOperation(ExprFormat.INSTANCE.getValue(ServiceMethodBuilderByExpression.Config.OPERATION,
			"[$event, $plain]"));
		ServiceMethod method = ThreadContext.inSystemContext(TestServiceMethodByExpression.class,
			() -> TypedConfigUtil.createInstance(impl).build("/hook", variables));

		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		method.handleRequest(null, arguments, resp);

		assertEquals(200, resp.getStatus());
		assertEquals("[\"push\",\"value\"]", resp.bodyString());
	}

	/**
	 * The message of a failed script is built while the script is executed, and reports the
	 * request arguments instead of the variables of the script.
	 */
	public void testFailureMessage() throws Exception {
		ServiceMethodBuilderByExpression.Config impl =
			TypedConfiguration.newConfigItem(ServiceMethodBuilderByExpression.Config.class);
		impl.setOperation(ExprFormat.INSTANCE.getValue(ServiceMethodBuilderByExpression.Config.OPERATION,
			"{helper = x -> subString($x, 10, 20); $helper($text)}"));
		ServiceMethod method = ThreadContext.inSystemContext(TestServiceMethodByExpression.class,
			() -> TypedConfigUtil.createInstance(impl).build("/fail", List.of("text")));

		try {
			method.handleRequest(null, Map.of("text", "abc"), new CapturingHttpServletResponse());
			fail("Script must fail.");
		} catch (ComputationFailure ex) {
			String message = ex.getMessage();
			assertTrue(message, message.startsWith("arguments: {text=abc}: "));
			assertFalse(message, message.contains("variables"));
			assertFalse(message, message.contains("ERROR"));
		}
	}

	/**
	 * A script reading a value the calling user must not read answers the request with
	 * {@link HttpServletResponse#SC_FORBIDDEN} and the message that the user must not read the
	 * value.
	 */
	public void testReadDeniedIsForbidden() throws Exception {
		ServiceMethodByExpression method =
			new ServiceMethodByExpression("/denied", List.of(), true, new DeniedOperation());

		try {
			method.handleRequest(null, Map.of(), new CapturingHttpServletResponse());
			fail("A denied read must fail the request.");
		} catch (ComputationFailure ex) {
			assertEquals(HttpServletResponse.SC_FORBIDDEN, ex.getStatus());
			assertEquals(Resources.getInstance().getString(ReadDenied.INSTANCE.getErrorKey()), ex.getMessage());
		}
	}

	/**
	 * Other failures of a script are still internal server errors.
	 */
	public void testScriptFailureIsServerError() throws Exception {
		ServiceMethodBuilderByExpression.Config impl =
			TypedConfiguration.newConfigItem(ServiceMethodBuilderByExpression.Config.class);
		impl.setOperation(ExprFormat.INSTANCE.getValue(ServiceMethodBuilderByExpression.Config.OPERATION,
			"subString($text, 10, 20)"));
		ServiceMethod method = ThreadContext.inSystemContext(TestServiceMethodByExpression.class,
			() -> TypedConfigUtil.createInstance(impl).build("/fail", List.of("text")));
		try {
			method.handleRequest(null, Map.of("text", "abc"), new CapturingHttpServletResponse());
			fail("Script must fail.");
		} catch (ComputationFailure ex) {
			assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, ex.getStatus());
		}
	}

	/**
	 * An operation reading a value the user must not read.
	 */
	private static final class DeniedOperation extends QueryExecutor {

		@Override
		protected KnowledgeBase getKnowledgeBase() {
			return PersistencyLayer.getKnowledgeBase();
		}

		@Override
		protected TLModel getTLModel() {
			return ModelService.getApplicationModel();
		}

		@Override
		protected void internalDisableSecurity() {
			// No security of its own.
		}

		@Override
		public SearchExpression getSearch() {
			return null;
		}

		@Override
		protected Object internalExecuteWith(EvalContext definitions, Args args) {
			throw ReadDenied.INSTANCE;
		}
	}

	/**
	 * By default, the operation is executed with the rights of the calling user (ticket #30675).
	 */
	public void testOperationSecuredByDefault() throws Exception {
		assertTrue(buildOperation(false).getOperation().isSecurityEnabled());
	}

	/**
	 * An operation configured without security is executed without checking access rights, and is
	 * still executable (ticket #30675).
	 */
	public void testOperationWithoutSecurity() throws Exception {
		ServiceMethodByExpression method = buildOperation(true);
		assertFalse(method.getOperation().isSecurityEnabled());

		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		method.handleRequest(null, Map.of("text", "abc"), resp);
		assertEquals(200, resp.getStatus());
		assertEquals("abc", resp.bodyString());
	}

	private static ServiceMethodByExpression buildOperation(boolean withoutSecurity) throws Exception {
		ServiceMethodBuilderByExpression.Config impl =
			TypedConfiguration.newConfigItem(ServiceMethodBuilderByExpression.Config.class);
		impl.setOperation(ExprFormat.INSTANCE.getValue(ServiceMethodBuilderByExpression.Config.OPERATION, "$text"));
		impl.setWithoutSecurity(withoutSecurity);
		return (ServiceMethodByExpression) ThreadContext.inSystemContext(TestServiceMethodByExpression.class,
			() -> TypedConfigUtil.createInstance(impl).build("/text", List.of("text")));
	}

	/**
	 * Headers given to {@link ResponseFunctions#response} arrive in the response, a list as one line per value.
	 */
	public void testResponseHeaders() throws Exception {
		CapturingHttpServletResponse resp = run(
			"response(200, \"x\", null, {\"Cache-Control\": \"no-store\", \"Link\": [\"<a>\", \"<b>\"]})");

		assertEquals(200, resp.getStatus());
		assertEquals("x", resp.bodyString());
		assertEquals(List.of("no-store"), resp.getHeaders("Cache-Control"));
		assertEquals(List.of("<a>", "<b>"), resp.getHeaders("Link"));
	}

	/**
	 * A response without content and a status below 400 is sent with its status and headers, but
	 * no error.
	 */
	public void testCreatedWithoutContent() throws Exception {
		CapturingHttpServletResponse resp =
			run("response(201, null, null, {\"Location\": \"http://localhost/items/1\"})");

		assertFalse(resp.errorSent());
		assertEquals(201, resp.getStatus());
		assertEquals("http://localhost/items/1", resp.getHeader("Location"));
		assertEquals(0, resp.bodyBytes().length);
	}

	/**
	 * A response without content and an error status is still sent as error.
	 */
	public void testErrorWithoutContent() throws Exception {
		CapturingHttpServletResponse resp = run("response(404)");

		assertTrue(resp.errorSent());
		assertEquals(404, resp.errorStatus());
	}

	/**
	 * A named binary result is sent with the name in the {@link ContentDisposition#HEADER}, also
	 * when the operation returns it without {@link ResponseFunctions#response}.
	 */
	public void testNamedBinaryContentDisposition() throws Exception {
		CapturingHttpServletResponse wrapped = new CapturingHttpServletResponse();
		_method.writeResponse(new Response(200, namedData("report.zip"), null), wrapped);
		assertEquals(ContentDisposition.inline("report.zip"), wrapped.getHeader(ContentDisposition.HEADER));

		CapturingHttpServletResponse plain = new CapturingHttpServletResponse();
		_method.writeResponse(success(namedData("report.zip")), plain);
		assertEquals(ContentDisposition.inline("report.zip"), plain.getHeader(ContentDisposition.HEADER));
	}

	/**
	 * A binary result without name is sent without {@link ContentDisposition#HEADER}.
	 */
	public void testUnnamedBinaryWithoutContentDisposition() throws Exception {
		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		_method.writeResponse(success(BinaryDataFactory.createBinaryData(new byte[] { 1 }, "image/png")), resp);

		assertFalse(resp.containsHeader(ContentDisposition.HEADER));
	}

	/**
	 * A {@link ContentDisposition#HEADER} set by the operation, in any case, is sent unchanged.
	 */
	public void testOwnContentDisposition() throws Exception {
		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		_method.writeResponse(new Response(200, namedData("report.zip"), null,
			Map.of("content-disposition", List.of("attachment; filename=\"export.zip\""))), resp);

		assertEquals(List.of("attachment; filename=\"export.zip\""), resp.getHeaders(ContentDisposition.HEADER));
	}

	/**
	 * The content type argument takes precedence over a header of the same name.
	 */
	public void testContentTypeArgumentBeforeHeader() throws Exception {
		CapturingHttpServletResponse resp = run("response(200, \"x\", \"text/csv\", {\"Content-Type\": \"text/html\"})");

		assertEquals("text/csv", resp.getContentType());
	}

	/**
	 * A header value that is neither a text nor a list of texts is rejected.
	 */
	public void testInvalidHeaderValue() throws Exception {
		try {
			run("response(200, \"x\", null, {\"X-Count\": $count})", Map.of("count", 5));
			fail("Invalid header value must be rejected.");
		} catch (ComputationFailure ex) {
			assertTrue(String.valueOf(ex.getCause()), ex.getCause() instanceof TopLogicException);
		}
	}

	/**
	 * A response without headers is sent as before.
	 */
	public void testResponseWithoutHeaders() throws Exception {
		CapturingHttpServletResponse resp = run("response(200, \"x\")");

		assertEquals(200, resp.getStatus());
		assertEquals("text/plain", resp.getContentType());
		assertEquals("x", resp.bodyString());
		assertTrue(resp.getHeaderNames().isEmpty());
	}

	private static CapturingHttpServletResponse run(String operation) throws Exception {
		return run(operation, Map.of());
	}

	private static CapturingHttpServletResponse run(String operation, Map<String, Object> arguments)
			throws Exception {
		ServiceMethodBuilderByExpression.Config impl =
			TypedConfiguration.newConfigItem(ServiceMethodBuilderByExpression.Config.class);
		impl.setOperation(ExprFormat.INSTANCE.getValue(ServiceMethodBuilderByExpression.Config.OPERATION, operation));
		ServiceMethod method = ThreadContext.inSystemContext(TestServiceMethodByExpression.class,
			() -> TypedConfigUtil.createInstance(impl).build("/response", List.copyOf(arguments.keySet())));

		CapturingHttpServletResponse resp = new CapturingHttpServletResponse();
		method.handleRequest(null, arguments, resp);
		return resp;
	}

	private static BinaryData namedData(String name) {
		return BinaryDataFactory.createBinaryData(new byte[] { 1, 2, 3 }, "application/zip", name);
	}

	private static HeaderParameter.Config header(String name) {
		HeaderParameter.Config config = TypedConfiguration.newConfigItem(HeaderParameter.Config.class);
		config.setName(name);
		return config;
	}

	/**
	 * A {@link HttpServletRequest} that only answers single-valued header requests.
	 */
	private static HttpServletRequest requestWithHeaders(Map<String, String> headers) {
		return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> {
				if ("getHeader".equals(method.getName())) {
					return headers.get(args[0]);
				}
				throw new UnsupportedOperationException(method.getName());
			});
	}

	private static Response success(Object content) {
		return new Response(HttpServletResponse.SC_OK, content, null);
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestServiceMethodByExpression.class,
			ServiceTestSetup.createStarterFactoryForModules(
				SearchBuilder.Module.INSTANCE,
				ModelService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE));
	}
}
