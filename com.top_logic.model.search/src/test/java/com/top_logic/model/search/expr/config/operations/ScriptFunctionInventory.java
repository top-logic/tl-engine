/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.IntFunction;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.model.TLType;
import com.top_logic.model.impl.generated.TlModelFactory;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.Argument;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Describes the properties of all registered TL-Script functions a script or the check of access
 * rights depends on, one line of text per function.
 *
 * <p>
 * A line names the arguments (an argument followed by <code>?</code> is optional, its default is
 * given unless it is <code>null</code>; an argument without a name is an underscore) and the
 * numbers of positional arguments accepted. It is followed by either the expressions the function
 * is translated to, or by these properties of its call:
 * </p>
 *
 * <dl>
 * <dt>effect</dt>
 * <dd>What a call changes, see {@link SideEffect}, <code>FREE</code> for a function that is
 * {@link GenericMethod#isSideEffectFree() free of side effects}.</dd>
 * <dt>constant</dt>
 * <dd>The kinds of constant arguments with which the call is evaluated at compile time.</dd>
 * <dt>operation</dt>
 * <dd>The operation required of the caller.</dd>
 * <dt>security</dt>
 * <dd>Whether the function itself behaves differently, if the script is evaluated without access
 * checks.</dd>
 * <dt>filtered</dt>
 * <dd>Whether objects the user must not discover are removed from the result.</dd>
 * <dt>type</dt>
 * <dd>The type of the result the classic search uses, <code>argN</code> for the type of the N-th
 * argument.</dd>
 * </dl>
 */
public class ScriptFunctionInventory {

	/** Name of the system property with the name of a file the current inventory is written to. */
	public static final String RECORD_PROPERTY = "tl_test_recordFunctions";

	/** Highest number of positional arguments that is tried. */
	private static final int MAX_ARGUMENTS = 20;

	/** Number of arguments a function with any number of arguments is described with. */
	private static final int VAR_ARGUMENTS = 2;

	/** Prefix of the names of functions that exist only for tests. */
	private static final String TEST_PREFIX = "test";

	private static final String NONE = "-";

	private final SortedMap<String, String> _lines = new TreeMap<>();

	/** Type of an argument, that is not the type of the result of any function. */
	private final TLType _argumentType = TlModelFactory.getTLAssociationType();

	/** Another type like {@link #_argumentType}. */
	private final TLType _otherType = TlModelFactory.getTLAssociationEndType();

	/**
	 * Creates a {@link ScriptFunctionInventory} of all functions of the active
	 * {@link SearchBuilder}.
	 */
	public ScriptFunctionInventory() {
		for (String name : SearchBuilder.getInstance().getMethodNames()) {
			if (!name.startsWith(TEST_PREFIX)) {
				_lines.put(name, describe(name));
			}
		}
	}

	/**
	 * Reads the recorded inventory of the given test from the resource with the name of its class.
	 */
	public static SortedMap<String, String> read(Class<?> test) throws IOException {
		String resource = test.getSimpleName() + ".txt";
		SortedMap<String, String> result = new TreeMap<>();
		try (InputStream in = test.getResourceAsStream(resource)) {
			if (in == null) {
				throw new IOException("Missing resource '" + resource + "' of " + test.getName() + ".");
			}
			BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			for (String line; (line = reader.readLine()) != null;) {
				if (!line.isBlank()) {
					result.put(line.substring(0, line.indexOf('(')), line);
				}
			}
		}
		return result;
	}

	/**
	 * Writes the lines missing in the given ones or differing from them to the file named by
	 * {@link #RECORD_PROPERTY}, if the property is set.
	 */
	public void record(Map<String, String> known) throws IOException {
		String file = System.getProperty(RECORD_PROPERTY);
		if (!StringServices.isEmpty(file)) {
			Files.write(Path.of(file), _lines.entrySet().stream()
				.filter(entry -> !entry.getValue().equals(known.get(entry.getKey())))
				.map(Entry::getValue)
				.toList());
		}
	}

	/**
	 * The differences between the recorded and the current functions, an empty list if there is none.
	 *
	 * <p>
	 * A function without a record is no difference.
	 * </p>
	 */
	public List<String> compare(Map<String, String> recorded) {
		List<String> problems = new ArrayList<>();
		for (Entry<String, String> entry : recorded.entrySet()) {
			String current = _lines.get(entry.getKey());
			if (!entry.getValue().equals(current)) {
				problems.add("recorded: " + entry.getValue() + "\n current: " + current);
			}
		}
		return problems;
	}

	private String describe(String name) {
		MethodBuilder<?> builder = SearchBuilder.getInstance().getBuilder(name);
		List<Integer> accepted = new ArrayList<>();
		for (int cnt = 0; cnt <= MAX_ARGUMENTS; cnt++) {
			if (call(name, builder, variables(cnt)) != null) {
				accepted.add(Integer.valueOf(cnt));
			}
		}

		ArgumentDescriptor descriptor = builder.descriptor();
		boolean varArgs = descriptor.getMaxArgCnt() < 0;

		StringBuilder line = new StringBuilder();
		line.append(name).append('(');
		if (varArgs && !accepted.isEmpty() && lastOf(accepted) == MAX_ARGUMENTS) {
			line.append("...");
		} else {
			appendArguments(line, descriptor, varArgs ? lastOf(accepted) : descriptor.getMaxArgCnt(), accepted);
		}
		line.append(") ").append(ranges(accepted));

		int full = varArgs && lastOf(accepted) == MAX_ARGUMENTS ? Math.max(VAR_ARGUMENTS, accepted.get(0))
			: lastOf(accepted);
		SearchExpression node = call(name, builder, variables(full));
		if (node instanceof GenericMethod method) {
			appendCall(line, name, builder, method, full);
		} else {
			appendNodes(line, name, builder, accepted, full);
		}
		return line.toString();
	}

	private void appendArguments(StringBuilder line, ArgumentDescriptor descriptor, int count, List<Integer> accepted) {
		Collection<String> names = descriptor.getArgumentNames();
		String[] nameByIndex = new String[count];
		for (String argument : names) {
			nameByIndex[descriptor.getArgumentIndex(argument)] = argument;
		}
		for (int n = 0; n < count; n++) {
			if (n > 0) {
				line.append(", ");
			}
			line.append(nameByIndex[n] == null ? "_" : nameByIndex[n]);
			SearchExpression defaultValue = descriptor.getMaxArgCnt() < 0 ? null : descriptor.getDefaultValue(n);
			if (defaultValue != null) {
				line.append('?');
				String text = defaultValue.toString();
				if (!"null".equals(text)) {
					line.append('=').append(text.replace("\r", "\\r").replace("\n", "\\n"));
				}
			} else if (descriptor.getMaxArgCnt() < 0 && n >= accepted.get(0)) {
				line.append('?');
			}
		}
	}

	private void appendCall(StringBuilder line, String name, MethodBuilder<?> builder, GenericMethod method, int count) {
		SearchBuilder<?> searchBuilder = SearchBuilder.getInstance();
		line.append(" effect=").append(effect(method));
		for (Object constant : new Object[] { null, Boolean.TRUE }) {
			GenericMethod constantCall = (GenericMethod) call(name, builder, constants(count, constant));
			if (constantCall != null && !effect(constantCall).equals(effect(method))) {
				line.append(",").append(effect(constantCall)).append("(").append(constant).append(")");
			}
		}

		List<String> constant = new ArrayList<>();
		for (Entry<String, Object> kind : List.<Entry<String, Object>> of(
			new SimpleEntry<>("null", null),
			Map.entry("text", "text"),
			Map.entry("type", _argumentType))) {
			Object[] arguments = new Object[method.getArguments().length];
			Arrays.fill(arguments, kind.getValue());
			if (method.isSideEffectFree() && method.canEvaluateAtCompileTime(arguments)) {
				constant.add(kind.getKey());
			}
		}
		line.append(" constant=").append(constant.isEmpty() ? NONE : constant.size() == 3 ? "any"
			: String.join(",", constant));

		String operation = searchBuilder.getRequiredOperation(name);
		line.append(" operation=").append(operation == null ? NONE : operation);
		line.append(" security=").append(dependsOnSecurity(method) ? "yes" : "no");
		line.append(" filtered=").append(isFiltered(method) ? "yes" : "no");
		line.append(" type=").append(type(method));
	}

	private void appendNodes(StringBuilder line, String name, MethodBuilder<?> builder, List<Integer> accepted,
			int full) {
		String last = null;
		for (Integer count : accepted) {
			if (count.intValue() > full) {
				break;
			}
			SearchExpression node = call(name, builder, variables(count.intValue()));
			last = node.getClass().getSimpleName() + ":" + node
				+ (node instanceof WithSecurityCheck secured && !(node instanceof TLScriptMethod call && !dependsOnSecurity(call))
					? " security=" + (secured.usesSecurity() ? "yes" : "off")
					: "");
			line.append(" => ").append(last.replaceAll("\\s+", " "));
		}
	}

	private static String effect(GenericMethod method) {
		return method.isSideEffectFree() ? "FREE" : method.getSideEffect().name();
	}

	/** Whether the function receives the information, whether access checks are switched off. */
	private static boolean dependsOnSecurity(GenericMethod method) {
		if (method instanceof TLScriptMethod call) {
			return Arrays.stream(call.getFunction().getMethod().getParameters())
				.anyMatch(p -> p.isAnnotationPresent(UsesSecurity.class));
		}
		return method instanceof GenericMethodWithSecurity;
	}

	/** Whether objects are removed from the result, a result that cannot contain any is not filtered. */
	private static boolean isFiltered(GenericMethod method) {
		return method instanceof TLScriptMethod call && call.getFunction().filtersResult();
	}

	private String type(GenericMethod method) {
		List<TLType> types = new ArrayList<>(Collections.nCopies(method.getArguments().length, _argumentType));
		TLType type = method.getType(types);
		if (type == null) {
			return NONE;
		}
		if (type != _argumentType) {
			return TLModelUtil.qualifiedName(type);
		}
		for (int n = 0; n < types.size(); n++) {
			types.set(n, _otherType);
			if (method.getType(types) == _otherType) {
				return "arg" + (n + 1);
			}
			types.set(n, _argumentType);
		}
		throw new AssertionError("Type of " + method + " does not depend on a single argument.");
	}

	private static SearchExpression call(String name, MethodBuilder<?> builder, Argument[] arguments) {
		try {
			Expr.Method source = TypedConfiguration.newConfigItem(Expr.Method.class);
			source.setName(name);
			return builder.build(source, arguments);
		} catch (ConfigurationException | TopLogicException ex) {
			// The function does not accept these arguments.
			return null;
		}
	}

	private static Argument[] variables(int count) {
		return arguments(count, n -> var("arg" + (n + 1)));
	}

	private static Argument[] constants(int count, Object value) {
		return arguments(count, n -> literal(value));
	}

	private static Argument[] arguments(int count, IntFunction<SearchExpression> values) {
		Argument[] result = new Argument[count];
		for (int n = 0; n < count; n++) {
			result[n] = new Argument(null, values.apply(n));
		}
		return result;
	}

	private static int lastOf(List<Integer> values) {
		return values.isEmpty() ? 0 : values.get(values.size() - 1).intValue();
	}

	private static String ranges(List<Integer> accepted) {
		if (accepted.isEmpty()) {
			return "[]";
		}
		int first = accepted.get(0).intValue();
		int last = lastOf(accepted);
		if (accepted.size() != last - first + 1) {
			return accepted.toString();
		}
		return "[" + first + (last == first ? "" : ".." + (last == MAX_ARGUMENTS ? "*" : Integer.toString(last)))
			+ "]";
	}

}
