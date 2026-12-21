/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl.call.request;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import junit.framework.Test;

import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.message.BasicClassicHttpRequest;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.service.openapi.client.registry.AbstractClientFunctionTest;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;
import com.top_logic.service.openapi.client.registry.impl.call.CallArguments;
import com.top_logic.service.openapi.client.registry.impl.call.CallBuilderFactory;
import com.top_logic.service.openapi.client.registry.impl.call.CallFunction;
import com.top_logic.service.openapi.common.layout.MultiPartBodyTransferType;

/**
 * Test of the {@link MultiPartRequestBody.MultiPartContent#getContent() functions} computing the
 * parts of a {@link MultiPartRequestBody}.
 */
public class TestMultiPartRequestBody extends AbstractClientFunctionTest {

	/**
	 * A {@link CallFunction} implemented in Java.
	 */
	public static class Both implements CallFunction {
		@Override
		public Object compute(CallArguments arguments) {
			return arguments.getArgument("a") + "+" + arguments.getArgument("b");
		}
	}

	/**
	 * A static method implementing a {@link CallFunction}.
	 */
	public static Object second(CallArguments arguments) {
		return arguments.getArgument("b");
	}

	/** The script of each part sees the arguments of the call as variables. */
	public void testUrlEncoded() throws Exception {
		assertEquals("p1=A&p2=B-A&p3=x&p3=y", urlEncoded(
			part("p1", "$a") + part("p2", "toString($b, \"-\", $a)") + part("p3", "[\"x\", \"y\"]")
				+ part("none", "null"),
			"A", "B"));
	}

	/** A part computed by a Java class or a static method. */
	public void testJavaImplementations() throws Exception {
		assertEquals("p1=A%2BB&p2=B", urlEncoded(
			"<part name='p1'><content class='" + Both.class.getName() + "'/></part>"
				+ part("p2", TestMultiPartRequestBody.class.getName() + "#second"),
			"A", "B"));
	}

	/** The parts of a form data body are computed by the same functions. */
	public void testFormData() throws Exception {
		MethodDefinition method = definition(MultiPartBodyTransferType.FORM_DATA,
			part("p1", "$a") + "<part name='p2'><content compute='$b'/></part>");
		BasicClassicHttpRequest request = request(method, "valueA", "valueB");
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		request.getEntity().writeTo(buffer);
		String body = buffer.toString(StandardCharsets.UTF_8);
		assertTextContains(body, "name=\"p1\"");
		assertTextContains(body, "valueA");
		assertTextContains(body, "name=\"p2\"");
		assertTextContains(body, "valueB");
	}

	/**
	 * A script of a part using a variable that is no parameter of the method is a configuration
	 * error naming the part.
	 */
	public void testUndefinedVariable() throws Exception {
		String error = instantiationError(
			definition(MultiPartBodyTransferType.URL_ENCODED, part("p1", "$a") + part("broken", "$c"))
				.getCallBuilders().get(0));
		assertTextContains(error, MultiPartRequestBody.MultiPartContent.CONTENT);
		assertTextContains(error, "broken");
		assertTextContains(error, "$c");
		assertTextContains(error, "$a, $b");
	}

	/** A script of a part that is a function is a configuration error. */
	public void testLambda() throws Exception {
		String error = instantiationError(
			definition(MultiPartBodyTransferType.URL_ENCODED, part("broken", "x -> $a")).getCallBuilders().get(0));
		assertTextContains(error, "broken");
		assertTextContains(error, "$a, $b");
	}

	private static String part(String name, String content) {
		return "<part name='" + name + "' content='" + content + "'/>";
	}

	private static String urlEncoded(String parts, Object... arguments) throws Exception {
		return EntityUtils.toString(
			request(definition(MultiPartBodyTransferType.URL_ENCODED, parts), arguments).getEntity());
	}

	private static BasicClassicHttpRequest request(MethodDefinition method, Object... arguments) {
		CallBuilderFactory factory = instance(method.getCallBuilders().get(0));
		BasicClassicHttpRequest request = new BasicClassicHttpRequest("POST", "http://localhost/api");
		factory.createRequestModifier(spec(method)).buildRequest(request, call(arguments));
		return request;
	}

	private static MethodDefinition definition(MultiPartBodyTransferType transferType, String parts)
			throws ConfigurationException {
		return method(List.of("a", "b"),
			"<call-builders><multi-part-body transfer-type='" + transferType.getExternalName() + "'><parts>"
				+ parts + "</parts></multi-part-body></call-builders>");
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return suite(TestMultiPartRequestBody.class);
	}

}
