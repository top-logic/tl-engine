/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.top_logic.basic.StringServices;
import com.top_logic.layout.DisplayContext;
import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLType;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.search.expr.config.ScriptScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;
import com.top_logic.util.regex.TLRegexBuilder;

/**
 * Reusable service for computing TL-Script code completions.
 *
 * <p>
 * Shared by the Ace editor of the classic UI and the <code>CodeMirror</code> 6 editor. Completions
 * carry their documentation, see {@link TLScriptDocumentation}.
 * </p>
 */
public class TLScriptCompletionService implements TLScriptConstants {

	private static final Pattern VARIABLE_PREFIX_PATTERN = Pattern.compile("\\$\\w*$");

	/**
	 * Computes completions for the given line and prefix.
	 *
	 * @param context
	 *        The display context providing the locale of function documentation, or
	 *        <code>null</code> to compute completions without function documentation.
	 * @param line
	 *        The full text of the current line.
	 * @param prefix
	 *        The prefix typed so far (may be empty).
	 * @param caseSensitive
	 *        Whether to match case-sensitively.
	 * @return Sorted list of completions with scores assigned, possibly empty.
	 */
	public static List<CodeCompletion> computeCompletions(DisplayContext context, String line,
			String prefix, boolean caseSensitive) {
		return computeCompletions(context, line, prefix, null, caseSensitive);
	}

	/**
	 * Computes completions for the given line and prefix.
	 *
	 * @param context
	 *        The display context providing the locale of function documentation, or
	 *        <code>null</code> to compute completions without function documentation.
	 * @param line
	 *        The full text of the current line.
	 * @param prefix
	 *        The prefix typed so far (may be empty).
	 * @param textToCursor
	 *        The whole script source up to the cursor, used to determine the variables in scope for
	 *        <code>$</code>-completion, or <code>null</code> when variable completion is not
	 *        supported by the caller. In a comment, a string, or a text in HTML, there are no
	 *        completions.
	 * @param caseSensitive
	 *        Whether to match case-sensitively.
	 * @return Sorted list of completions with scores assigned, possibly empty.
	 */
	public static List<CodeCompletion> computeCompletions(DisplayContext context, String line,
			String prefix, String textToCursor, boolean caseSensitive) {
		return computeCompletions(context, line, prefix, textToCursor, Collections.emptyList(), caseSensitive);
	}

	/**
	 * Variant of
	 * {@link #computeCompletions(DisplayContext, String, String, String, boolean)} that also offers
	 * the given always-in-scope context variables for <code>$</code>-completion.
	 */
	public static List<CodeCompletion> computeCompletions(DisplayContext context, String line,
			String prefix, String textToCursor, Collection<String> contextVariables, boolean caseSensitive) {
		Optional<List<CodeCompletion>> completions =
			createCompletions(context, line, prefix, textToCursor, contextVariables, caseSensitive);

		completions.ifPresent(list -> orderCompletions(list));

		return completions.orElse(Collections.emptyList());
	}

	private static Optional<List<CodeCompletion>> createCompletions(DisplayContext context, String line,
			String prefix, String textToCursor, Collection<String> contextVariables, boolean caseSensitive) {
		if (textToCursor != null && !ScriptScope.isCodeAtEndOf(textToCursor)) {
			return Optional.empty();
		} else if (inTLModelPartCompletionMode(line)) {
			return createTLModelPartCompletions(line, caseSensitive);
		} else if ((textToCursor == null || !ScriptScope.isReadable(textToCursor)) && inTextMode(line)) {
			// Without a readable text, only the line tells.
			return Optional.empty();
		} else if (inVariableCompletionMode(line)) {
			return createVariableCompletions(textToCursor, contextVariables, prefix, caseSensitive);
		} else {
			return createDefaultCompletion(context, line, prefix, caseSensitive);
		}
	}

	private static Optional<List<CodeCompletion>> createDefaultCompletion(DisplayContext context, String line,
			String prefix, boolean caseSensitive) {
		Optional<List<CodeCompletion>> completions = createFunctionCompletions(context, line, caseSensitive);

		if (!completions.isPresent()) {
			return createDefaultFunctions(context, line, prefix, caseSensitive);
		}

		return completions;
	}

