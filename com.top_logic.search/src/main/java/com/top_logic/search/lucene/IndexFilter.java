/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.lucene.search.BooleanClause.Occur;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.MatchAllDocsQuery;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.TermInSetQuery;
import org.apache.lucene.util.BytesRef;

/**
 * Which chunks a query may find at all, applied inside Lucene to both the word and the meaning side.
 *
 * <p>
 * Because the filter is part of the query, both rankings contain only chunks that pass it. Lucene
 * runs the vector search exactly when the filter passes few documents.
 * </p>
 *
 * @param types
 *        Qualified type names, one of which a chunk's object must have; empty for any type.
 * @param keywords
 *        Per filter attribute name the values one of which a chunk must carry.
 * @param excluded
 *        Objects whose chunks must not be found, e.g. the object a similarity search starts from.
 */
public record IndexFilter(Set<String> types, Map<String, Set<String>> keywords, Set<String> excluded) {

	/** A filter that lets every chunk pass. */
	public static final IndexFilter NONE = new IndexFilter(Set.of(), Map.of(), Set.of());

	/**
	 * This filter, excluding the given objects as well.
	 */
	public IndexFilter excluding(Set<String> objects) {
		Set<String> all = new HashSet<>(excluded);
		all.addAll(objects);
		return new IndexFilter(types, keywords, all);
	}

	/**
	 * The filter as a Lucene query, or <code>null</code> when it lets every chunk pass.
	 */
	public Query toQuery() {
		List<Query> required = new ArrayList<>();
		if (!types.isEmpty()) {
			required.add(anyOf(IndexSchema.TYPE, types));
		}
		for (Map.Entry<String, Set<String>> keyword : keywords.entrySet()) {
			if (keyword.getValue().isEmpty()) {
				return new MatchNoDocsQuery("No value of filter " + keyword.getKey() + ".");
			}
			required.add(anyOf(IndexSchema.keywordField(keyword.getKey()), keyword.getValue()));
		}
		if (required.isEmpty() && excluded.isEmpty()) {
			return null;
		}
		BooleanQuery.Builder result = new BooleanQuery.Builder();
		if (required.isEmpty()) {
			result.add(new MatchAllDocsQuery(), Occur.FILTER);
		}
		for (Query query : required) {
			result.add(query, Occur.FILTER);
		}
		if (!excluded.isEmpty()) {
			result.add(anyOf(IndexSchema.OBJECT, excluded), Occur.MUST_NOT);
		}
		return result.build();
	}

	private static Query anyOf(String field, Collection<String> values) {
		List<BytesRef> terms = new ArrayList<>(values.size());
		for (String value : values) {
			terms.add(new BytesRef(value));
		}
		return new TermInSetQuery(field, terms);
	}

}
