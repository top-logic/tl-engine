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
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import junit.framework.TestCase;

import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field.Store;
import org.apache.lucene.document.StringField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.NoMergePolicy;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.MultiTermQuery;
import org.apache.lucene.search.MultiTermQuery.TopTermsBlendedFreqScoringRewrite;
import org.apache.lucene.search.PrefixQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.QueryVisitor;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;

/**
 * {@link MostFrequentTerms} selects by the number of documents over all segments of the index and scores as
 * {@link TopTermsBlendedFreqScoringRewrite} does.
 */
public class TestMostFrequentTerms extends TestCase {

	private static final String FIELD = "field";

	private static final int SEGMENTS = 5;

	private final Map<String, Integer> _documents = new TreeMap<>();

	private Directory _dir;

	private DirectoryReader _reader;

	private IndexSearcher _searcher;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = new ByteBuffersDirectory();
		Random random = new Random(31018);
		try (IndexWriter writer =
			new IndexWriter(_dir, new IndexWriterConfig().setMergePolicy(NoMergePolicy.INSTANCE))) {
			for (int segment = 0; segment < SEGMENTS; segment++) {
				for (int n = 0; n < 300; n++) {
					Set<String> terms = new TreeSet<>();
					for (int i = 0; i < 4; i++) {
						terms.add((random.nextBoolean() ? "a" : "b") + random.nextInt(1 + random.nextInt(200)));
					}
					Document document = new Document();
					for (String term : terms) {
						document.add(new StringField(FIELD, term, Store.NO));
						_documents.merge(term, Integer.valueOf(1), Integer::sum);
					}
					writer.addDocument(document);
				}
				writer.commit();
			}
		}
		_reader = DirectoryReader.open(_dir);
		assertEquals(SEGMENTS, _reader.leaves().size());
		_searcher = new IndexSearcher(_reader);
	}

	@Override
	protected void tearDown() throws Exception {
		_reader.close();
		_dir.close();
		super.tearDown();
	}

	/** The terms in most documents are taken, equally frequent ones in their order. */
	public void testSelection() throws IOException {
		for (String prefix : List.of("a", "b1", "")) {
			List<String> expected = _documents.keySet().stream().filter(term -> term.startsWith(prefix))
				.sorted(Comparator.comparingInt((String term) -> -_documents.get(term).intValue()))
				.toList();
			// The map is sorted by term, and the sort is stable.
			for (int size : new int[] { 1, 2, 10, 50, 1000 }) {
				Query query = query(prefix, new MostFrequentTerms(size));
				assertEquals(prefix + ", " + size,
					Set.copyOf(expected.subList(0, Math.min(size, expected.size()))), terms(_searcher.rewrite(query)));
			}
		}
	}

	/** The query has the size {@link ClauseCount} expects before the terms are known. */
	public void testClauseCount() throws IOException {
		Query query = query("a", new MostFrequentTerms(50));
		assertEquals(50, ClauseCount.of(query).total(50));
		assertEquals(new ClauseCount(50, 0), ClauseCount.of(_searcher.rewrite(query)));
	}

	/** Where all terms are taken, the scores are those of the rewrite method of the library. */
	public void testScores() throws IOException {
		ScoreDoc[] expected = search(new TopTermsBlendedFreqScoringRewrite(1000));
		ScoreDoc[] actual = search(new MostFrequentTerms(1000));
		assertTrue(expected.length > 0);
		assertEquals(expected.length, actual.length);
		for (int n = 0; n < expected.length; n++) {
			assertEquals(expected[n].doc, actual[n].doc);
			assertEquals(expected[n].score, actual[n].score);
		}
	}

	/** Without a matching term or without the field, nothing is found. */
	public void testNoTerm() throws IOException {
		assertTrue(_searcher.rewrite(query("c", new MostFrequentTerms(10))) instanceof MatchNoDocsQuery);
		assertTrue(_searcher.rewrite(
			new PrefixQuery(new Term("other", "a"), new MostFrequentTerms(10))) instanceof MatchNoDocsQuery);
	}

	/** Queries are equal only when they take the same number of terms. */
	public void testEquals() {
		assertEquals(query("a", new MostFrequentTerms(10)), query("a", new MostFrequentTerms(10)));
		assertFalse(query("a", new MostFrequentTerms(10)).equals(query("a", new MostFrequentTerms(11))));
	}

	private ScoreDoc[] search(MultiTermQuery.RewriteMethod method) throws IOException {
		return _searcher.search(query("a1", method), 5000).scoreDocs;
	}

	private static Query query(String prefix, MultiTermQuery.RewriteMethod method) {
		return new PrefixQuery(new Term(FIELD, prefix), method);
	}

	private static Set<String> terms(Query query) {
		List<String> result = new ArrayList<>();
		query.visit(new QueryVisitor() {
			@Override
			public void consumeTerms(Query leaf, Term... terms) {
				for (Term term : terms) {
					result.add(term.text());
				}
			}
		});
		return Set.copyOf(result);
	}

}