	private static Optional<List<CodeCompletion>> createDefaultFunctions(DisplayContext context, String line,
			String prefix, boolean caseSensitive) {
		int lastIndexOf = line.lastIndexOf(prefix);

		if (lastIndexOf >= 0) {
			if (lastIndexOf == 0
				|| !Character.isJavaIdentifierPart(line.charAt(lastIndexOf - 1))) {
				return Optional.of(createFunctionCompletionsInternal(context, prefix, caseSensitive));
			}
		}

		return Optional.empty();
	}

	/**
	 * Whether the given line-prefix ends with a (possibly empty) variable reference, i.e. a
	 * <code>$</code> optionally followed by identifier characters.
	 */
	public static boolean inVariableCompletionMode(String line) {
		return VARIABLE_PREFIX_PATTERN.matcher(line).find();
	}

	/**
	 * The in-scope variables (each with the leading <code>$</code>) matching the typed prefix.
	 *
	 * @param textToCursor
	 *        The script source up to the cursor.
	 * @param prefix
	 *        The completion prefix as computed by the editor; includes the leading <code>$</code>.
	 * @param caseSensitive
	 *        Whether prefix matching is case sensitive.
	 */
	public static List<String> matchingVariables(String textToCursor, String prefix, boolean caseSensitive) {
		return matchingVariables(textToCursor, Collections.emptyList(), prefix, caseSensitive);
	}

	/**
	 * Variant of {@link #matchingVariables(String, String, boolean)} that also offers the given
	 * context variables, which are always in scope (they wrap the whole script).
	 *
	 * @param contextVariables
	 *        Variable names (without <code>$</code>) provided by the surrounding context.
	 */
	public static List<String> matchingVariables(String textToCursor, Collection<String> contextVariables,
			String prefix, boolean caseSensitive) {
		String barePrefix = prefix.startsWith("$") ? prefix.substring(1) : prefix;

		LinkedHashSet<String> variables = new LinkedHashSet<>(TLScriptVariableScope.inScopeVariables(textToCursor));
		variables.addAll(contextVariables);

		List<String> result = new ArrayList<>();
		for (String variable : variables) {
			if (startsWith(variable, barePrefix, caseSensitive)) {
				result.add("$" + variable);
			}
		}
		return result;
	}

	private static Optional<List<CodeCompletion>> createVariableCompletions(String textToCursor,
			Collection<String> contextVariables, String prefix, boolean caseSensitive) {
		if (textToCursor == null && contextVariables.isEmpty()) {
			return Optional.empty();
		}
		String safeText = textToCursor == null ? "" : textToCursor;
		List<CodeCompletion> completions = new ArrayList<>();
		for (String variable : matchingVariables(safeText, contextVariables, prefix, caseSensitive)) {
			CodeCompletion completion = new CodeCompletion();
			completion.setName(variable);
			completion.setValue(variable);
			completions.add(completion);
		}
		return Optional.of(completions);
	}

	private static boolean inTLModelPartCompletionMode(String line) {
		return insideOf(line, "`", "[\\p{javaJavaIdentifierStart}\\p{javaJavaIdentifierPart}:.# ]");
	}

	/**
	 * Whether the cursor (end of the given line-prefix) is inside an open string literal.
	 *
	 * <p>
	 * The allowed-character class includes <code>$</code> so that a <code>$</code> typed inside a
	 * string is still recognized as being inside the string and does not trigger variable completion.
	 * </p>
	 */
	public static boolean inTextMode(String line) {
		String allowedCharacters = "[a-zA-Z0-9.{} $]";

		return insideOf(line, "\"", allowedCharacters) || insideOf(line, "'", allowedCharacters);
	}

	private static boolean insideOf(String line, String delimiter, String allowedCharacters) {
		String regex = createOddNumberOfDelimiterRegex(delimiter, allowedCharacters);

		Pattern pattern = Pattern.compile(regex);
		Matcher matcher = pattern.matcher(line);

		return matcher.matches();
	}

	private static String createOddNumberOfDelimiterRegex(String delimiter, String allowedCharacters) {
		String noDelimiterWord = "[^" + delimiter + "]*";

		return "^"
			+ "("
			+ noDelimiterWord
			+ "(?:"
			+ delimiter + allowedCharacters + "*" + delimiter + noDelimiterWord
			+ ")*"
			+ delimiter
			+ ")"
			+ allowedCharacters
			+ "*"
			+ "$";
	}

	private static Optional<List<CodeCompletion>> createFunctionCompletions(DisplayContext context, String line,
			boolean caseSensitive) {
		return getFunctionRegexResult(line).map(name -> {
			return createFunctionCompletionsInternal(context, name, caseSensitive);
		});
	}

