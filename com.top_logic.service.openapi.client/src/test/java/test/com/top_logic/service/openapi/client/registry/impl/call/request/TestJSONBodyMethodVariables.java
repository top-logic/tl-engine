/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.service.openapi.client.registry.impl.call.request;

import java.lang.reflect.Proxy;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.layout.form.values.edit.ValueModel;
import com.top_logic.model.search.ui.ScriptContextVariablesResolver;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;
import com.top_logic.service.openapi.client.registry.conf.ParameterDefinition;
import com.top_logic.service.openapi.client.registry.impl.call.CallParameters;
import com.top_logic.service.openapi.client.registry.impl.call.request.JSONRequestBody;

/**
 * Test for the variables a script editor offers for the
 * {@link com.top_logic.service.openapi.client.registry.impl.call.request.JSONRequestBody.Config#getJson()
 * function} of a {@link JSONRequestBody}, see {@link CallParameters}.
 */
public class TestJSONBodyMethodVariables extends BasicTestCase {

	/**
	 * The script sees the parameter names of the {@link MethodDefinition} that owns the
	 * {@link com.top_logic.service.openapi.client.registry.impl.call.request.JSONRequestBody.Config}
	 * (reached via the config's {@code container()}, since the JSON body is an entry of
	 * {@link MethodDefinition#getCallBuilders()}, not an immediate property of the
	 * {@link MethodDefinition}).
	 */
	public void testReturnsMethodParameterNames() throws ConfigurationException {
		MethodDefinition method = TypedConfiguration.newConfigItem(MethodDefinition.class);
		method.getParameters().add(parameter("a"));
		method.getParameters().add(parameter("b"));

		JSONRequestBody.Config<?> jsonConfig = TypedConfiguration.newConfigItem(JSONRequestBody.Config.class);
		// Attaching the call builder to the method sets its container to the method.
		method.getCallBuilders().add(jsonConfig);

		assertEquals(List.of("a", "b"), CallParameters.parameterNames(jsonConfig));
		assertEquals(List.of("a", "b"), editorVariables(jsonConfig, JSONRequestBody.Config.JSON));

		method.getParameters().add(parameter("c"));
		assertEquals("The variables follow the parameters of the method.", List.of("a", "b", "c"),
			editorVariables(jsonConfig, JSONRequestBody.Config.JSON));
	}

	/**
	 * When the configuration item is not (yet) attached below a {@link MethodDefinition}, no
	 * variables are found.
	 */
	public void testReturnsEmptyListWithoutEnclosingMethod() throws ConfigurationException {
		JSONRequestBody.Config<?> jsonConfig = TypedConfiguration.newConfigItem(JSONRequestBody.Config.class);

		assertTrue(CallParameters.parameterNames(jsonConfig).isEmpty());
		assertTrue(editorVariables(jsonConfig, JSONRequestBody.Config.JSON).isEmpty());
	}

	/**
	 * The variables a script editor offers for a script in the given function property of the given
	 * configuration.
	 *
	 * @param holder
	 *        The configuration with the function property.
	 * @param propertyName
	 *        The name of the function property, which is set to a script.
	 */
	static List<String> editorVariables(ConfigurationItem holder, String propertyName)
			throws ConfigurationException {
		PropertyDescriptor property = holder.descriptor().getProperty(propertyName);
		PolymorphicConfiguration<?> script = ScriptImplementations.getProvider().parse(property, "null");
		holder.update(property, script);

		// The editor of the script: the single property of the script configuration.
		PropertyDescriptor scriptProperty = null;
		for (PropertyDescriptor candidate : script.descriptor().getProperties()) {
			if (ScriptImplementations.getProvider().getImplementedMethod(script, candidate) != null) {
				scriptProperty = candidate;
			}
		}
		assertNotNull(scriptProperty);
		PropertyDescriptor editedProperty = scriptProperty;
		ValueModel valueModel = (ValueModel) Proxy.newProxyInstance(ValueModel.class.getClassLoader(),
			new Class<?>[] { ValueModel.class }, (proxy, method, args) -> {
				switch (method.getName()) {
					case "getModel":
						return script;
					case "getProperty":
						return editedProperty;
					case "getValue":
						return script.value(editedProperty);
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
		return ScriptContextVariablesResolver.resolve(valueModel);
	}

	private static ParameterDefinition parameter(String name) {
		ParameterDefinition result = TypedConfiguration.newConfigItem(ParameterDefinition.class);
		result.setName(name);
		return result;
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(new TestSuite(TestJSONBodyMethodVariables.class));
	}
}
