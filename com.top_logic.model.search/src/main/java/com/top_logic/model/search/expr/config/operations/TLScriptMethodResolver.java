/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.config.operations;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.TreeMap;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.treexf.TreeMaterializer.Factory;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.MethodResolver;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * {@link MethodResolver} that offers methods in all extensions of {@link TLScriptFunctions} as
 * TL-Script functions.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class TLScriptMethodResolver extends AbstractConfiguredInstance<TLScriptMethodResolver.Config>
		implements MethodResolver {

	/**
	 * Typed configuration interface definition for {@link TLScriptMethodResolver}.
	 */
	public interface Config extends PolymorphicConfiguration<TLScriptMethodResolver> {

		// No configuration here.

	}

	private Map<String, TLScriptMethod> _functions;

	private Map<Object, Factory> _factories;

	/**
	 * Create a {@link TLScriptMethodResolver}.
	 * 
	 * @param context
	 *        the {@link InstantiationContext} to create the new object in
	 * @param config
	 *        the configuration object to be used for instantiation
	 */
	public TLScriptMethodResolver(InstantiationContext context, Config config) {
		super(context, config);

		Collection<Class<?>> allTLScriptFunctions =
			TypeIndex.getInstance().getSpecializations(TLScriptFunctions.class, true, false, true);

		Map<String, TLScriptMethod> functions = new HashMap<>();
		for (Class<?> methodsClass : allTLScriptFunctions) {
			String scriptPrefix = computeScriptPrefix(methodsClass);
			for (Method m : methodsClass.getDeclaredMethods()) {
				if (!TLScriptMethod.isScriptFunction(m)) {
					continue;
				}
				String localScriptName = TLScriptMethod.getLocalScriptName(m);
				String scriptName = prefixLocalName(scriptPrefix, localScriptName);
				String qualifiedMethodName = TLScriptMethod.signature(m);
				
				TLScriptMethod clash = functions.get(scriptName);
				if (clash != null) {
					context.error("Ambiguous script name '" + scriptName + "': " + qualifiedMethodName + " vs. "
						+ clash.getFunction());
					continue;
				}
				try {
					functions.put(scriptName, new TLScriptMethod(scriptName, m));
				} catch (RuntimeException ex) {
					context.error("Invalid TL-Script function '" + scriptName + "': " + ex.getMessage(), ex);
					continue;
				}
				context.info("Created TL-Script method " + scriptName + " => " + qualifiedMethodName);
			}
		}
		_functions = functions;
		_factories = createFactories(context, functions);
	}

	private static Map<Object, Factory> createFactories(InstantiationContext context,
			Map<String, TLScriptMethod> functions) {
		Map<Object, Factory> factories = new HashMap<>();
		Map<Object, String> nameById = new HashMap<>();
		for (Entry<String, TLScriptMethod> entry : new TreeMap<>(functions).entrySet()) {
			TLScriptMethod function = entry.getValue();
			Class<?> id = function.getExpressionType();
			if (id == FunctionCall.class || Modifier.isAbstract(id.getModifiers())) {
				// The function does not re-create expressions of a certain type.
				continue;
			}
			String clash = nameById.putIfAbsent(id, entry.getKey());
			if (clash != null) {
				context.error("The functions '" + clash + "' and '" + entry.getKey() + "' both declare the result type '"
					+ id.getName() + "'. Only the function that re-creates such an expression from its parts may declare it,"
					+ " all others must declare '" + SearchExpression.class.getSimpleName() + "'.");
				continue;
			}
			factories.put(id, new SearchBuilder.FunctionFactory(function));
		}
		return factories;
	}

	private String prefixLocalName(String scriptPrefix, String localScriptName) {
		if (scriptPrefix.isEmpty()) {
			return localScriptName;
		}
		if (Character.isUpperCase(localScriptName.charAt(0))) {
			return scriptPrefix + localScriptName;
		}
		StringBuilder builder = new StringBuilder(scriptPrefix);
		builder.append(localScriptName);
		// Ensure CamelCase
		builder.setCharAt(scriptPrefix.length(), Character.toUpperCase(localScriptName.charAt(0)));
		return builder.toString();
	}

	private String computeScriptPrefix(Class<?> methodsClass) {
		ScriptPrefix scriptPrefix = methodsClass.getDeclaredAnnotation(ScriptPrefix.class);
		if (scriptPrefix != null) {
			return scriptPrefix.value();
		}
		String className = methodsClass.getSimpleName();
		if (Character.isLowerCase(className.charAt(0))) {
			return className;
		}
		char[] charArray = className.toCharArray();
		int firstLowerCaseChar = -1;
		for (int i = 1; i < charArray.length; i++) {
			if (Character.isLowerCase(charArray[i])) {
				firstLowerCaseChar = i;
				break;
			}
			toLowerCase(charArray, i - 1);
		}
		if (firstLowerCaseChar == -1) {
			// all upper case transform last char to lower case.
			toLowerCase(charArray, charArray.length - 1);
		}
		return String.valueOf(charArray);
	}

	private static void toLowerCase(char[] value, int index) {
		value[index] = Character.toLowerCase(value[index]);
	}

	@Override
	public Factory getFactory(Object type) {
		return _factories.get(type);
	}

	@Override
	public ScriptFunction getFunction(String functionName) {
		return _functions.get(functionName);
	}

	@Override
	public Collection<String> getMethodNames() {
		return _functions.keySet();
	}

}
