/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl.response;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.http.message.BasicClassicHttpResponse;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.service.openapi.client.registry.AbstractClientFunctionTest;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;

/**
 * Test of the {@link ResponseHandlerByExpression.Config#getPostProcessing() post processing} of a
 * {@link ResponseHandlerByExpression}.
 */
public class TestResponseHandlerByExpression extends AbstractClientFunctionTest {

	/**
	 * A {@link ResponseHandlerByExpression.Config.PostProcessing} implemented in Java.
	 */
	public static class Described implements ResponseHandlerByExpression.Config.PostProcessing {
		@Override
		public Object process(Object response, Object... additionalArguments) {
			return response + Arrays.toString(additionalArguments);
		}
	}

	/**
	 * A static method implementing a {@link ResponseHandlerByExpression.Config.PostProcessing}.
	 */
	public static Object count(Object response, Object... additionalArguments) {
		return response + "#" + additionalArguments.length;
	}

	/** Without post processing, the response is returned in the configured format. */
	public void testWithoutPostProcessing() throws Exception {
		assertEquals(Map.of("x", "y"), handle("<response-handler format='JSON'/>", "{\"x\": \"y\"}"));
		assertEquals("text", handle("<response-handler format='TEXT'/>", "text"));
	}

	/** The post processing receives the response. */
	public void testPostProcessing() throws Exception {
		assertEquals("y", handle("<response-handler format='JSON' post-processing='r -> $r[\"x\"]'/>",
			"{\"x\": \"y\"}"));
		assertEquals("constant", handle("<response-handler format='TEXT' post-processing='\"constant\"'/>", "text"));
	}

	/** The additional arguments are passed after the response, in their order. */
	public void testAdditionalArguments() throws Exception {
		assertEquals("text/B/A/h", handle(
			"<response-handler format='TEXT' post-processing='r -> x -> y -> h -> toString($r, \"/\", $x, \"/\", $y, \"/\", $h)'>"
				+ ADDITIONAL + "</response-handler>",
			"text"));
		assertEquals("A script with fewer parameters ignores the surplus arguments.", "text/B", handle(
			"<response-handler format='TEXT' post-processing='r -> x -> toString($r, \"/\", $x)'>"
				+ ADDITIONAL + "</response-handler>",
			"text"));
	}

	/** The post processing is given in element form, too. */
	public void testElementForm() throws Exception {
		assertEquals("text!", handle(
			"<response-handler format='TEXT'><post-processing process='r -> toString($r, \"!\")'/></response-handler>",
			"text"));
	}

	/** A Java class implements the post processing. */
	public void testJavaClass() throws Exception {
		assertEquals("text[B, A, h]", handle("<response-handler format='TEXT'><post-processing class='"
			+ Described.class.getName() + "'/>" + ADDITIONAL + "</response-handler>", "text"));
		assertEquals("text[]", handle("<response-handler format='TEXT'><post-processing class='"
			+ Described.class.getName() + "'/></response-handler>", "text"));
	}

	/** A static method implements the post processing. */
	public void testStaticMethod() throws Exception {
		String reference = TestResponseHandlerByExpression.class.getName() + "#count";
		assertEquals("text#3", handle("<response-handler format='TEXT' post-processing='" + reference + "'>"
			+ ADDITIONAL + "</response-handler>", "text"));
		assertEquals("text#0",
			handle("<response-handler format='TEXT' post-processing='" + reference + "'/>", "text"));
	}

	private static final String ADDITIONAL = "<additional-arguments>"
		+ "<parameter-value parameter='b'/><parameter-value parameter='a'/><header-value header='X-Test'/>"
		+ "</additional-arguments>";

	private static Object handle(String handler, String body) throws Exception {
		MethodDefinition method = definition(handler);
		ResponseHandlerFactory factory = instance(method.getResponseHandler());
		BasicClassicHttpResponse response = new BasicClassicHttpResponse(200);
		response.setEntity(new StringEntity(body, ContentType.TEXT_PLAIN));
		response.setHeader("X-Test", "h");
		return factory.create(spec(method)).handle(method, call("A", "B"), response);
	}

	private static MethodDefinition definition(String handler) throws ConfigurationException {
		return method(List.of("a", "b"), handler);
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return suite(TestResponseHandlerByExpression.class);
	}

}