	private static List<CodeCompletion> createFunctionCompletionsInternal(DisplayContext context, String prefix,
			boolean caseSensitive) {
		List<CodeCompletion> prefixMatches = new ArrayList<>();
		List<CodeCompletion> substringMatches = new ArrayList<>();

		for (String functionName : getFunctionNames()) {
			if (startsWith(functionName, prefix, caseSensitive)) {
				prefixMatches.add(createCodeCompletion(context, functionName));
			} else if (contains(functionName, prefix, caseSensitive)) {
				substringMatches.add(createCodeCompletion(context, functionName));
			}
		}

		prefixMatches.addAll(substringMatches);
		return prefixMatches;
	}

	private static CodeCompletion createCodeCompletion(DisplayContext context, String functionName) {
		CodeCompletion completion = new CodeCompletion();

		completion.setName(functionName);
		completion.setValue(functionName);
		completion.setSnippet(functionName + "($1)$2");

		TLScriptDocumentation.functionDocumentation(context, functionName).ifPresent(completion::setDocHTML);

		return completion;
	}

	private static CodeCompletion createCodeCompletion(TLNamed modelPart, ModelPartMatch matcher,
			boolean caseSensitive) {
		CodeCompletion completion = new CodeCompletion();

		String name = modelPart.getName();

		completion.setObject(modelPart);
		completion.setName(name);
		completion.setValue(name);
		completion.setSnippet(getTLModelPartCompletionSnippet(name, matcher.getLastNotEmptyMatch()));
		if (modelPart instanceof TLModelPart part) {
			TLScriptDocumentation.modelPartDocumentation(part).ifPresent(completion::setDocHTML);
		}

		return completion;
	}

	private static String getTLModelPartCompletionSnippet(String name, Optional<String> lastNotEmptyMatch) {
		return lastNotEmptyMatch.map(match -> {
			int lastIndexOf = match.lastIndexOf(".");
			if (lastIndexOf != -1) {
				return name.substring(lastIndexOf + 1);
			}
			return name;
		}).orElse(name);
	}

	private static Optional<List<CodeCompletion>> createTLModelPartCompletions(String line,
			boolean caseSensitive) {
		return getTLModelPartRegexResult(line).map(modelPartMatcher -> {
			return getMatchedTLModelPart(modelPartMatcher, caseSensitive).map(modelParts -> {
				return modelParts.stream()
					.map(modelPart -> createCodeCompletion(modelPart, modelPartMatcher, caseSensitive))
					.collect(Collectors.toList());
			}).orElse(Collections.emptyList());
		});
	}

	private static Optional<String> getFunctionRegexResult(String line) {
		String regex = "\\.(\\w*)$";

		Pattern pattern = Pattern.compile(regex);
		Matcher matcher = pattern.matcher(line);

		if (matcher.find()) {
			return Optional.of(matcher.group(1));
		} else {
			return Optional.empty();
		}
	}

	private static List<String> getFunctionNames() {
		return SearchBuilder.getInstance().getMethodNames();
	}

	private static Optional<ModelPartMatch> getTLModelPartRegexResult(String line) {
		String regex = createTLModelPartConstantRegEx();

		Pattern pattern = Pattern.compile(regex);
		Matcher matcher = pattern.matcher(line);

		if (matcher.find()) {
			return Optional.of(new ModelPartMatch(matcher.group(1), matcher.group(2), matcher.group(3)));
		} else {
			return Optional.empty();
		}
	}

	private static String createTLModelPartConstantRegEx() {
		return new TLRegexBuilder()
			.group().nonWord().or().startOfLine().endGroup().then(MODEL_SCOPE_SEPARATOR)
			.capture().javaIdentifier()
				.group().then(".").javaIdentifier().endGroup().zeroOrMore()
			.endCapture()
			.group().then(MODEL_TYPE_SEPARATOR)
				.capture().javaIdentifier()
					.group().then(".").javaIdentifier().endGroup().zeroOrMore()
				.endCapture()
			.endGroup().maybe()
			.group().then(MODEL_ATTRIBUTE_SEPARATOR)
				.capture().javaIdentifier().endCapture()
			.endGroup().maybe().endOfLine().toString();
	}

