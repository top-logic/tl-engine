/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.MultiTerms;
import org.apache.lucene.index.Term;
import org.apache.lucene.index.Terms;
import org.apache.lucene.index.TermsEnum;
import org.apache.lucene.search.BlendedTermQuery;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.MultiTermQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.util.AttributeSource;
import org.apache.lucene.util.BytesRef;

/**
 * Replaces a query for many terms by one for those of its terms that most documents hold; among terms of
 * the same frequency, the first ones in the order of the terms.
 *
 * <p>
 * The scoring is that of {@link org.apache.lucene.search.MultiTermQuery.TopTermsBlendedFreqScoringRewrite}:
 * each term counts as if it were as frequent as the most frequent one, so a rare term does not outweigh the
 * others. That class takes the first terms in their order, whatever their frequency.
 * </p>
 *
 * <p>
 * Every matching term of the index is read once, in the order of the terms over all segments; only the terms
 * selected so far are kept.
 * </p>
 */
final class MostFrequentTerms extends MultiTermQuery.RewriteMethod {

	/** The least frequent term first, among equally frequent ones the last in the order of the terms. */
	private static final Comparator<Candidate> WORST_FIRST =
		Comparator.comparingInt(Candidate::documents).thenComparing(Candidate::term, Comparator.reverseOrder());

	private final int _size;

	/**
	 * Creates a {@link MostFrequentTerms}.
	 *
	 * @param size
	 *        How many terms are taken at most, at least 1.
	 */
	MostFrequentTerms(int size) {
		_size = size;
	}

	private record Candidate(BytesRef term, int documents) {
		// Pure data.
	}

	@Override
	public Query rewrite(IndexReader reader, MultiTermQuery query) throws IOException {
		List<Candidate> selected = select(reader, query);
		if (selected.isEmpty()) {
			return new MatchNoDocsQuery("No term of the index matches.");
		}
		BlendedTermQuery.Builder result = new BlendedTermQuery.Builder();
		result.setRewriteMethod(BlendedTermQuery.BOOLEAN_REWRITE);
		for (Candidate candidate : selected) {
			result.add(new Term(query.getField(), candidate.term()));
		}
		return result.build();
	}

	/**
	 * The most frequent terms the given query matches, in the order of the terms.
	 */
	private List<Candidate> select(IndexReader reader, MultiTermQuery query) throws IOException {
		Terms terms = MultiTerms.getTerms(reader, query.getField());
		if (terms == null) {
			return List.of();
		}
		PriorityQueue<Candidate> best = new PriorityQueue<>(WORST_FIRST);
		TermsEnum matching = getTermsEnum(query, terms, new AttributeSource());
		for (BytesRef term = matching.next(); term != null; term = matching.next()) {
			int documents = matching.docFreq();
			if (best.size() == _size) {
				// The terms come in their order, so an equally frequent one is behind those selected.
				if (documents <= best.peek().documents()) {
					continue;
				}
				best.poll();
			}
			best.add(new Candidate(BytesRef.deepCopyOf(term), documents));
		}
		List<Candidate> result = new ArrayList<>(best);
		result.sort(Comparator.comparing(Candidate::term));
		return result;
	}

	@Override
	public int hashCode() {
		return Integer.hashCode(_size);
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof MostFrequentTerms terms && terms._size == _size;
	}

}
