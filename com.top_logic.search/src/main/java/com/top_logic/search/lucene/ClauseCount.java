/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.util.function.Supplier;

import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause.Occur;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.PrefixQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.QueryVisitor;
import org.apache.lucene.util.automaton.ByteRunAutomaton;

/**
 * The size of a query as {@link IndexSearcher#rewrite(Query)} compares it with
 * {@link IndexSearcher#getMaxClauseCount()}: the leaves of the nested query, prohibited ones included. A
 * phrase and a set of terms are one leaf each.
 *
 * @param fixed
 *        The leaves without those of a {@link PrefixQuery}.
 * @param prefixes
 *        The number of {@link PrefixQuery prefix queries}. Each is replaced by one leaf per word of the
 *        index it stands for.
 */
record ClauseCount(int fixed, int prefixes) {

	/**
	 * The size of the given query, <code>null</code> for no query.
	 */
	static ClauseCount of(Query query) {
		if (query == null) {
			return new ClauseCount(0, 0);
		}
		Counter counter = new Counter();
		query.visit(counter);
		return new ClauseCount(counter._fixed, counter._prefixes);
	}

	/**
	 * The size when each prefix query stands for the given number of words.
	 */
	int total(int expansions) {
		return fixed + prefixes * expansions;
	}

	private static final class Counter extends QueryVisitor {

		int _fixed;

		int _prefixes;

		Counter() {
			super();
		}

		@Override
		public QueryVisitor getSubVisitor(Occur occur, Query parent) {
			// The default leaves out prohibited clauses.
			return this;
		}

		@Override
		public void visitLeaf(Query query) {
			_fixed++;
		}

		@Override
		public void consumeTerms(Query query, Term... terms) {
			_fixed++;
		}

		@Override
		public void consumeTermsMatching(Query query, String field, Supplier<ByteRunAutomaton> automaton) {
			if (query instanceof PrefixQuery) {
				_prefixes++;
			} else {
				_fixed++;
			}
		}
	}

}
