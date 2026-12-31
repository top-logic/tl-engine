/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.layout.form.values.edit.DefaultValueModel;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.config.Argument;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.dom.Expr.AccessLike;
import com.top_logic.model.search.expr.config.dom.Expr.Arg;
import com.top_logic.model.search.expr.config.dom.Expr.Method;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.model.search.script.ImplicitVariables;
import com.top_logic.model.search.ui.ScriptContextVariables;
import com.top_logic.model.search.ui.ScriptContextVariablesResolver;

/**
 * Checks the scripts of every view a module ships, without instantiating the views: no script that
 * sees its values as variables declares a parameter or uses an undefined variable, and every script
 * calls only functions TL-Script knows, with arguments these functions accept.
 *
 * <p>
 * A script sees its values as variables when it implements a function with a
 * {@link com.top_logic.model.search.script.ScriptEnvironment}, or when the getter of its property
 * is annotated with {@link ScriptContextVariables}. Each such script in the parsed configuration of a view is checked
 * with {@link ImplicitVariables#checkScript(Expr, List)}, with the variables the script editor
 * offers. A property is covered as soon as it carries the annotation.
 * </p>
 *
 * <p>
 * The functions are those of all modules on the class path, as the {@link SearchBuilder} knows them.
 * The number and the names of the arguments are checked where the function
 * {@link ScriptFunction#descriptor() describes} them. A wrong call - e.g. of a function of a module
 * the views' module does not depend on - is otherwise reported only when the script is compiled,
 * when its view is first displayed.
 * </p>
 *
 * <p>
 * The check needs neither the application model nor a knowledge base, so it covers the views of
 * modules whose elements cannot be instantiated in a test, unlike {@link TestLoadViews}. The views
 * are the files below {@link TestLoadViews#VIEWS_DIR} of the module the test runs in. A module with
 * views runs this test from its test suite with a class whose {@code suite()} method returns
 * {@link #suite(Class)} for itself.
 * </p>
 */
public class TestViewScripts extends TestCase {

	private final String _viewPath;

	/**
	 * Creates a {@link TestViewScripts} for one view.
	 *
	 * @param viewPath
	 *        The full path of the view, as {@link ViewLoader#fullPath(String)} produces it.
	 */
	public TestViewScripts(String viewPath) {
		super(viewPath);
		_viewPath = viewPath;
	}

	@Override
	protected void runTest() throws Throwable {
		// Loading a class of the view may read session settings (e.g. the time zone).
		ViewElement.Config config =
			ThreadContext.inSystemContext(TestViewScripts.class, () -> ViewLoader.loadConfig(_viewPath));
		List<String> problems = new ArrayList<>();
		check(config, problems);
		checkCalls(config, false, problems);
		if (!problems.isEmpty()) {
			fail("Invalid scripts in '" + _viewPath + "':\n" + String.join("\n", problems));
		}
	}

	/**
	 * Checks the scripts in the given configuration tree.
	 *
	 * @param item
	 *        The root of the configuration tree.
	 * @param problems
	 *        The list to add a description of each invalid script to.
	 */
	public static void check(ConfigurationItem item, List<String> problems) {
		for (PropertyDescriptor property : item.descriptor().getProperties()) {
			if (property.isDerived() || property.hasContainerAnnotation()) {
				continue;
			}
			Object value = item.value(property);
			if (value instanceof Expr script) {
				checkScript(item, property, script, problems);
				continue;
			}
			switch (property.kind()) {
				case ITEM:
					descend(value, problems);
					break;
				case LIST:
				case ARRAY:
					if (value instanceof Collection<?> entries) {
						for (Object entry : entries) {
							descend(entry, problems);
						}
					} else if (value instanceof Object[] entries) {
						for (Object entry : entries) {
							descend(entry, problems);
						}
					}
					break;
				case MAP:
					if (value instanceof Map<?, ?> entries) {
						for (Object entry : entries.values()) {
							descend(entry, problems);
						}
					}
					break;
				default:
					break;
			}
		}
	}

