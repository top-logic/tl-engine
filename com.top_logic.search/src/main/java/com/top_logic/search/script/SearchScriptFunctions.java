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
import com.top_logic.search.sync.IndexStatus;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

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

	/** Option: qualified type names or types; a hit has one of them or a specialization of one. */
	public static final String OPTION_TYPES = "types";

	/**
	 * Option: values per filter attribute name; an enumeration value, an object or a truth value,
	 * or a list of them.
	 */
	public static final String OPTION_FILTERS = "filters";

	/** Option: how a search compares, one of {@link #MODE_HYBRID}, {@link #MODE_WORDS}, {@link #MODE_MEANING}. */
	public static final String OPTION_MODE = "mode";

	/** Option: how many objects are answered at most. */
	public static final String OPTION_LIMIT = "limit";

	/** Mode: words and meaning. */
	public static final String MODE_HYBRID = "hybrid";

	/** Mode: words only, e.g. for codes and names. */
	public static final String MODE_WORDS = "words";

	/** Mode: meaning only, e.g. for paraphrases and other languages. */
	public static final String MODE_MEANING = "meaning";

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

	/** Status: why the embedder is not available, or <code>null</code>. */
	public static final String STATUS_EMBEDDER_PROBLEM = "embedderProblem";

	/**
	 * Searches the index of the application by words and meaning.
	 *
	 * <p>
	 * Answers the objects the current user may read, best first. A German query finds an English
	 * text. The last word of the query also finds words it begins. Example:
	 * <code>searchIndex("Grundplatte", {"types": ["my:Statement"], "limit": 5})</code>.
	 * </p>
	 *
	 * @param query
	 *        What to look for.
	 * @param options
	 *        Optional: <code>types</code> (qualified type names or types, a hit has one of them or a
	 *        specialization), <code>filters</code> (per attribute name an enumeration value, an
	 *        object, a truth value or a list of them), <code>mode</code> (<code>"hybrid"</code>,
	 *        <code>"words"</code> or <code>"meaning"</code>), <code>limit</code> (at most 50).
	 * @return The objects found, best first.
	 */
	@Label("Search the index")
	public static List<TLObject> index(@Mandatory String query, Map<String, Object> options) {
		return objects(runningIndex().search(request(query, options), security()));
	}

	/**
	 * Finds the objects whose content is close to the given object's.
	 *
	 * <p>
	 * Answers the objects the current user may read, best first, without the given one. Example:
	 * <code>searchSimilar($statement, {"types": ["my:Statement"], "limit": 10})</code>.
	 * </p>
	 *
	 * @param object
	 *        The object to start from.
	 * @param options
	 *        Optional, as for <code>searchIndex</code>.
	 * @return The objects found, best first.
	 */
	@Label("Find similar objects in the index")
	public static List<TLObject> similar(@Mandatory TLObject object, Map<String, Object> options) {
		return objects(runningIndex().similar(object, request(null, options), security()));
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
		SearchIndexService service = service();
		IndexStatus status = service.index().status();
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(STATUS_READY, status.ready());
		result.put(STATUS_INDEXED_REVISION, status.indexedRevision());
		result.put(STATUS_HEAD_REVISION, status.headRevision());
		result.put(STATUS_PENDING_REVISIONS, status.pendingRevisions());
		result.put(STATUS_REBUILDING, status.rebuilding());
		result.put(STATUS_BUILD_TOTAL, status.buildTotal());
		result.put(STATUS_BUILD_DONE, status.buildDone());
		result.put(STATUS_MEANING, status.meaning());
		result.put(STATUS_LAST_ERROR, status.lastError());
		result.put(STATUS_EMBEDDER_PROBLEM, service.embedderProblem());
		return result;
	}

	private static SearchIndexService service() {
		if (!SearchIndexService.Module.INSTANCE.isActive()) {
			throw new TopLogicException(I18NConstants.ERROR_SEARCH_INDEX_NOT_ACTIVE);
		}
		return SearchIndexService.getInstance();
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
	 * The request the given options describe.
	 */
	static SearchRequest request(String query, Map<String, Object> options) {
		Map<String, Object> given = options == null ? Map.of() : options;
		Set<String> types = new LinkedHashSet<>();
		for (Object type : values(given.get(OPTION_TYPES))) {
			types.add(type instanceof TLType modelType ? TLModelUtil.qualifiedName(modelType) : String.valueOf(type));
		}
		Map<String, Set<String>> filters = new LinkedHashMap<>();
		if (given.get(OPTION_FILTERS) instanceof Map<?, ?> map) {
			for (Map.Entry<?, ?> entry : map.entrySet()) {
				filters.put(String.valueOf(entry.getKey()), new LinkedHashSet<>(KeywordValues.of(entry.getValue())));
			}
		}
		int limit = given.get(OPTION_LIMIT) instanceof Number number ? number.intValue() : SearchRequest.DEFAULT_LIMIT;
		return new SearchRequest(query, types, filters, mode(given.get(OPTION_MODE)), limit, 0, 0);
	}

	private static SearchMode mode(Object mode) {
		if (mode == null) {
			return SearchMode.HYBRID;
		}
		String name = String.valueOf(mode);
		switch (name) {
			case MODE_HYBRID:
				return SearchMode.HYBRID;
			case MODE_WORDS:
				return SearchMode.WORDS;
			case MODE_MEANING:
				return SearchMode.MEANING;
			default:
				throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_SEARCH_MODE__MODE.fill(name));
		}
	}

	private static Collection<?> values(Object value) {
		if (value == null) {
			return List.of();
		}
		return value instanceof Collection<?> many ? many : List.of(value);
	}

}
