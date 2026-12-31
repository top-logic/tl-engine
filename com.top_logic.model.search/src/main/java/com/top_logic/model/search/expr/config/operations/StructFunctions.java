/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.I18NConstants.ERROR_NOT_A_STRUCT__VAL_EXPR;
import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.config.operations.cache.I18NConstants.ERROR_MULTIPLE_VALUES_WITH_SAME_KEY__KEY_V1_V2_EXPR;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.ResultGroups;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.operations.struct.I18NConstants;
import com.top_logic.model.search.expr.config.operations.struct.StructType;
import com.top_logic.model.search.expr.config.operations.struct.StructValue;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions creating and reading dictionaries.
 */
@ScriptPrefix("")
public class StructFunctions extends TLScriptFunctions {

	/**
	 * A dictionary type creates dictionaries with predefined keys. A dictionary type can be used to
	 * create multiple dictionaries with the same keys but different values (see
	 * {@link #newStruct Dictionary creation}).
	 *
	 * <p>
	 * The following expressions are equivalent:
	 * </p>
	 *
	 * <pre>structType("one", "two", "three")
	 *  .newStruct(1, 2, 3)</pre>
	 *
	 * <pre>{
	 *   "one": 1,
	 *   "two": 2,
	 *   "three": 3
	 * }</pre>
	 *
	 * <p>
	 * If the only argument is a list, its elements are the keys, in the order of the list. This way,
	 * a script can create a dictionary type whose keys are only known at runtime. A set is not
	 * unpacked, since its order is not defined: it is a single key. The values of a dictionary
	 * created from such a type can be given as a list as well (see {@link #newStruct Dictionary creation}).
	 * </p>
	 *
	 * <p>
	 * <b>Multilingual dictionary</b>
	 * </p>
	 *
	 * <pre>{
	 *   eng = structType("Hello", "Goodbye");
	 *   fr = $eng.newStruct("Bonjour", "Au revoir");
	 *   ger = $eng.newStruct("Hallo", "Tschüss");
	 *   $ger["Hello"];
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> Hallo
	 * </p>
	 *
	 * <p>
	 * Generates dictionaries for the different translations.
	 * </p>
	 *
	 * <p>
	 * <b>Keys from a list</b>
	 * </p>
	 *
	 * <pre>{
	 *   keys = list("name", "size");
	 *   type = structType($keys);
	 *   $type.newStruct(list("Hello", 5));
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A dictionary with the key <code>"name"</code> for the value
	 * <code>"Hello"</code> and the key <code>"size"</code> for the value <code>5</code>.
	 * </p>
	 *
	 * <p>
	 * The keys are given as a list, which can be computed at runtime.
	 * </p>
	 *
	 * @param key
	 *        A key of the dictionary. A list as the only argument gives the keys as its elements. Type:
	 *        Number/string/boolean/business object/set.
	 * @return A dictionary type that can be further used for {@link #newStruct Dictionary creation}.
	 */
	@Label("Dictionary type")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static StructType structType(Object... key) {
		if (key.length == 1 && key[0] instanceof List<?> keys) {
			return new StructType(CALL, keys.toArray(), true);
		}
		return new StructType(CALL, key);
	}

	/**
	 * Creates a dictionary from the given {@link #structType Dictionary type}. As many <code>values</code>
	 * must be specified as keys were defined in the {@link #structType Dictionary type}.
	 *
	 * <p>
	 * If the keys of the dictionary type were given as a list, the values can be given as a single
	 * list as well, in the order of the keys. A set is not unpacked: it is a single value. If such a
	 * type has a single key whose value is itself a list, wrap that value:
	 * <code>newStruct(list($value))</code>. For a dictionary type with keys given as separate
	 * arguments, a list is always a single value.
	 * </p>
	 *
	 * <p>
	 * <b>Multilingual dictionary</b>
	 * </p>
	 *
	 * <pre>{
	 *   eng = structType("Hello", "Goodbye");
	 *   fr = $eng.newStruct("Bonjour", "Au revoir");
	 *   ger = $eng.newStruct("Hallo", "Tschüss");
	 *   $ger["Hello"];
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> Hallo
	 * </p>
	 *
	 * <p>
	 * Creates dictionaries for the different translations.
	 * </p>
	 *
	 * @param structType
	 *        The {@link #structType dictionary type} from which a dictionary is to be created.
	 * @param value
	 *        A value to be assigned to a key from the {@link #structType Dictionary type}. Which key
	 *        depends on
	 *        the position of the value and the key. For a dictionary type with keys from a list, a list as
	 *        the only value gives the values as its elements. Type: Number/string/boolean/business
	 *        object/set.
	 * @return A dictionary with the keys from the {@link #structType Dictionary type} and the values
	 *         <code>value</code>.
	 */
	@Label("Dictionary creation")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static StructValue newStruct(@Mandatory Object structType, Object... value) {
		if (!(structType instanceof StructType type)) {
			throw new TopLogicException(
				I18NConstants.ERROR_STRUCT_TYPE_EXPECTED__VALUE_EXPR.fill(structType, argument(0)));
		}
		Object[] values =
			type.isFromList() && value.length == 1 && value[0] instanceof List<?> list ? list.toArray() : value;
		if (values.length != type.size()) {
			throw new TopLogicException(
				I18NConstants.ERROR_ARGUMENT_COUNT_MISMATCH__EXPECTED_ACTUAL_EXPR.fill(type, values.length, CALL));
		}
		return new StructValue(type, values);
	}

