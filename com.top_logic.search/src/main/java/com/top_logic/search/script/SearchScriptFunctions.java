/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.script;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.content.KeywordValues;
import com.top_logic.search.query.Hit;
import com.top_logic.search.query.Hits;
import com.top_logic.search.query.SearchMode;
import com.top_logic.search.query.SearchRequest;
import com.top_logic.search.query.SearchSecurity;
import com.top_logic.util.TLContext;

/**
 * TL-Script functions of the search index of the application.
 *
 * <p>
 * A search answers the objects the current user may read, best first. It is refused in a system
 * context, where every read is allowed.
 * </p>
 */
@ScriptPrefix("search")
public class SearchScriptFunctions extends TLScriptFunctions {

	/** Status: whether the index can be searched. */
	public static final String STATUS_READY = "ready";

	/** Status: the last revision the index holds. */
	public static final String STATUS_INDEXED_REVISION = "indexedRevision";

	/** Status: the last revision of the database. */
	public static final String STATUS_HEAD_REVISION = "headRevision";

	/** Status: how many revisions the index lags behind. */
	public static final String STATUS_PENDING_REVISIONS = "pendingRevisions";

	/** Status: whether the index is being built anew. */
	public static final String STATUS_REBUILDING = "rebuilding";

	/** Status: how many objects the build has to index. */
	public static final String STATUS_BUILD_TOTAL = "buildTotal";

	/** Status: how many objects the build has indexed. */
	public static final String STATUS_BUILD_DONE = "buildDone";

	/** Status: whether the index searches by meaning. */
	public static final String STATUS_MEANING = "meaning";

	/** Status: the last error of the index, or <code>null</code>. */
	public static final String STATUS_LAST_ERROR = "lastError";

	/**
	 * Status: why the embedder is not available, as a message in the language of the reader, or
	 * <code>null</code>.
	 *
	 * @see SearchIndexService#embedderProblem()
	 */
	public static final String STATUS_EMBEDDER_PROBLEM = "embedderProblem";

	/**
	 * Searches the index of the application by words and meaning.
	 *
	 * <p>
	 * Answers the objects the current user may read, best first. A German query finds an English
	 * text. The last word of the query also finds words it begins. A part of the query in double
	 * quotes finds only objects whose text holds its words one after the other in this order.
	 * Without a limit, it answers every object found: by words every object whose texts hold a word
	 * of the query, by meaning every object with a text close enough to the query (the minimum
	 * similarity of the embedder of the index). The first objects are the same whatever the limit.
	 * An object whose name or type the query names ranks above an object whose long text mentions a
	 * word of the query. Examples: <code>searchIndex("Grundplatte")</code>,
	 * <code>searchIndex("Grundplatte", types: `my:Statement`, limit: 5)</code>,
	 * <code>searchIndex("\"Grundplatte aus Stahl\"", mode: "words")</code>.
	 * </p>
	 *
	 * @param query
	 *        What to look for. Of a very long text, the word search evaluates only the beginning: about the
	 *        first 160 different words and phrases, fewer in an application with more than two languages. The
	 *        other words neither find an object nor are they required, and the last word then finds no words
	 *        it begins. A word of more than 255 characters does not find words it begins either. The search
	 *        by meaning uses the whole text.
	 * @param types
	 *        Optional: a type, a qualified type name or a list of them; a hit has one of them or a
	 *        specialization of one. Without it, every indexed type is searched.
	 * @param filters
	 *        Optional: a dictionary from the name of an attribute to the value a hit must have in it,
	 *        an enumeration value, an object, a truth value or a list of them as alternatives.
	 * @param mode
	 *        How the index is searched: <code>"hybrid"</code> (the default) by words and meaning,
	 *        <code>"words"</code> by words only, e.g. for codes and names, <code>"meaning"</code> by
	 *        meaning only, e.g. for paraphrases and other languages.
	 * @param limit
	 *        Optional: how many objects are answered at most. Without it, every object found.
	 * @return The objects found, best first.
	 */
	@Label("Search the index")
	public static List<TLObject> index(@Mandatory String query, Object types, Map<?, ?> filters,
			@FormattedDefault("hybrid") SearchMode mode, Integer limit) {
		return objects(runningIndex().search(request(query, types, filters, mode, limit), security()));
	}

	/**
	 * Finds the objects whose content is close to the given object's.
	 *
	 * <p>
	 * Answers the objects the current user may read, best first, without the given one. Without a
	 * limit, it answers every object found, as <code>searchIndex</code> does. Example:
	 * <code>searchSimilar($statement, types: `my:Statement`, limit: 10)</code>.
	 * </p>
	 *
	 * @param object
	 *        The object to start from.
	 * @param types
	 *        Optional: a type, a qualified type name or a list of them, as for
	 *        <code>searchIndex</code>.
	 * @param filters
	 *        Optional: values per attribute name, as for <code>searchIndex</code>.
	 * @param mode
	 *        How the objects are compared: <code>"hybrid"</code> (the default) by characteristic
	 *        words and meaning, <code>"words"</code> by characteristic words only,
	 *        <code>"meaning"</code> by meaning only.
	 * @param limit
	 *        Optional: how many objects are answered at most. Without it, every object found.
	 * @return The objects found, best first.
	 */
	@Label("Find similar objects in the index")
	public static List<TLObject> similar(@Mandatory TLObject object, Object types, Map<?, ?> filters,
			@FormattedDefault("hybrid") SearchMode mode, Integer limit) {
		return objects(runningIndex().similar(object, request(null, types, filters, mode, limit), security()));
	}

	/**
	 * Where the index of the application stands.
	 *
	 * @return A dictionary with <code>ready</code>, <code>indexedRevision</code>,
	 *         <code>headRevision</code>, <code>pendingRevisions</code>, <code>rebuilding</code>,
	 *         <code>buildTotal</code>, <code>buildDone</code>, <code>meaning</code>,
	 *         <code>lastError</code> and <code>embedderProblem</code>.
	 */
	@Label("State of the index")
	public static Map<String, Object> status() {
		return service().statusSummary();
	}

	private static SearchIndexService service() {
		return SearchIndexService.activeInstance();
	}

	private static SearchIndex runningIndex() {
		return service().index();
	}

	private static SearchSecurity security() {
		return SearchSecurity.forAccount(TLContext.currentUser());
	}

	private static List<TLObject> objects(Hits hits) {
		List<TLObject> result = new ArrayList<>(hits.hits().size());
		for (Hit hit : hits.hits()) {
			result.add(hit.object());
		}
		return result;
	}

	/**
	 * The request the given arguments describe.
	 */
	static SearchRequest request(String query, Object types, Map<?, ?> filters, SearchMode mode, Integer limit) {
		Set<String> typeNames = new LinkedHashSet<>();
		for (Object type : values(types)) {
			typeNames.add(type instanceof TLType modelType ? TLModelUtil.qualifiedName(modelType) : String.valueOf(type));
		}
		Map<String, Set<String>> keywords = new LinkedHashMap<>();
		if (filters != null) {
			for (Map.Entry<?, ?> entry : filters.entrySet()) {
				keywords.put(String.valueOf(entry.getKey()), new LinkedHashSet<>(KeywordValues.of(entry.getValue())));
			}
		}
		return new SearchRequest(query, typeNames, keywords, mode,
			limit == null ? SearchRequest.NO_LIMIT : limit.intValue(), 0, 0);
	}

	private static Collection<?> values(Object value) {
		if (value == null) {
			return List.of();
		}
		return value instanceof Collection<?> many ? many : List.of(value);
	}

}
