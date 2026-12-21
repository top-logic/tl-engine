/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl.call.request;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.message.BasicClassicHttpRequest;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.service.openapi.client.registry.AbstractClientFunctionTest;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;
import com.top_logic.service.openapi.client.registry.impl.call.Call;
import com.top_logic.service.openapi.client.registry.impl.call.CallArguments;
import com.top_logic.service.openapi.client.registry.impl.call.CallBuilderFactory;
import com.top_logic.service.openapi.client.registry.impl.call.CallFunction;

/**
 * Test of the {@link JSONRequestBody.Config#getJson() function} of a {@link JSONRequestBody}.
 */
public class TestJSONRequestBody extends AbstractClientFunctionTest {

	/**
	 * A {@link CallFunction} implemented in Java.
	 */
	public static class Swapped implements CallFunction {
		@Override
		public Object compute(CallArguments arguments) {
			return List.of(arguments.getArgument("b"), arguments.getArgument("a"), arguments.getParameterNames());
		}
	}

	/**
	 * A static method implementing a {@link CallFunction}.
	 */
	public static Object first(CallArguments arguments) {
		return Map.of("first", arguments.getArgument(arguments.getParameterNames().get(0)));
	}

	/** A script sees the arguments of the call as variables named like the parameters. */
	public void testScript() throws Exception {
		assertEquals(Map.of("x", "A", "y", "B"), body("<json-body json='{\"x\": $a, \"y\": $b}'/>", "A", "B"));
		assertEquals("Only the variables the script uses count.", "B", body("<json-body json='$b'/>", "A", "B"));
		assertEquals("constant", body("<json-body json='\"constant\"'/>", "A", "B"));
	}

	/** The script is given in element form, too. */
	public void testElementForm() throws Exception {
		assertEquals(List.of("B", "A"), body("<json-body><json compute='[$b, $a]'/></json-body>", "A", "B"));
	}

	/** Without function, the body is an object with one property per parameter. */
	public void testDefaultBody() throws Exception {
		assertEquals(Map.of("a", "A", "b", "B"), body("<json-body/>", "A", "B"));
	}

	/** A Java class implements the function and reads the arguments by name. */
	public void testJavaClass() throws Exception {
		assertEquals(List.of("B", "A", List.of("a", "b")),
			body("<json-body><json class='" + Swapped.class.getName() + "'/></json-body>", "A", "B"));
	}

	/** A static method implements the function. */
	public void testStaticMethod() throws Exception {
		assertEquals(Map.of("first", "A"),
			body("<json-body json='" + TestJSONRequestBody.class.getName() + "#first'/>", "A", "B"));
	}

	/** A script using a variable that is no parameter of the method is a configuration error. */
	public void testUndefinedVariable() throws Exception {
		String error = instantiationError(definition("<json-body json='[$a, $c]'/>").getCallBuilders().get(0));
		assertTextContains(error, JSONRequestBody.Config.JSON);
		assertTextContains(error, "$c");
		assertTextContains(error, "$a, $b");
	}

	/** A script that is a function would not compute a value and is a configuration error. */
	public void testLambda() throws Exception {
		String error = instantiationError(definition("<json-body json='x -> $a'/>").getCallBuilders().get(0));
		assertTextContains(error, JSONRequestBody.Config.JSON);
		assertTextContains(error, "$a, $b");
	}

	/**
	 * A body configuration that is not part of a method definition defines no parameters, so its
	 * script sees no variables.
	 */
	public void testWithoutMethodDefinition() throws Exception {
		PolymorphicConfiguration<?> standalone = (PolymorphicConfiguration<?>) TypedConfiguration.parse("json-body",
			JSONRequestBody.Config.class, CharacterContents.newContent("<json-body json='$a'/>"));
		assertTextContains(instantiationError(standalone), "$a");
	}

	/**
	 * An argument is read by the name of its parameter. A name that is no parameter of the called
	 * method is an error.
	 */
	public void testCallArguments() throws Exception {
		MethodDefinition method = definition("<json-body/>");
		CallArguments arguments = CallArguments.of(spec(method), call("A", null));
		assertEquals(List.of("a", "b"), arguments.getParameterNames());
		assertEquals("A", arguments.getArgument("a"));
		assertNull(arguments.getArgument("b"));
		try {
			arguments.getArgument("c");
			fail("No such parameter.");
		} catch (IllegalArgumentException ex) {
			assertTextContains(ex.getMessage(), METHOD_NAME);
			assertTextContains(ex.getMessage(), "'c'");
		}
	}

	private static MethodDefinition definition(String body) throws ConfigurationException {
		return method(List.of("a", "b"), "<call-builders>" + body + "</call-builders>");
	}

	private static Object body(String body, Object... arguments) throws Exception {
		MethodDefinition method = definition(body);
		CallBuilderFactory factory = instance(method.getCallBuilders().get(0));
		BasicClassicHttpRequest request = new BasicClassicHttpRequest("POST", "http://localhost/api");
		Call call = call(arguments);
		factory.createRequestModifier(spec(method)).buildRequest(request, call);
		assertEquals("application/json", request.getEntity() == null ? null
			: request.getFirstHeader("content-type").getValue().replaceAll(";.*", ""));
		return JSON.fromString(EntityUtils.toString(request.getEntity()));
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return suite(TestJSONRequestBody.class);
	}

}
