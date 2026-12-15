/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl.value;

import java.util.List;

import junit.framework.Test;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.service.openapi.client.registry.AbstractClientFunctionTest;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;
import com.top_logic.service.openapi.client.registry.impl.call.uri.QueryArgument;

/**
 * Test of the {@link ComputedValue.Config#getFunction() function} of a {@link ComputedValue}.
 */
public class TestComputedValue extends AbstractClientFunctionTest {

	/**
	 * A {@link ComputedValue.Config.Computation} implemented in Java.
	 */
	public static class Count implements ComputedValue.Config.Computation {
		@Override
		public Object compute(Object... arguments) {
			return "count:" + arguments.length;
		}
	}

	/**
	 * A static method implementing a {@link ComputedValue.Config.Computation}.
	 */
	public static Object join(Object... arguments) {
		StringBuilder result = new StringBuilder("join");
		for (Object argument : arguments) {
			result.append(':').append(argument);
		}
		return result.toString();
	}

	/** A function without arguments is a plain expression. */
	public void testNoArguments() throws Exception {
		assertEquals("constant", value("function=\"'constant'\"", ""));
	}

	/** A function receives the value of its single argument. */
	public void testOneArgument() throws Exception {
		assertEquals("<A>", value("function=\"x -> toString('&lt;', $x, '>')\"", arguments("a")));
	}

	/** A function receives one argument per configured argument, in their order. */
	public void testTwoArguments() throws Exception {
		assertEquals("B-A", value("function=\"x -> y -> toString($x, '-', $y)\"", arguments("b", "a")));
	}

	/** A script with fewer parameters ignores the surplus arguments. */
	public void testFewerParameters() throws Exception {
		assertEquals("B", value("function=\"x -> $x\"", arguments("b", "a")));
	}

	/** The function is given in element form, too. */
	public void testElementForm() throws Exception {
		assertEquals("A", value("", "<function compute=\"x -> $x\"/>" + arguments("a")));
	}

	/** A Java class implements the function. */
	public void testJavaClass() throws Exception {
		assertEquals("count:2",
			value("", "<function class=\"" + Count.class.getName() + "\"/>" + arguments("a", "b")));
		assertEquals("count:0", value("", "<function class=\"" + Count.class.getName() + "\"/>"));
	}

	/** A static method implements the function. */
	public void testStaticMethod() throws Exception {
		String reference = "function=\"" + TestComputedValue.class.getName() + "#join\"";
		assertEquals("join:A:B", value(reference, arguments("a", "b")));
		assertEquals("join", value(reference, ""));
	}

	/** A value without function is a configuration error. */
	public void testFunctionMandatory() {
		try {
			definition("", arguments("a"));
			fail("The function is mandatory.");
		} catch (ConfigurationException | RuntimeException ex) {
			assertTextContains(messages(ex), "getFunction()");
		}
	}

	private static String arguments(String... parameters) {
		StringBuilder result = new StringBuilder("<arguments>");
		for (String parameter : parameters) {
			result.append("<parameter-value parameter=\"" + parameter + "\"/>");
		}
		return result.append("</arguments>").toString();
	}

	private static Object value(String attributes, String content) throws ConfigurationException {
		MethodDefinition method = definition(attributes, content);
		QueryArgument.Config<?> query = (QueryArgument.Config<?>) method.getCallBuilders().get(0);
		ComputedValue value = (ComputedValue) instance(query.getValue());
		return value.build(spec(method)).getValue(call("A", "B"));
	}

	private static MethodDefinition definition(String attributes, String content) throws ConfigurationException {
		return method(List.of("a", "b"), "<call-builders><query-argument name=\"q\">"
			+ "<value class=\"" + ComputedValue.class.getName() + "\" " + attributes + ">" + content + "</value>"
			+ "</query-argument></call-builders>");
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return suite(TestComputedValue.class);
	}

}