	private static Optional<Collection<TLNamed>> getMatchedTLModelPart(ModelPartMatch modelPart,
			boolean caseSensitive) {
		String module = modelPart.getModuleName();
		String type = modelPart.getTypeName();
		String attribute = modelPart.getAttributeName();

		if (module == null) {
			return getTLModelModules(StringServices.EMPTY_STRING, caseSensitive);
		} else if (type == null) {
			if (attribute == null) {
				return getTLModelModules(module, caseSensitive);
			} else {
				return getTLModuleSingletons(module, attribute, caseSensitive);
			}
		} else {
			if (attribute == null) {
				return getTLModelTypes(module, type, caseSensitive);
			} else {
				return getTLModelAttributes(module, type, attribute, caseSensitive);
			}
		}
	}

	private static Optional<Collection<TLNamed>> getTLModuleSingletons(String module, String attribute,
			boolean caseSensitive) {
		return getTLModule(module)
			.map(moduleTmp -> getAllPrefixedTLModelParts(moduleTmp.getSingletons().stream(), attribute, caseSensitive));
	}

	private static Optional<Collection<TLNamed>> getTLModelTypes(String module, String type,
			boolean caseSensitive) {
		return getTLModule(module)
			.map(moduleTmp -> getAllPrefixedTLModelParts(getAllTypeNameStream(moduleTmp), type, caseSensitive));
	}

	private static Optional<Collection<TLNamed>> getTLModelModules(String module, boolean caseSensitive) {
		return Optional.of(getAllPrefixedTLModelParts(getAllModuleNameStream(), module, caseSensitive));
	}

	private static Optional<Collection<TLNamed>> getTLModelAttributes(String module, String type, String attribute,
			boolean caseSensitive) {
		return getTLStructuredType(module, type)
			.map(tlType -> getAllPrefixedTLModelParts(
				getTLModelAttributeStream((TLStructuredType) tlType), attribute, caseSensitive));
	}

	private static Optional<TLType> getTLStructuredType(String module, String type) {
		return getTLType(module, type).filter(tlType -> tlType instanceof TLStructuredType);
	}

	private static Collection<TLNamed> getAllPrefixedTLModelParts(Stream<? extends TLNamed> parts, String prefix,
			boolean caseSensitive) {
		List<TLNamed> prefixMatches = new ArrayList<>();
		List<TLNamed> substringMatches = new ArrayList<>();

		parts.forEach(tlModelPart -> {
			String name = tlModelPart.getName();
			if (startsWith(name, prefix, caseSensitive)) {
				prefixMatches.add(tlModelPart);
			} else if (contains(name, prefix, caseSensitive)) {
				substringMatches.add(tlModelPart);
			}
		});

		prefixMatches.addAll(substringMatches);
		return prefixMatches;
	}

	private static boolean startsWith(String text, String prefix, boolean caseSensitive) {
		if (caseSensitive) {
			return text.startsWith(prefix);
		}

		return text.toUpperCase().startsWith(prefix.toUpperCase());
	}

	private static boolean contains(String text, String prefix, boolean caseSensitive) {
		if (prefix.isEmpty()) {
			return false;
		}
		if (caseSensitive) {
			return text.contains(prefix);
		}

		return text.toUpperCase().contains(prefix.toUpperCase());
	}

	private static Optional<TLType> getTLType(String moduleName, String typeName) {
		return Optional.ofNullable(TLModelUtil.findType(moduleName, typeName));
	}

	private static Optional<TLModule> getTLModule(String moduleName) {
		try {
			return Optional.ofNullable(TLModelUtil.findModule(moduleName));
		} catch (TopLogicException exception) {
			return Optional.empty();
		}
	}

	private static Stream<? extends TLTypePart> getTLModelAttributeStream(TLStructuredType modelPart) {
		if (modelPart instanceof TLEnumeration) {
			return ((TLEnumeration) modelPart).getClassifiers().stream();
		}

		return modelPart.getAllParts().stream();
	}

	private static Stream<? extends TLType> getAllTypeNameStream(TLModule module) {
		return module.getTypes().stream().filter(type -> !(type instanceof TLAssociation));
	}

	private static Stream<TLModule> getAllModuleNameStream() {
		return ModelService.getApplicationModel().getModules().stream();
	}

	private static void orderCompletions(List<CodeCompletion> completions) {
		completions.sort(CompletionByNameComparator.INSTANCE);

		for (int i = 0; i < completions.size(); i++) {
			completions.get(i).setScore(completions.size() - i);
		}
	}
}
