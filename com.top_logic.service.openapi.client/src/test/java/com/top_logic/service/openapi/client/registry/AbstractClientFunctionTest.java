/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry;

import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;
import com.top_logic.service.openapi.client.registry.impl.call.Call;
import com.top_logic.service.openapi.client.registry.impl.call.MethodSpec;
import com.top_logic.util.model.ModelService;

/**
 * Base class for tests of the functions configured in a {@link MethodDefinition}: the definition is
 * read from XML and its parts are instantiated and evaluated without sending a request.
 */
public abstract class AbstractClientFunctionTest extends BasicTestCase {

	/** Name of the tested method. */
	protected static final String METHOD_NAME = "testMethod";

	/**
	 * Reads a {@link MethodDefinition} with the given parameters.
	 *
	 * @param parameterNames
	 *        The names of the parameters of the method.
	 * @param content
	 *        The XML content of the definition following the parameters.
	 */
	protected static MethodDefinition method(List<String> parameterNames, String content)
			throws ConfigurationException {
		StringBuilder xml = new StringBuilder();
		xml.append("<method name=\"" + METHOD_NAME + "\" base-url=\"http://localhost/api\">");
		xml.append("<parameters>");
		for (String name : parameterNames) {
			xml.append("<parameter name=\"" + name + "\"/>");
		}
		xml.append("</parameters>");
		xml.append(content);
		xml.append("</method>");
		return (MethodDefinition) TypedConfiguration.parse("method", MethodDefinition.class,
			CharacterContents.newContent(xml.toString()));
	}

	/**
	 * The {@link MethodSpec} of the given definition.
	 */
	protected static MethodSpec spec(MethodDefinition method) {
		List<String> parameterNames = List.copyOf(method.getParameterNames());
		return new MethodSpec() {
			@Override
			public String getMethodName() {
				return method.getName();
			}

			@Override
			public List<String> getParameterNames() {
				return parameterNames;
			}

			@Override
			public int getParameterIndex(String name) {
				int result = parameterNames.indexOf(name);
				if (result < 0) {
					throw new IllegalArgumentException("No parameter '" + name + "'.");
				}
				return result;
			}
		};
	}

	/**
	 * A call with the given arguments.
	 */
	protected static Call call(Object... arguments) {
		return Call.newInstance(arguments);
	}

	/**
	 * Instantiates the given configuration, failing with the first configuration error.
	 */
	protected static <T> T instance(PolymorphicConfiguration<? extends T> config) {
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * Instantiates the given configuration, expecting a configuration error.
	 *
	 * @return The messages of the error and its causes.
	 */
	protected static String instantiationError(PolymorphicConfiguration<?> config) {
		Object result;
		try {
			result = instance(config);
		} catch (RuntimeException ex) {
			return messages(ex);
		}
		fail("Expected a configuration error, got: " + result);
		return null;
	}

	/**
	 * Starts a {@link ServiceMethodRegistry} with the given configuration and stops it again.
	 *
	 * @return The names of the methods the started service offers.
	 */
	protected static Set<String> startedMethods(ServiceMethodRegistry.Config<?> config) {
		ServiceMethodRegistry registry =
			new ServiceMethodRegistry(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		registry.startUp();
		try {
			return Set.copyOf(registry.getMethodNames());
		} finally {
			registry.shutDown();
		}
	}

	/**
	 * The messages of the given problem and its causes.
	 */
	protected static String messages(Throwable problem) {
		StringBuilder result = new StringBuilder();
		for (Throwable cause = problem; cause != null; cause = cause.getCause()) {
			result.append(cause.getMessage()).append('\n');
		}
		return result.toString();
	}

	/**
	 * Asserts that the given text contains the given part.
	 */
	protected static void assertTextContains(String text, String part) {
		assertTrue("Expected '" + part + "' in: " + text, text.contains(part));
	}

	/**
	 * The suite of the given test with the services evaluating TL-Script.
	 */
	protected static Test suite(Class<? extends TestCase> test) {
		return KBSetup.getSingleKBTest(test,
			ServiceTestSetup.createStarterFactoryForModules(
				SearchBuilder.Module.INSTANCE,
				ModelService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE));
	}

}
