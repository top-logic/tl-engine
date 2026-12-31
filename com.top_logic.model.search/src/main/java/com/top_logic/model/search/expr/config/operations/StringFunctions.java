/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.config.operations.regex.Match;
import com.top_logic.model.search.expr.config.operations.string.I18NConstants;
import com.top_logic.model.search.expr.visit.Copy;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions computing and comparing strings.
 */
@ScriptPrefix("")
public class StringFunctions extends TLScriptFunctions {

	/**
	 * Converts and concatenates all specified values using the label provider registered in the
	 * system for the given type. Set values are automatically smoothed.
	 *
	 * <pre>toString("Greetings", 4, list("you", "!"))</pre>
	 *
	 * <p>
	 * <b>Output:</b> Greetings4you!
	 * </p>
	 *
	 * <p>
	 * This result is composed of three parts. The first part is the string Greetings, the second is
	 * the number 4 and finally the last part is the list("you", "!") consisting of two more strings.
	 * All these elements are combined to the result string. All lists are unpacked and only their
	 * elements are considered.
	 * </p>
	 *
	 * @param values
	 *        The values to be concatenated. Type: Number/string/boolean/object/collection.
	 * @return A string representing the concatenation of all specified <code>values</code>.
	 */
	@Label("Convert to string")
	@SideEffectFree
	@CallDependent(ConstantForPrimitives.class)
	public static String toString(Object... values) {
		Object base = values[0];
		if (values.length > 1 || base instanceof Collection<?>) {
			StringBuilder result = new StringBuilder();
			for (Object value : values) {
				append(result, value);
			}
			return result.toString();
		} else {
			return asString(base);
		}
	}

	private static void append(StringBuilder result, Object value) {
		if (value instanceof Collection<?> collection) {
			for (Object element : collection) {
				append(result, element);
			}
		} else {
			result.append(asString(value));
		}
	}

	/**
	 * {@link CallProperties} of {@link StringFunctions#toString(Object...)}: The string of an object may
	 * depend on the language of the current user.
	 */
	public static final class ConstantForPrimitives implements CallProperties {
		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			for (Object argument : arguments) {
				if (!isPrimitive(argument)) {
					return false;
				}
			}
			return true;
		}