	/**
	 * Returns the key set of a dictionary. The set does not contain duplicate keys, since keys must
	 * be unique and therefore appear only once in the dictionary.
	 *
	 * <p>
	 * <b>Simple dictionary</b>
	 * </p>
	 *
	 * <pre>{
	 *   dict = {
	 *     "all": "alle",
	 *     "some": "manche",
	 *     "none": "keine"
	 *   };
	 *
	 *   $dict.keySet();
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set with the values ["all", "some", "none"].
	 * </p>
	 *
	 * @param dict
	 *        A dictionary whose keys are to be returned.
	 * @return A set containing all keys of the dictionary <code>dict</code>.
	 */
	@Label("Key quantity")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Set<?> keySet(@Mandatory Object dict) {
		if (dict == null) {
			return null;
		} else if (dict instanceof Map<?, ?> map) {
			return map.keySet();
		} else if (dict instanceof ConfigurationItem config) {
			return config.descriptor().getProperties().stream().map(PropertyDescriptor::getPropertyName)
				.collect(Collectors.toSet());
		}
		throw new TopLogicException(ERROR_NOT_A_STRUCT__VAL_EXPR.fill(dict, CALL));
	}

	/**
	 * Returns the list of values of a dictionary. The list can contain duplicate values, unlike
	 * {@link #keySet key sets}, since the same value can be assigned to multiple keys.
	 *
	 * <p>
	 * <b>Simple dictionary</b>
	 * </p>
	 *
	 * <pre>{
	 *   dict = {
	 *     "all": "alle",
	 *     "some": "manche",
	 *     "none": "keine"
	 *   };
	 *
	 *   $dict.values();
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list containing the values ["all", "some", "none"].
	 * </p>
	 *
	 * @param dict
	 *        A dictionary whose values are to be returned.
	 * @return A list containing all values of the dictionary <code>dict</code>.
	 */
	@Label("Value set")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Collection<?> values(@Mandatory Object dict) {
		return asMap(CALL, dict).values();
	}

	/**
	 * Returns the key of a single dictionary entry. The entries of a dictionary can be accessed with
	 * the {@link CollectionFunctions#map map()} and {@link CollectionFunctions#filter filter()} functions.
	 *
	 * <pre>{
	 *   dict = {
	 *     "all": "alle",
	 *     "some": "manche",
	 *     "none": "keine"
	 *   };
	 *
	 *  $dict.map(entry -&gt; getKey($entry) + " = " + $entry.getValue())
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list of entries ["some = some", "none = none", "all = all"].
	 * </p>
	 *
	 * @param entry
	 *        Dictionary entry
	 * @return The key of the given dictionary entry. Type: Number/string/business object.
	 */
	@Label("Key of a dictionary entry")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Object getKey(@Mandatory Object entry) {
		return asEntry(CALL, entry).getKey();
	}

	/**
	 * Returns the value of a single dictionary entry. The entries of a dictionary can be accessed
	 * with the {@link CollectionFunctions#map map()} and {@link CollectionFunctions#filter filter()}
	 * functions.
	 *
	 * <pre>{
	 *   dict = {
	 *     "all": "alle",
	 *     "some": "manche",
	 *     "none": "keine"
	 *   };
	 *
	 *  $dict.map(entry -&gt; getKey($entry) + " = " + $entry.getValue())
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list of entries ["some = some", "none = none", "all = all"].
	 * </p>
	 *
	 * @param entry
	 *        Dictionary entry
	 * @return The value of the given dictionary entry. Type: Number/string/business object.
	 */
	@Label("Value of a dictionary entry")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Object getValue(@Mandatory Object entry) {
		return asEntry(CALL, entry).getValue();
	}

