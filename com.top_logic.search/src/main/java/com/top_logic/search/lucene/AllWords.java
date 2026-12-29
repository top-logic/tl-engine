/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.lucene.document.Document;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.search.BooleanClause.Occur;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.DocIdSetIterator;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreMode;
import org.apache.lucene.search.Scorer;
import org.apache.lucene.search.TermInSetQuery;
import org.apache.lucene.search.Weight;
import org.apache.lucene.util.Bits;
import org.apache.lucene.util.BytesRef;

/**
 * The objects that hold every word of a text, each word in any of their chunks.
 *
 * <p>
 * A chunk holds one part of an object's text, so a chunk-level conjunction misses an object with
 * one word in its name and another in its description. This class combines the chunks per object
 * instead: it reads which attributes of an object hold each word, so that the caller can count a
 * word only from an attribute the reader may read.
 * </p>
 *
 * <p>
 * Cost: the word with the fewest chunks is read first, and only its objects are candidates; each
 * further word reads only its chunks of the remaining candidates. So the cost is bounded by the
 * chunks of the rarest word, plus the chunks of the other words within these objects. A text of
 * common words only reads all chunks of its rarest word.
 * </p>
 */
public final class AllWords {

	private static final Set<String> FIELDS = Set.of(IndexSchema.OBJECT, IndexSchema.ATTRIBUTE);

	private AllWords() {
		// Static utility.
	}

	/**
	 * Per object that holds every word in a chunk passing the filter: per word, the names of the
	 * attributes whose chunks hold it.
	 *
	 * @param words
	 *        One query per word, see
	 *        {@link HybridSearch#wordClauses(org.apache.lucene.analysis.Analyzer, String, boolean)}.
	 * @param filter
	 *        The chunks that may count, <code>null</code> for all.
	 * @return Object identifier to the attribute names per word, in no particular order of words;
	 *         empty when no object holds every word or there is no word.
	 */
	public static Map<String, List<Set<String>>> attributes(IndexSearcher searcher, List<Query> words, Query filter)
			throws IOException {
		if (words.isEmpty()) {
			return Map.of();
		}
		Map<Query, Integer> counts = new HashMap<>();
		for (Query word : words) {
			counts.put(word, Integer.valueOf(searcher.count(restrict(word, filter, null))));
		}
		List<Query> rarestFirst = new ArrayList<>(words);
		rarestFirst.sort(Comparator.comparing(counts::get));

		Map<String, List<Set<String>>> result = null;
		for (Query word : rarestFirst) {
			Map<String, Set<String>> found =
				collect(searcher, restrict(word, filter, result == null ? null : result.keySet()));
			if (result == null) {
				result = new LinkedHashMap<>();
				for (Map.Entry<String, Set<String>> entry : found.entrySet()) {
					List<Set<String>> perWord = new ArrayList<>(words.size());
					perWord.add(entry.getValue());
					result.put(entry.getKey(), perWord);
				}
			} else {
				result.keySet().retainAll(found.keySet());
				for (Map.Entry<String, List<Set<String>>> entry : result.entrySet()) {
					entry.getValue().add(found.get(entry.getKey()));
				}
			}
			if (result.isEmpty()) {
				return Map.of();
			}
		}
		return result;
	}

	/**
	 * The query for the chunks of the given objects.
	 */
	public static Query objects(Collection<String> ids) {
		List<BytesRef> terms = new ArrayList<>(ids.size());
		for (String id : ids) {
			terms.add(new BytesRef(id));
		}
		return new TermInSetQuery(IndexSchema.OBJECT, terms);
	}

	private static Query restrict(Query word, Query filter, Collection<String> candidates) {
		BooleanQuery.Builder query = new BooleanQuery.Builder().add(word, Occur.FILTER);
		if (filter != null) {
			query.add(filter, Occur.FILTER);
		}
		if (candidates != null) {
			query.add(objects(candidates), Occur.FILTER);
		}
		return query.build();
	}

	/**
	 * Per object, the attributes of its chunks the query matches.
	 */
	private static Map<String, Set<String>> collect(IndexSearcher searcher, Query query) throws IOException {
		Map<String, Set<String>> result = new HashMap<>();
		Weight weight = searcher.createWeight(searcher.rewrite(query), ScoreMode.COMPLETE_NO_SCORES, 1f);
		for (LeafReaderContext leaf : searcher.getIndexReader().leaves()) {
			Scorer scorer = weight.scorer(leaf);
			if (scorer == null) {
				continue;
			}
			Bits live = leaf.reader().getLiveDocs();
			StoredFields fields = leaf.reader().storedFields();
			DocIdSetIterator docs = scorer.iterator();
			for (int doc = docs.nextDoc(); doc != DocIdSetIterator.NO_MORE_DOCS; doc = docs.nextDoc()) {
				if (live != null && !live.get(doc)) {
					continue;
				}
				Document stored = fields.document(doc, FIELDS);
				result.computeIfAbsent(stored.get(IndexSchema.OBJECT), x -> new HashSet<>())
					.add(stored.get(IndexSchema.ATTRIBUTE));
			}
		}
		return result;
	}

}