	private static void descend(Object value, List<String> problems) {
		// A script is checked by the property holding it; its own syntax tree holds no scripts.
		if (value instanceof ConfigurationItem child && !(value instanceof Expr)) {
			check(child, problems);
		}
	}

	private static void checkScript(ConfigurationItem item, PropertyDescriptor property, Expr script,
			List<String> problems) {
		try {
			List<String> variables;
			if (property.getAnnotation(ScriptContextVariables.class) != null) {
				variables = ScriptContextVariablesResolver.resolve(new DefaultValueModel(item, property));
			} else {
				variables = ImplicitVariables.variables(item, property);
				if (variables == null) {
					return;
				}
			}
			ImplicitVariables.checkScript(script, variables);
		} catch (ConfigurationError ex) {
			problems.add("  " + property.getPropertyName() + " at " + item.location() + ": " + ex.getMessage());
		}
	}

	/**
	 * Checks the function calls of the scripts in the given configuration tree.
	 *
	 * @param item
	 *        The root of the configuration tree.
	 * @param implicitArgument
	 *        Whether the given item is a call on a value, which is its first argument.
	 * @param problems
	 *        The list to add a description of each invalid call to.
	 */
	public static void checkCalls(ConfigurationItem item, boolean implicitArgument, List<String> problems) {
		if (item instanceof Method call) {
			checkCall(call, implicitArgument, problems);
		}
		for (PropertyDescriptor property : item.descriptor().getProperties()) {
			if (property.isDerived() || property.hasContainerAnnotation()) {
				continue;
			}
			Object value = item.value(property);
			checkCallsIn(value, item instanceof AccessLike access && value == access.getMethod(), problems);
		}
	}

	private static void checkCallsIn(Object value, boolean implicitArgument, List<String> problems) {
		if (value instanceof ConfigurationItem child) {
			checkCalls(child, implicitArgument, problems);
		} else if (value instanceof Collection<?> entries) {
			for (Object entry : entries) {
				checkCallsIn(entry, false, problems);
			}
		} else if (value instanceof Object[] entries) {
			for (Object entry : entries) {
				checkCallsIn(entry, false, problems);
			}
		} else if (value instanceof Map<?, ?> entries) {
			for (Object entry : entries.values()) {
				checkCallsIn(entry, false, problems);
			}
		}
	}

	private static void checkCall(Method call, boolean implicitArgument, List<String> problems) {
		ScriptFunction function = SearchBuilder.getInstance().getFunction(call.getName());
		if (function == null) {
			problems.add("  Unknown function '" + call.getName() + "'.");
			return;
		}
		ArgumentDescriptor descriptor = function.descriptor();
		if (descriptor.getMaxArgCnt() < 0) {
			// The function checks its arguments itself, when it is built with their values.
			return;
		}
		List<Argument> arguments = new ArrayList<>();
		if (implicitArgument) {
			arguments.add(new Argument(null, SearchExpressionFactory.literal(null)));
		}
		for (Arg argument : call.getArgs()) {
			arguments.add(new Argument(argument.getName(), SearchExpressionFactory.literal(null)));
		}
		try {
			descriptor.unwrap(call.getName(), arguments.toArray(new Argument[0]));
		} catch (ConfigurationException ex) {
			problems.add("  " + ex.getMessage());
		}
	}

	/**
	 * The test checking the views of this module.
	 */
	public static Test suite() {
		return suite(TestViewScripts.class);
	}

	/**
	 * The test checking the views of the module the test runs in.
	 *
	 * @param owner
	 *        The test class in the module, naming the suite.
	 */
	public static Test suite(Class<?> owner) {
		return TestLoadViews.viewSuite(owner, TestViewScripts::new, SearchBuilder.Module.INSTANCE);
	}
}
