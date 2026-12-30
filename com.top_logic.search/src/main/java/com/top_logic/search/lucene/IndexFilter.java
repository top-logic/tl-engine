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

import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause.Occur;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.TermInSetQuery;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.util.BytesRef;

/**
 * Which chunks a query may find at all, applied inside Lucene to both the word and the meaning side.
 *
 * <p>
 * Because the filter is part of the query, both rankings contain only chunks that pass it. The
 * vector graph holds texts rather than chunks; it is restricted to the texts of the chunks that pass
 * the filter {@link #withoutExclusions() without its exclusions}, and Lucene searches it exactly when
 * few texts remain.
 * </p>
 *
 * @param types
 *        Qualified type names, one of which a chunk's object must have; empty for any type.
 * @param keywords
 *        Per filter attribute name the values one of which a chunk must carry.
 * @param attributes
 *        Per qualified type name the attributes whose chunks an object of this type or one of its
 *        specializations may be found by; the chunks of its other attributes do not pass.
 * @param excluded
 *        Objects whose chunks must not be found, e.g. the object a similarity search starts from.
 * @param objects
 *        The only objects whose chunks may be found, e.g. the objects that hold every phrase of the
 *        query; <code>null</code> for every object.
 */
public record IndexFilter(Set<String> types, Map<String, Set<String>> keywords,
		Map<String, Set<String>> attributes, Set<String> excluded, Set<String> objects) {

	/** A filter that lets every chunk pass. */
	public static final IndexFilter NONE = new IndexFilter(Set.of(), Map.of(), Set.of());

	/**
	 * The clauses that restrict the objects: the {@link #objects()}, the {@link #excluded()} objects, and the
	 * restriction to {@link IndexSchema#chunks()} of a filter that only excludes.
	 */
	private static final int OBJECT_CLAUSES = 3;

	/**
	 * Creates an {@link IndexFilter} that restricts no object to find.
	 */
	public IndexFilter(Set<String> types, Map<String, Set<String>> keywords,
			Map<String, Set<String>> attributes, Set<String> excluded) {
		this(types, keywords, attributes, excluded, null);
	}

	/**
	 * Creates an {@link IndexFilter} that restricts no attribute.
	 */
	public IndexFilter(Set<String> types, Map<String, Set<String>> keywords, Set<String> excluded) {
		this(types, keywords, Map.of(), excluded);
	}

	/**
	 * This filter without its {@link #excluded()} objects.
	 */
	public IndexFilter withoutExclusions() {
		return excluded.isEmpty() ? this : new IndexFilter(types, keywords, attributes, Set.of(), objects);
	}

	/**
	 * This filter, excluding the given objects as well.
	 */
	public IndexFilter excluding(Set<String> others) {
		Set<String> all = new HashSet<>(excluded);
		all.addAll(others);
		return new IndexFilter(types, keywords, attributes, all, objects);
	}

	/**
	 * This filter, letting pass only the chunks of those of its objects that are among the given
	 * ones as well.
	 */
	public IndexFilter restrictedTo(Set<String> only) {
		Set<String> remaining = new HashSet<>(only);
		if (objects != null) {
			remaining.retainAll(objects);
		}
		return new IndexFilter(types, keywords, attributes, excluded, remaining);
	}

	/**
	 * The chunks of objects whose type has an attribute restriction, or <code>null</code> when no
	 * type has one.
	 *
	 * <p>
	 * Such an object is found only by the texts of its allowed attributes, not by its label or the
	 * labels of its type, see {@link HybridSearch#wordClauses(org.apache.lucene.analysis.Analyzer, String, boolean, HybridSearch.WordWeights, HybridSearch.Languages, IndexFilter)}.
	 * </p>
	 */
	public Query restricted() {
		return attributes.isEmpty() ? null : anyOf(IndexSchema.TYPE, attributes.keySet());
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
		if (objects != null) {
			if (objects.isEmpty()) {
				return new MatchNoDocsQuery("No object to find.");
			}
			required.add(anyOf(IndexSchema.OBJECT, objects));
		}
		List<Query> forbidden = new ArrayList<>();
		for (Map.Entry<String, Set<String>> restriction : attributes.entrySet()) {
			// A chunk of an object of the type, from an attribute not given.
			BooleanQuery.Builder otherAttribute = new BooleanQuery.Builder()
				.add(new TermQuery(new Term(IndexSchema.TYPE, restriction.getKey())), Occur.FILTER);
			if (!restriction.getValue().isEmpty()) {
				otherAttribute.add(anyOf(IndexSchema.ATTRIBUTE, restriction.getValue()), Occur.MUST_NOT);
			}
			forbidden.add(otherAttribute.build());
		}
		if (!excluded.isEmpty()) {
			forbidden.add(anyOf(IndexSchema.OBJECT, excluded));
		}
		if (required.isEmpty() && forbidden.isEmpty()) {
			return null;
		}
		BooleanQuery.Builder result = new BooleanQuery.Builder();
		if (required.isEmpty()) {
			result.add(IndexSchema.chunks(), Occur.FILTER);
		}
		for (Query query : required) {
			result.add(query, Occur.FILTER);
		}
		for (Query query : forbidden) {
			result.add(query, Occur.MUST_NOT);
		}
		return result.build();
	}

	/**
	 * The most clauses {@link #toQuery()} has when objects are {@link #excluding(Set) excluded} from this
	 * filter and it is {@link #restrictedTo(Set) restricted} to objects, whatever their number.
	 */
	int maxClauses() {
		return ClauseCount.of(toQuery()).total(0) + OBJECT_CLAUSES;
	}

	private static Query anyOf(String field, Collection<String> values) {
		List<BytesRef> terms = new ArrayList<>(values.size());
		for (String value : values) {
			terms.add(new BytesRef(value));
		}
		return new TermInSetQuery(field, terms);
	}

}