	/**
	 * Groups a list by key values calculated by a key function. If a mapping function is specified,
	 * it will be executed on each group afterwards.
	 *
	 * <p>
	 * The values of the list are filtered according to the key function and stored in a dictionary.
	 * If you are only interested in a certain key value, a simple
	 * {@link CollectionFunctions#filter filtering} is
	 * sufficient. One uses a grouping only if the grouping result is used several times, i.e. many
	 * keys are accessed.
	 * </p>
	 *
	 * <p>
	 * In a secured evaluation, an element for which the key function <code>keyFun</code> reads an
	 * attribute the current user may not read belongs to no group and is left out of the result. The
	 * mapping function <code>mapFun</code> is applied to a whole group; if it reads such an
	 * attribute, the abort is not caught and the evaluation of <code>groupBy()</code> is aborted as
	 * well, see {@link ModelFunctions#get Missing read permission}.
	 * </p>
	 *
	 * <p>
	 * <b>Grouping of names by first letter</b>
	 * </p>
	 *
	 * <pre>list("Joe", "Tom", "Jane", "Tylor", "Erik")
	 *   .groupBy(name -&gt; $name.subString(0, 1))</pre>
	 *
	 * <p>
	 * <b>Output:</b> A dictionary with the following values:
	 * </p>
	 *
	 * <pre>{
	 *   "J": ["Joe", "Jane"],
	 *   "T": ["Tom", "Tylor"],
	 *   "E": ["Erik"]
	 * }</pre>
	 *
	 * <p>
	 * A list of names is to be grouped by initial letter. The input list contains the strings
	 * <code>"Joe"</code>, <code>"Tom"</code>, <code>"Jane"</code>, <code>"Tylor"</code>, and
	 * <code>"Erik"</code>. The grouping function <code>name -&gt; $name.subString(0, 1)</code>
	 * assigns each name to its initial letter. The result is a dictionary that lists under an
	 * initial letter all the names in the input list that begin with that letter.
	 * </p>
	 *
	 * <p>
	 * <b>Access to groupings</b>
	 * </p>
	 *
	 * <pre>{
	 *   myGroup =
	 *     list("Joe", "Tom", "Jane", "Tylor", "Erik")
	 *       .groupBy(name -&gt; $name.subString(0, 1));
	 *   $myGroup["J"];
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list with the values ["Joe", "Jane"].
	 * </p>
	 *
	 * <p>
	 * Since a grouping has a dictionary as its result, access is made accordingly. The above
	 * expression evaluates to the list of those names that begin with the letter "J"
	 * (<code>"Joe"</code>, <code>"Jane"</code>):
	 * </p>
	 *
	 * <p>
	 * Alternatively, a simple filtering can be performed here:
	 * </p>
	 *
	 * <pre>list("Joe", "Tom", "Jane", "Tylor", "Erik")
	 *   .filter(name -&gt; $name.subString(0, 1) == "J")</pre>
	 *
	 * <p>
	 * <b>Grouping with mapping function</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)
	 *   .groupBy(number -&gt; $number % 2, number -&gt; $number / 2)</pre>
	 *
	 * <p>
	 * <b>Output:</b> A dictionary with the following values:
	 * </p>
	 *
	 * <pre>{
	 *   1.0: [0.5, 1.5, 2.5, 3.5, 4.5],
	 *   0.0: [1.0, 2.0, 3.0, 4.0, 5.0]
	 * }</pre>
	 *
	 * <p>
	 * The function first groups all numbers in the list by even and odd numbers. Then these are
	 * divided by 2.
	 * </p>
	 *
	 * @param list
	 *        A list to be grouped. Type: Set.
	 * @param keyFun
	 *        Key function that determines a key value for a value from <code>list</code>. The key value
	 *        determines the group into which the value from <code>list</code> is sorted.
	 * @param mapFun
	 *        Mapping function which is applied to each created value group. Default: No mapping function
	 *        will be executed.
	 * @return A dictionary containing a list of associated elements from <code>list</code> for each
	 *         calculated key value.
	 */
	@Label("Grouping")
	@SideEffectFree
	@Unfiltered
	@CallDependent(GroupSizes.class)
	public static Map<?, ?> groupBy(@Mandatory Object list, @Mandatory Function<Object, Object> keyFun,
			Function<Object, Object> mapFun) {
		Map<Object, List<Object>> groups = new LinkedHashMap<>();
		for (Object element : asCollection(list)) {
			Object key;
			try {
				key = keyFun.apply(element);
			} catch (ReadDenied ex) {
				// The key depends on a value the user must not read.
				continue;
			}
			groups.computeIfAbsent(key, k -> new ArrayList<>()).add(element);
		}
		if (mapFun == null) {
			return groups;
		}

		Map<Object, Object> result = new LinkedHashMap<>();
		for (Entry<Object, List<Object>> group : groups.entrySet()) {
			result.put(group.getKey(), mapFun.apply(group.getValue()));
		}
		return result;
	}

