/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

import java.util.Map;
import java.util.Set;

/**
 * What to search for.
 *
 * @param query
 *        The words of the search, in the reader's language; ignored by a similarity search. A part
 *        in double quotes is a phrase that an object must hold, its words one after the other in
 *        this order, see {@link com.top_logic.search.lucene.QueryText}.
 * @param types
 *        Qualified type names one of which a hit must have; empty for every indexed type.
 * @param filters
 *        Values per filter attribute name, one of which a hit must carry in this attribute, see
 *        {@link com.top_logic.search.content.KeywordValues}.
 * @param attributes
 *        Per qualified type name the names of the attributes whose texts find an object of this
 *        type or one of its specializations; the texts of other attributes do not find it. An object
 *        of a type not named here is found by all its texts.
 * @param excluded
 *        Identifiers ({@code "Type:id"}) of objects that are no hits, e.g. the objects of the pages
 *        a caller has already read.
 * @param match
 *        How the words of the query match a text. Requiring {@link WordMatch#allWords() all words}
 *        searches by words only: a search by meaning cannot tell whether a text holds every word,
 *        so the {@link #mode()} of such a request is {@link SearchMode#WORDS}.
 * @param mode
 *        Whether words, meaning or both are searched.
 * @param limit
 *        How many objects the page holds at most; {@link #NO_LIMIT} for every object found.
 * @param minRevision
 *        A revision the index must have reached before it is searched, e.g. the caller's own last
 *        commit; 0 for none.
 * @param waitMillis
 *        How long to wait for {@code minRevision}.
 */
public record SearchRequest(String query, Set<String> types, Map<String, Set<String>> filters,
		Map<String, Set<String>> attributes, Set<String> excluded, WordMatch match, SearchMode mode, int limit,
		long minRevision, long waitMillis) {

	/**
	 * The {@link #limit()} of a request that answers every object found, best first.
	 */
	public static final int NO_LIMIT = 0;

	/**
	 * Creates a {@link SearchRequest}; a limit of 0 or less is {@link #NO_LIMIT}.
	 */
	public SearchRequest {
		types = types == null ? Set.of() : Set.copyOf(types);
		filters = filters == null ? Map.of() : Map.copyOf(filters);
		attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
		excluded = excluded == null ? Set.of() : Set.copyOf(excluded);
		match = match == null ? WordMatch.DEFAULT : match;
		mode = match.allWords() ? SearchMode.WORDS : mode == null ? SearchMode.HYBRID : mode;
		limit = Math.max(limit, NO_LIMIT);
	}

	/**
	 * Creates a {@link SearchRequest} that restricts no attribute, excludes no object and matches
	 * words by {@link WordMatch#DEFAULT}.
	 */
	public SearchRequest(String query, Set<String> types, Map<String, Set<String>> filters, SearchMode mode,
			int limit, long minRevision, long waitMillis) {
		this(query, types, filters, Map.of(), Set.of(), WordMatch.DEFAULT, mode, limit, minRevision, waitMillis);
	}

	/**
	 * A hybrid search for the given words over every indexed type, without a limit.
	 */
	public static SearchRequest of(String query) {
		return new SearchRequest(query, Set.of(), Map.of(), SearchMode.HYBRID, NO_LIMIT, 0, 0);
	}

	/**
	 * This request, for the given types.
	 */
	public SearchRequest withTypes(Set<String> newTypes) {
		return new SearchRequest(query, newTypes, filters, attributes, excluded, match, mode, limit,
			minRevision, waitMillis);
	}

	/**
	 * This request, with the given attribute filters.
	 */
	public SearchRequest withFilters(Map<String, Set<String>> newFilters) {
		return new SearchRequest(query, types, newFilters, attributes, excluded, match, mode, limit,
			minRevision, waitMillis);
	}

	/**
	 * This request, finding objects of the given types only by the texts of the given attributes,
	 * see {@link #attributes()}.
	 */
	public SearchRequest withAttributes(Map<String, Set<String>> newAttributes) {
		return new SearchRequest(query, types, filters, newAttributes, excluded, match, mode, limit,
			minRevision, waitMillis);
	}

	/**
	 * This request, without the objects of the given identifiers, see {@link #excluded()}.
	 */
	public SearchRequest excluding(Set<String> newExcluded) {
		return new SearchRequest(query, types, filters, attributes, newExcluded, match, mode, limit,
			minRevision, waitMillis);
	}

	/**
	 * This request, matching words as given, see {@link #match()}.
	 */
	public SearchRequest withMatch(WordMatch newMatch) {
		return new SearchRequest(query, types, filters, attributes, excluded, newMatch, mode, limit, minRevision,
			waitMillis);
	}

	/**
	 * This request, in the given mode.
	 */
	public SearchRequest withMode(SearchMode newMode) {
		return new SearchRequest(query, types, filters, attributes, excluded, match, newMode, limit,
			minRevision, waitMillis);
	}

	/**
	 * This request, with the given page size; {@link #NO_LIMIT} for every object found.
	 */
	public SearchRequest withLimit(int newLimit) {
		return new SearchRequest(query, types, filters, attributes, excluded, match, mode, newLimit,
			minRevision, waitMillis);
	}

	/**
	 * This request, waiting up to {@code millis} for the index to reach the given revision.
	 */
	public SearchRequest awaiting(long revision, long millis) {
		return new SearchRequest(query, types, filters, attributes, excluded, match, mode, limit, revision, millis);
	}

}