		private static boolean isPrimitive(Object value) {
			return value == null || value instanceof Number || value instanceof CharSequence
				|| value instanceof Boolean || value instanceof Character;
		}
	}

	/**
	 * Specifies the number of characters in the string <code>string</code>.
	 *
	 * <pre>length("Hello world!")</pre>
	 *
	 * <p>
	 * <b>Output:</b> 12
	 * </p>
	 *
	 * @param string
	 *        String whose length is to be calculated. Type: String.
	 * @return The number of characters in <code>string</code>.
	 */
	@Label("Length")
	public static SearchExpression length(@Mandatory SearchExpression string) {
		return SearchExpressionFactory.length(string);
	}

	/**
	 * All letters of the <code>string</code> string will be converted to lowercase.
	 *
	 * <pre>toLowerCase("HELLO WORLD!")</pre>
	 *
	 * <p>
	 * <b>Output:</b> hello world!
	 * </p>
	 *
	 * @param string
	 *        String that is to be converted.
	 * @return <code>string</code> in lowercase.
	 */
	@Label("Convert to lowercase")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String toLowerCase(@Mandatory String string) {
		return asString(string).toLowerCase();
	}

	/**
	 * All letters of the <code>string</code> string will be converted to uppercase.
	 *
	 * <pre>toUpperCase("Hello world!")</pre>
	 *
	 * <p>
	 * <b>Output:</b> HELLO WORLD!
	 * </p>
	 *
	 * @param string
	 *        String whose characters are to be converted.
	 * @return <code>string</code> to uppercase.
	 */
	@Label("Convert to uppercase")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String toUpperCase(@Mandatory String string) {
		return asString(string).toUpperCase();
	}

	/**
	 * Removes all white space (spaces, tabs, line breaks, and other Unicode white space characters)
	 * at the beginning and at the end of the string <code>string</code>. White space inside the
	 * string is kept.
	 *
	 * <p>
	 * If <code>string</code> is <code>null</code>, the result is <code>null</code>. Other values are
	 * converted to a string first.
	 * </p>
	 *
	 * <pre>trim("  Hello  world!  ")</pre>
	 *
	 * <p>
	 * <b>Output:</b> "Hello world!"
	 * </p>
	 *
	 * @param string
	 *        String from which the white space is to be removed. Type: String.
	 * @return <code>string</code> without leading and trailing white space, or <code>null</code> if
	 *         <code>string</code> is <code>null</code>.
	 */
	@Label("Remove white space")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String trim(@Mandatory Object string) {
		String text = asString(string, null);
		return text == null ? null : text.strip();
	}

	/**
	 * Removes all white space (spaces, tabs, line breaks, and other Unicode white space characters)
	 * at the beginning of the string <code>string</code>. White space inside the string is kept.
	 *
	 * <p>
	 * If <code>string</code> is <code>null</code>, the result is <code>null</code>. Other values are
	 * converted to a string first.
	 * </p>
	 *
	 * <pre>trimStart("  Hello  world!  ")</pre>
	 *
	 * <p>
	 * <b>Output:</b> "Hello world! "
	 * </p>
	 *
	 * @param string
	 *        String from which the white space is to be removed. Type: String.
	 * @return <code>string</code> without leading white space, or <code>null</code> if <code>string</code>
	 *         is <code>null</code>.
	 */
	@Label("Remove leading white space")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String trimStart(@Mandatory Object string) {
		String text = asString(string, null);
		return text == null ? null : text.stripLeading();
	}

	/**
	 * Removes all white space (spaces, tabs, line breaks, and other Unicode white space characters)
	 * at the end of the string <code>string</code>. White space inside the string is kept.
	 *
	 * <p>
	 * If <code>string</code> is <code>null</code>, the result is <code>null</code>. Other values are
	 * converted to a string first.
	 * </p>
	 *
	 * <pre>trimEnd("  Hello  world!  ")</pre>
	 *
	 * <p>
	 * <b>Output:</b> " Hello world!"
	 * </p>
	 *
	 * @param string
	 *        String from which the white space is to be removed. Type: String.
	 * @return <code>string</code> without trailing white space, or <code>null</code> if <code>string</code>
	 *         is <code>null</code>.
	 */
	@Label("Remove trailing white space")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String trimEnd(@Mandatory Object string) {
		String text = asString(string, null);
		return text == null ? null : text.stripTrailing();
	}

	/**
	 * Cuts a range from the string <code>string</code>.
	 *
	 * <p>
	 * <b>Cut without to</b>
	 * </p>
	 *
	 * <pre>subString("Hello world!", 6)</pre>
	 *
	 * <p>
	 * <b>Output:</b> world!
	 * </p>
	 *
	 * <p>
	 * The index of the letter "w" is 6. It is cut from there to the end.
	 * </p>
	 *
	 * <p>
	 * <b>Cut with to</b>
	 * </p>
	 *
	 * <pre>subString("Hello world!", 6, 11)</pre>
	 *
	 * <p>
	 * <b>Output:</b> world
	 * </p>
	 *
	 * <p>
	 * The index of the letter "w" is 6, that of the exclamation mark is 11.
	 * </p>
	 *
	 * <p>
	 * <b>Cut from the back without to</b>
	 * </p>
	 *
	 * <pre>subString("123456789", -3)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 789
	 * </p>
	 *
	 * <p>
	 * The third index is selected from behind, i.e. 7.
	 * </p>
	 *
	 * <p>
	 * <b>Cut from behind with to</b>
	 * </p>
	 *
	 * <pre>subString("123456789", -4, -1)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 678
	 * </p>
	 *
	 * <p>
	 * The fourth index 6 is selected from behind and cut to the last index 8.
	 * </p>
	 *
	 * @param string
	 *        The string from which a range is to be cut.
	 * @param from
	 *        The index of the first letter to be cut (inclusive). The first letter has the index
	 *        <code>0</code>. A negative number is calculated from the end of the string. Type: Number.
	 * @param to
	 *        The index of the letter that directly follows the last letter to be cut (exclusive). A
	 *        negative number is calculated from the end of the string. Type: Number. Default: It will be
	 *        cut from the index <code>from</code> to the end of the string.
	 * @return The range of the string <code>string</code>, bounded by <code>from</code> and <code>to</code>.
	 */
	@Label("Cut areas")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String subString(@Mandatory String string, @IntDefault(0) Object from, Object to) {
		String text = asString(string);
		int beginIndex = toIndex(text, asInt(CALL, from));
		int endIndex = to == null ? text.length() : toIndex(text, asInt(CALL, to));

		// Special case for using the semantics "negative indices count from the end of the list".
		// (Negative) zero means the end of the list, if the range would be invalid otherwise.
		if (endIndex == 0 && endIndex < beginIndex) {
			endIndex = text.length();
		}
		try {
			return text.substring(beginIndex, endIndex);
		} catch (IndexOutOfBoundsException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_INVALID_STRING_INDEX__STR_START_STOP_EXPR.fill(text, beginIndex, endIndex, CALL));
		}
	}

	/** A negative index counts from the end of the string. */
	private static int toIndex(String text, int index) {
		return index < 0 ? text.length() + index : index;
	}

	/**
	 * Splits an input string into a list of strings using a given separator. Every occurrence of the
	 * separator string is searched for in the input string and the character strings between the
	 * separators are returned as a list.
	 *
	 * <p>
	 * <b>Standard separator</b>
	 * </p>
	 *
	 * <pre>"a, b, c".split()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>["a", "b", "c"]</code>
	 * </p>
	 *
	 * <p>
	 * The list of comma-separated words from the input.
	 * </p>
	 *
	 * <p>
	 * <b>With separator</b>
	 * </p>
	 *
	 * <pre>"Hello world and hello moon!".split(" ")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>["Hello", "world", "and", "hello", "moon!"]</code>
	 * </p>
	 *
	 * <p>
	 * The space-separated words from the input.
	 * </p>
	 *
	 * <p>
	 * <b>With regular expression</b>
	 * </p>
	 *
	 * <pre>"a --- b - c -- d".split(regex("-+"))</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>["a", "b", "c", "d"]</code>
	 * </p>
	 *
	 * <p>
	 * The words in the input separated by any number of minus signs.
	 * </p>
	 *
	 * <p>
	 * <b>Without trimming</b>
	 * </p>
	 *
	 * <pre>"a, b, c".split(trim:false)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>["a", " b", " c"]</code>
	 * </p>
	 *
	 * <p>
	 * Exactly the character strings between the separators. There is a space before each of the
	 * characters <code>b</code> and <code>c</code>.
	 * </p>
	 *
	 * <p>
	 * <b>With limit</b>
	 * </p>
	 *
	 * <pre>"a, b, c".split(limit:1)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>["a", "b, c"]</code>
	 * </p>
	 *
	 * <p>
	 * The character string is only separated once.
	 * </p>
	 *
	 * @param input
	 *        The character string to be split
	 * @param separator
	 *        The separator to be used to split the input string. Type: String/regular expression.
	 * @param trim
	 *        Whether to remove spaces at the beginning and end of the result entries.
	 * @param limit
	 *        Determines the maximum number of elements in the result. At <code>0</code>, the string is
	 *        split as many times as possible. Type: Integer.
	 * @return The character strings between the separators found in the input string. Type: List of
	 *         character strings.
	 */
	@Label("Split")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Object split(@Mandatory String input, @StringDefault(",") Object separator,
			@BooleanDefault(true) boolean trim, @IntDefault(0) Object limit) {
		String text = asString(input);
		int maxParts = asInt(CALL, limit);
		if (separator == null) {
			return text;
		}

		Pattern pattern = separator instanceof Pattern regex ? regex
			: Pattern.compile(Pattern.quote(asString(separator)));
		List<String> result = List.of(pattern.split(text, maxParts));
		return trim ? result.stream().map(String::strip).toList() : result;
	}

	/**
	 * Joins a character string from the given list entries. A separator is inserted between each
	 * entry. Optionally, a prefix or suffix can be added at the beginning and end.
	 *
	 * <p>
	 * <b>Example 1: Output</b>
	 * </p>
	 *
	 * <pre>[1, 2, 3].join()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>"1, 2, 3"</code>
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>[1, 2, 3].join(separator: "; ", prefix: "{", suffix: "}");</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>"{1; 2; 3}"</code>
	 * </p>
	 *
	 * @param input
	 *        The values to be converted into a character string. Type: List of values.
	 * @param separator
	 *        The separator to be inserted between the individual values.
	 * @param prefix
	 *        The optional prefix to be added at the beginning of the result.
	 * @param suffix
	 *        The optional suffix to be added at the end of the result.
	 * @return All given values are concatenated and separated with a separator.
	 */
	@Label("Join")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String join(@Mandatory Object input, @StringDefault(", ") String separator,
			@StringDefault("") String prefix, @StringDefault("") String suffix) {
		StringBuilder result = new StringBuilder();
		result.append(asString(prefix));
		appendAll(result, asCollection(input), true, asString(separator));
		result.append(asString(suffix));
		return result.toString();
	}

	private static boolean appendAll(StringBuilder result, Collection<?> input, boolean first, String separator) {
		for (Object element : input) {
			if (element instanceof Collection<?> collection) {
				// Flatten.
				first = appendAll(result, collection, first, separator);
			} else {
				if (first) {
					first = false;
				} else {
					result.append(separator);
				}
				result.append(asString(element));
			}
		}
		return first;
	}

	/**
	 * <b>Syntax</b>
	 *
	 * <pre>encodeXML(input: $stringToEncode)</pre>
	 *
	 * <p>
	 * Converts special XML characters in a string into their corresponding XML entities to ensure
	 * safe use in XML content.
	 * </p>
	 *
	 * <pre>encodeXML("&lt;text&gt;test&lt;/text&gt;")</pre>
	 *
	 * <p>
	 * <b>Output:</b> &amp;lt;text&amp;gt;test&amp;lt;/text&amp;gt;
	 * </p>
	 *
	 * @param input
	 *        The character string to be encoded, which may contain special XML characters.
	 * @return The XML-encoded string in which all special XML characters have been replaced by their
	 *         corresponding entities.
	 */
	@Label("XML encoding")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String encodeXML(@Mandatory String input) {
		return TagUtil.encodeXMLAttribute(asString(input));
	}

	/**
	 * Compares the strings <code>string1</code> and <code>string2</code> for equality.
	 *
	 * <p>
	 * <b>Simple comparison</b>
	 * </p>
	 *
	 * <pre>isStringEqual("Hello world!", "Hello world!")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Case sensitive comparison 1</b>
	 * </p>
	 *
	 * <pre>isStringEqual("Hello world!", "Hello world!", true)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Case sensitive comparison 2</b>
	 * </p>
	 *
	 * <pre>isStringEqual("Hello world!", "hello world!", true)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * @param string1
	 *        A string to check if it matches <code>string2</code>. Type: String.
	 * @param string2
	 *        A string to check if it matches <code>string1</code>. Type: String.
	 * @param caseSensitive
	 *        Determines whether case sensitivity should be considered. Type: Boolean.
	 * @return Whether <code>string1</code> matches <code>string2</code>.
	 */
	@Label("Equality")
	public static SearchExpression isStringEqual(@Mandatory SearchExpression string1,
			@Mandatory SearchExpression string2, @BooleanDefault(false) SearchExpression caseSensitive) {
		return byCase(caseSensitive, string1, string2, SearchExpressionFactory::isStringEqual);
	}

	/**
	 * Compares the two strings <code>string1</code> and <code>string2</code> lexicographically. The
	 * comparison is done character by character. As soon as a character of <code>string1</code> is
	 * greater than the character at the same position of <code>string2</code>, <code>true</code> is
	 * returned.
	 *
	 * <p>
	 * <b>Simple comparison</b>
	 * </p>
	 *
	 * <pre>isStringGreater("def", "abc")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Identical strings</b>
	 * </p>
	 *
	 * <pre>isStringGreater("abc" "abc")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * <b>Different character length</b>
	 * </p>
	 *
	 * <pre>isStringGreater("g", "abcdef")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * The fact that the first string is shorter than the second is irrelevant in the comparison.
	 * </p>
	 *
	 * <p>
	 * <b>Non-Casesensitive comparison</b>
	 * </p>
	 *
	 * <pre>isStringGreater("abc", "ABC")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * Since no case sensitivity is applied, both strings are the same size.
	 * </p>
	 *
	 * <p>
	 * <b>Casesensitive comparison</b>
	 * </p>
	 *
	 * <pre>isStringGreater("abc", "ABC", true)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * a is greater than A.
	 * </p>
	 *
	 * @param string1
	 *        The string to compare <code>string2</code> with. Type: String.
	 * @param string2
	 *        The string to compare <code>string1</code> with. Type: String.
	 * @param caseSensitive
	 *        Determines whether case sensitivity should be considered. Type: Boolean.
	 * @return Whether <code>string1</code> is lexicographically greater than <code>string2</code>.
	 */
	@Label("Comparison")
	public static SearchExpression isStringGreater(@Mandatory SearchExpression string1,
			@Mandatory SearchExpression string2, @BooleanDefault(false) SearchExpression caseSensitive) {
		return byCase(caseSensitive, string1, string2, SearchExpressionFactory::isStringGreater);
	}

	/**
	 * Checks if <code>string1</code> starts with the string <code>string2</code>.
	 *
	 * <p>
	 * <b>Simple test</b>
	 * </p>
	 *
	 * <pre>stringStartsWith("Hello world", "Hello")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Case sensitive test 1</b>
	 * </p>
	 *
	 * <pre>stringStartsWith("Hello world", "Hello", true)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * <b>Case sensitive test 2</b>
	 * </p>
	 *
	 * <pre>stringStartsWith("Hello world", "hello", true)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * @param string1
	 *        A string for which it is checked whether it starts with <code>string2</code>. Type: String.
	 * @param string2
	 *        A string for which it is checked whether it is at the beginning of <code>string1</code>. Type:
	 *        String.
	 * @param caseSensitive
	 *        Determines whether case sensitivity should also be used. Type: Boolean.
	 * @return Whether <code>string1</code> starts with <code>string2</code>.
	 */
	@Label("Prefix test")
	public static SearchExpression stringStartsWith(@Mandatory SearchExpression string1,
			@Mandatory SearchExpression string2, @BooleanDefault(false) SearchExpression caseSensitive) {
		return byCase(caseSensitive, string1, string2, SearchExpressionFactory::stringStartsWith);
	}

	/**
	 * Checks if <code>string1</code> contains the string <code>string2</code>.
	 *
	 * <p>
	 * <b>Simple comparison</b>
	 * </p>
	 *
	 * <pre>stringContains("Hello world", "hello")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Case sensitive comparison 1</b>
	 * </p>
	 *
	 * <pre>stringContains("Hello world", "hello", true)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * <b>Case sensitive comparison 2</b>
	 * </p>
	 *
	 * <pre>stringContains("Hello world", "Hello", true)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * @param string1
	 *        A string for which it should be checked whether it contains <code>string2</code>. Type:
	 *        String.
	 * @param string2
	 *        A string for which to check whether it is contained in <code>string1</code>. Type: String.
	 * @param caseSensitive
	 *        Determines whether case sensitivity should also be checked. Type: Boolean.
	 * @return Whether <code>string1</code> contains the string <code>string2</code>.
	 */
	@Label("Containment test")
	public static SearchExpression stringContains(@Mandatory SearchExpression string1,
			@Mandatory SearchExpression string2, @BooleanDefault(false) SearchExpression caseSensitive) {
		return byCase(caseSensitive, string1, string2, SearchExpressionFactory::stringContains);
	}

	/**
	 * Checks if <code>string1</code> ends with the string <code>string2</code>.
	 *
	 * <p>
	 * <b>Simple test</b>
	 * </p>
	 *
	 * <pre>stringEndsWith("Hello world", "world")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Case sensitive test 1</b>
	 * </p>
	 *
	 * <pre>stringEndsWith("Hello world", "world", true)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Case sensitive test 2</b>
	 * </p>
	 *
	 * <pre>stringEndsWith("Hello world", "World", true)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * @param string1
	 *        A string for which it is checked whether it ends with <code>string2</code>. Type: String.
	 * @param string2
	 *        A string for which it is checked whether it is at the end of <code>string1</code>. Type:
	 *        String.
	 * @param caseSensitive
	 *        Determines whether case sensitivity should also be used. Type: Boolean.
	 * @return Whether <code>string1</code> ends with <code>string2</code>.
	 */
	@Label("Suffix test")
	public static SearchExpression stringEndsWith(@Mandatory SearchExpression string1,
			@Mandatory SearchExpression string2, @BooleanDefault(false) SearchExpression caseSensitive) {
		return byCase(caseSensitive, string1, string2, SearchExpressionFactory::stringEndsWith);
	}

	private interface Comparison {
		SearchExpression create(SearchExpression string1, SearchExpression string2, boolean caseSensitive);
	}

	private static SearchExpression byCase(SearchExpression caseSensitive, SearchExpression string1,
			SearchExpression string2, Comparison comparison) {
		return SearchExpressionFactory.ifElse(caseSensitive,
			comparison.create(string1, string2, true),
			comparison.create(Copy.copy(string1), Copy.copy(string2), false));
	}

	/**
	 * Generates a regular expression pattern from the given string. The pattern can be applied to
	 * strings using the {@link #regexSearch regexSearch()} and {@link #regexReplace regexReplace()}
	 * expressions.
	 *
	 * <p>
	 * <b>Letters and numbers</b>
	 * </p>
	 *
	 * <pre>regex("[A-Za-z0-9]")</pre>
	 *
	 * <p>
	 * <b>Output:</b> Pattern for any Latin letter or number.
	 * </p>
	 *
	 * <p>
	 * <b>Numbers</b>
	 * </p>
	 *
	 * <pre>regex("[0-9]")</pre>
	 *
	 * <p>
	 * <b>Output:</b> Pattern for any digit.
	 * </p>
	 *
	 * @param string
	 *        A regex expression from which the pattern should be created. Type: String.
	 * @return A regular expression pattern that can be applied to string.
	 */
	@Label("Create pattern")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static Pattern regex(@Mandatory Object string) {
		return Pattern.compile(asString(notNull(argument(0), string)));
	}

	/**
	 * Searches for matches to the given pattern in the given text. The pattern is created from a
	 * string using the {@link #regex regex()} expression. The result of the search is a list of search
	 * hits in the given text. A search hit can be accessed with the expressions
	 * {@link #regexGroup regexGroup()}, {@link #regexStart regexStart()} and {@link #regexEnd regexEnd(} ).
	 *
	 * <pre>regexSearch(regex("[0-9]"), "H3ll0 w0rld!")</pre>
	 *
	 * <p>
	 * <b>Output:</b> List of elements [3, 0, 0]
	 * </p>
	 *
	 * @param pattern
	 *        The regex pattern to use to perform the search on <code>text</code>. See
	 *        {@link #regex Create pattern}
	 * @param text
	 *        The string to apply the search to using the regex pattern.
	 * @return A set of all results that match the regex pattern.
	 */
	@Label("Search")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static List<Match> regexSearch(@Mandatory Object pattern, @Mandatory String text) {
		if (text == null) {
			return null;
		}
		Matcher matcher = ((Pattern) pattern).matcher(text);
		List<Match> result = new ArrayList<>();
		while (matcher.find()) {
			result.add(Match.from(text, matcher));
		}
		return result;
	}

	/**
	 * Replaces the occurrences of the given pattern in the given text with the given replacement.
	 * The replacement can be either a string or a function.
	 *
	 * <p>
	 * If the replacement is a string, every search hit in the given text will be replaced by the
	 * given replacement string.
	 * </p>
	 *
	 * <p>
	 * If the replacement string contains back references (<code>$1</code>, <code>$2</code>,...),
	 * they are replaced with the text hit by the referenced group.
	 * </p>
	 *
	 * <p>
	 * If the replacement is a function, it is called with each search hit and generates a dynamic
	 * replacement text. The return value of the function can also contain back references.
	 * </p>
	 *
	 * <p>
	 * <b>Simple replace</b>
	 * </p>
	 *
	 * <pre>regex("a(b+)").regexReplace("XXXabbbYYY", "_")</pre>
	 *
	 * <p>
	 * <b>Output:</b> XXX_YY
	 * </p>
	 *
	 * <p>
	 * The only search hit "abbb" is replaced with a "_".
	 * </p>
	 *
	 * <p>
	 * <b>Replace with reference</b>
	 * </p>
	 *
	 * <pre>regex("a(b+)").regexReplace("XXXabbbYYY", "_$1_")</pre>
	 *
	 * <p>
	 * <b>Output:</b> XXX_bbb_YY
	 * </p>
	 *
	 * <p>
	 * The reference <code>$1</code> refers to the first group (b+). The search hit "abbb" is
	 * replaced by the content of the group "bbb", which is additionally enclosed by "_".
	 * </p>
	 *
	 * <p>
	 * <b>Replace with function</b>
	 * </p>
	 *
	 * <pre>regex("a(b+)").regexReplace("XXXabbbYYY", m -&gt; $m.regexGroup(1).length())</pre>
	 *
	 * <p>
	 * <b>Output:</b> XXX3YY
	 * </p>
	 *
	 * <p>
	 * The search hit "abbb" is replaced by the length of the first group (b+), which equals 3.
	 * </p>
	 *
	 * @param pattern
	 *        The regex pattern to use to search for the string to replace.
	 * @param text
	 *        The text by which to search for matching search hits to replace.
	 * @param replacement
	 *        Specifies how the search hits should be replaced.
	 * @return The text in which all search hits were replaced.
	 */
	@Label("Replace")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String regexReplace(@Mandatory Object pattern, String text, Function<Match, Object> replacement) {
		if (text == null) {
			return null;
		}
		Matcher matcher = ((Pattern) pattern).matcher(text);
		StringBuilder result = new StringBuilder();
		while (matcher.find()) {
			Object value = replacement == null ? null : replacement.apply(Match.from(text, matcher));
			matcher.appendReplacement(result, asString(value));
		}
		matcher.appendTail(result);
		return result.toString();
	}

	/**
	 * Returns the substrings of the search hits <code>match</code>. These are selected by groups
	 * defined in the regex expression enclosed by <code>()</code>.
	 *
	 * <p>
	 * <b>Without index</b>
	 * </p>
	 *
	 * <pre>regex('ab+').regexSearch("XXXabbbYYYabb").regexGroup()</pre>
	 *
	 * <p>
	 * <b>Output: </b>["abbb", "abb"]
	 * </p>
	 *
	 * <p>
	 * Since no index was specified for the group, the search will be fully returned.
	 * </p>
	 *
	 * <p>
	 * <b>With index</b>
	 * </p>
	 *
	 * <pre>regex('a(b+)').regexSearch("XXXabbbYYYabb").regexGroup(1)</pre>
	 *
	 * <p>
	 * <b>Output: [</b>"bbb", "bb"]
	 * </p>
	 *
	 * <p>
	 * Only the substrings of group 1, i.e. (b+) are returned.
	 * </p>
	 *
	 * @param match
	 *        The list of {@link #regexSearch search hits} from which only a substring should be selected.
	 * @param index
	 *        Only groups with the index will be considered. Type: Number.
	 * @return A set of substrings of the search hits. Type: Set.
	 */
	@Label("Search hit group")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.STRING_TYPE)
	public static Object regexGroup(@Mandatory Object match, @IntDefault(0) Object index) {
		return ofGroup(match, index, Match::value);
	}

	/**
	 * Returns the start position of the given {@link #regexSearch search hit} in the search text.
	 *
	 * <p>
	 * <b>Without index</b>
	 * </p>
	 *
	 * <pre>regex("ab+").regexSearch("XXXabbbYYYabb").regexStart()</pre>
	 *
	 * <p>
	 * <b>Output:</b> [3, 10]
	 * </p>
	 *
	 * <p>
	 * The <code>a</code> of the first search hit has position 3 in the string (counting starts at
	 * 0). The <code>a</code> of the second search hit has the position 10 in the string.
	 * </p>
	 *
	 * <p>
	 * <b>With index</b>
	 * </p>
	 *
	 * <pre>regex("a(b+)").regexSearch("XXXabbbYYYabb").regexStart(1)</pre>
	 *
	 * <p>
	 * <b>Output:</b> [4, 11]
	 * </p>
	 *
	 * <p>
	 * Only the group (b+) is considered instead of the whole search hit. The <code>b</code> of the
	 * first search hit has the position 4 in the string. The <code>b</code> of the second search hit
	 * has the position 11 in the string.
	 * </p>
	 *
	 * @param match
	 *        The list of {@link #regexSearch search hits} from which the start positions are to be
	 *        determined.
	 * @param index
	 *        Only groups with the index will be considered. Type: Number.
	 * @return A set with starting positions for each search hit. Type: Set.
	 */
	@Label("Hit start position")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Object regexStart(@Mandatory Object match, @IntDefault(0) Object index) {
		return ofGroup(match, index, (m, group) -> toNumber(m.group(group).getStart()));
	}

	/**
	 * Returns the final position of the given {@link #regexSearch search hit} in the search text.
	 *
	 * <p>
	 * <b>Without index</b>
	 * </p>
	 *
	 * <pre>regex("b+a").regexSearch("XXXbbbaYYYbba").regexEnd()</pre>
	 *
	 * <p>
	 * <b>Output:</b> [7, 13]
	 * </p>
	 *
	 * <p>
	 * The character after the <code>a</code> of the first search hit has position 7 in the string
	 * (counting starts at 0). The character after the <code>a</code> of the second search hit has
	 * position 10 in the string.
	 * </p>
	 *
	 * <p>
	 * <b>With index</b>
	 * </p>
	 *
	 * <pre>regex("(b+)a").regexSearch("XXXbbbaYYYbba").regexEnd(1)</pre>
	 *
	 * <p>
	 * <b>Output:</b> [6, 12]
	 * </p>
	 *
	 * <p>
	 * Only the group (b+) is considered instead of the whole search hit. The character after the
	 * last <code>b</code> of the first search hit has position 4 in the string. The character after
	 * the last <code>b</code> of the second search hit has position 11 in the string.
	 * </p>
	 *
	 * @param match
	 *        The list of {@link #regexSearch search hits} from which the start positions are to be
	 *        determined.
	 * @param index
	 *        Only groups with the index will be considered. Type: Number.
	 * @return A set with end positions for each search hit. Type: Set.
	 */
	@Label("Hit end position")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Object regexEnd(@Mandatory Object match, @IntDefault(0) Object index) {
		return ofGroup(match, index, (m, group) -> toNumber(m.group(group).getEnd()));
	}

	private static Object ofGroup(Object match, Object index, BiFunction<Match, Integer, Object> value) {
		if (match == null) {
			return null;
		}
		Integer group = asInt(CALL, index);
		if (match instanceof Collection<?> matches) {
			return matches.stream().map(m -> value.apply((Match) m, group)).collect(Collectors.toList());
		}
		return value.apply((Match) match, group);
	}

}