	/**
	 * {@link CallProperties} of {@link StructFunctions#groupBy(Object, Function, Function)}: The sizes of
	 * the groups are computed in the database, if possible.
	 */
	public static final class GroupSizes implements CallProperties {
		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return true;
		}

		@Override
		public Computed compute(SearchExpression[] arguments, EvalContext definitions) {
			Map<Object, Object> sizes = ResultGroups.sizes(arguments[0], arguments[1], arguments[2], definitions);
			return sizes == null ? null : new Computed(sizes);
		}
	}

	/**
	 * Assigns a key value to each value in the list.
	 *
	 * <p>
	 * In contrast to {@link #groupBy grouping}, the values in the resulting dictionary are not lists,
	 * but individual elements. Therefore, the calculated key values must be unique for the elements
	 * of the input set. Key conflicts can be resolved by specifying an optional
	 * <code>clashFun</code>. You can also specify <code>mapFun</code> to determine which value is
	 * saved for each key in the resulting dictionary.
	 * </p>
	 *
	 * <p>
	 * <b>Indexing by name abbreviation</b>
	 * </p>
	 *
	 * <pre>list("Smith Joe", "Parker Jane", "Taylor Tom", "Black Tyler", "Brown Erik")
	 *    .indexBy(keyFun: name -&gt; $name.subString(0, 3))</pre>
	 *
	 * <p>
	 * <b>Output:</b> A dictionary with the values:
	 * </p>
	 *
	 * <pre>{
	 *    "Smi":  "Smith Joe",
	 *    "Par":  "Parker Jane",
	 *    "Tay":  "Taylor Tom",
	 *    "Bla":  "Black Tyler",
	 *    "Bro":  "Brown Erik"
	 * }</pre>
	 *
	 * <p>
	 * The first 3 letters of each name are used as an index.
	 * </p>
	 *
	 * <p>
	 * <b>Indexing by name abbreviation with clash function</b>
	 * </p>
	 *
	 * <pre>list("Smith Joe", "Parker Jane", "Brown Erik", "Taylor Tom", "Black Tyler", "Brook Ashley", "Browning Dave")
	 *    .indexBy(keyFun: name -&gt; $name.subString(0, 3), clashFun: name1 -&gt; name2 -&gt; $name1 + " and " + $name2)</pre>
	 *
	 * <p>
	 * <b>Output:</b> A dictionary with the values:
	 * </p>
	 *
	 * <pre>{
	 *    "Smi":  "Smith Joe",
	 *    "Par":  "Parker Jane",
	 *    "Tay":  "Taylor Tom",
	 *    "Bla":  "Black Tyler",
	 *    "Bro":  "Brown Erik and Brook Ashley and Browning Dave"
	 * }</pre>
	 *
	 * <p>
	 * The three names "Brown Erik", "Brook Ashley", "Browning Dave" are given the same keys by the
	 * key function. Without the clash function, an error message would be displayed. In this case,
	 * the names are combined for the key.
	 * </p>
	 *
	 * <p>
	 * <b>Indexing by name abbreviation with clash function and map function</b>
	 * </p>
	 *
	 * <pre>[{"name": "Smith", "age": 45},
	 *  {"name": "Parker", "age": 32},
	 *  {"name": "Brown", "age": 28},
	 *  {"name": "Brown", "age": 35},
	 *  {"name": "Brown", "age": 33},
	 *  {"name": "Taylor", "age": 41}
	 * ].indexBy(
	 *     keyFun: person -&gt; $person["name"],
	 *     clashFun: age1 -&gt; age2 -&gt; ($age1 + $age2) / 2,
	 *     mapFun: person -&gt; $person["age"]
	 * )</pre>
	 *
	 * <p>
	 * <b>Output:</b> A dictionary with the values:
	 * </p>
	 *
	 * <pre>{Smith=45.0, Parker=32.0, Brown=32.25, Taylor=41.0}</pre>
	 *
	 * <p>
	 * The names are used as keys. The age is extracted from each person object and saved as a value
	 * (<code>mapFun</code>). If several persons have the same name, the ages are averaged in pairs
	 * (<code>clashFun</code>).
	 * </p>
	 *
	 * @param collection
	 *        A list that is to be indexed. Type: Quantity.
	 * @param keyFun
	 *        Key function according to which the indices are to be generated.
	 * @param clashFun
	 *        Clash function according to which key duplicates can be resolved. Without this function,
	 *        duplicates generate error messages. If a <code>mapFun</code> is also specified, the mapped
	 *        values are obtained, not the original entries from the list. Default: No resolution of
	 *        duplicates.
	 * @param mapFun
	 *        Map function that transforms the values stored in the list. Takes a parameter (the list
	 *        element) and returns the value to be saved. The transformation takes place after the key
	 *        calculation has been completed. Default: Original values are saved.
	 * @return A dictionary in which all values in the list are assigned to an index.
	 */
	@Label("Indexing")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Map<?, ?> indexBy(@Mandatory Object collection, @Mandatory Function<Object, Object> keyFun,
			BiFunction<Object, Object, Object> clashFun, Function<Object, Object> mapFun) {
		Map<Object, Object> result = new LinkedHashMap<>();
		for (Object element : asCollection(collection)) {
			Object key;
			Object value;
			try {
				key = keyFun.apply(element);
				value = mapFun == null ? element : mapFun.apply(element);
			} catch (ReadDenied ex) {
				// The entry depends on a value the user must not read.
				continue;
			}

			if (result.containsKey(key)) {
				Object clash = result.get(key);
				if (clashFun == null) {
					throw new TopLogicException(ERROR_MULTIPLE_VALUES_WITH_SAME_KEY__KEY_V1_V2_EXPR
						.fill(key, clash, value, CALL));
				}
				value = clashFun.apply(clash, value);
			}
			result.put(key, value);
		}
		return result;
	}

	/**
	 * Creates a dictionary from the entries of a list. The key values are calculated from list
	 * elements using the indexing function. A value of the resulting dictionary consists of the
	 * reduction of all list elements for which the same key value was calculated. The first
	 * reduction step is performed with the passed neutral element and the first list element of a
	 * key.
	 *
	 * <p>
	 * If the same key value <code>k</code> was calculated for the list elements
	 * <code>e1</code>,<code> e5</code> and <code>e7</code>, then the value
	 * <code>$reduceFun($reduceFun($reduceFun($unit, e1), e5), e7)</code> is stored in the resulting
	 * dictionary under the key <code>k</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Number of equal list elements</b>
	 * </p>
	 *
	 * <pre>{
	 *    list = list("Martin", "Tom", "Eric", "Martin", "Eric", "Lars", "Steven", "Steven", "Eric");
	 *    indexfun = string -&gt; $string;
	 *    reducefun = subtotal -&gt; $subtotal + 1;
	 *    $list.indexReduce($indexfun, 0, $reducefun);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> Dictionary with the following values:
	 * </p>
	 *
	 * <pre>{
	 *   Martin=2.0,
	 *   Tom=1.0,
	 *   Eric=3.0,
	 *   Lars=1.0,
	 *   Steven=2.0
	 * }</pre>
	 *
	 * @param list
	 *        A list from which a dictionary should be generated. Type: Set.
	 * @param indexFun
	 *        Function that assigns a key value to a list item.
	 * @param unit
	 *        Neutral element of <code>reduceFun</code>. Type: Number/string.
	 * @param reduceFun
	 *        Function that reduces multiple list values with the same key value to one element.
	 * @return A dictionary containing all list elements that have been assigned key values according to the
	 *         <code>indexFun</code> and <code>reduceFun</code> functions.
	 */
	@Label("Reduction to index")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Map<?, ?> indexReduce(@Mandatory Object list, @Mandatory Function<Object, Object> indexFun,
			@Mandatory Object unit, @Mandatory BiFunction<Object, Object, Object> reduceFun) {
		Map<Object, Object> result = new LinkedHashMap<>();
		for (Object element : asCollection(list)) {
			Object key = indexFun.apply(element);
			Object before = result.containsKey(key) ? result.get(key) : unit;
			result.put(key, reduceFun.apply(before, element));
		}
		return result;
	}

}
