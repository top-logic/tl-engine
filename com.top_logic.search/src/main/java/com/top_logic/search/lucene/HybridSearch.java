/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.index.SortedDocValues;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.index.Term;
import org.apache.lucene.queries.mlt.MoreLikeThis;
import org.apache.lucene.search.BooleanClause.Occur;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.DisjunctionMaxQuery;
import org.apache.lucene.search.DocIdSetIterator;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.KnnFloatVectorQuery;
import org.apache.lucene.search.MultiTermQuery;
import org.apache.lucene.search.PrefixQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.ScoreMode;
import org.apache.lucene.search.Scorer;
import org.apache.lucene.search.TermInSetQuery;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.Weight;
import org.apache.lucene.util.Bits;
import org.apache.lucene.util.BytesRef;
import org.apache.lucene.util.QueryBuilder;

/**
 * One query over words and meaning: BM25 on the German and the English field, k nearest neighbours
 * on the vectors, both under the same filter, fused by {@link Rrf} and collapsed to objects.
 *
 * <p>
 * <b>Ranked by objects.</b> Each side reads its chunks best first; the first chunk of an object gives
 * the object its rank on this side. A side reads until it has ranked {@link Request#depth()} objects,
 * whatever number of chunks an object has, so an object with a single short text is ranked as well as
 * one with hundreds of chunks. The fused order of the objects depends on the depth only, not on how
 * many objects a caller takes from it.
 * </p>
 *
 * <p>
 * <b>Bounded.</b> Each side reads at most {@link Request#maxChunks()} chunks, whatever the size of
 * the index. A caller that needs more asks again behind the objects it has.
 * </p>
 *
 * <p>
 * <b>Vector recall.</b> The vector graph holds each distinct vector once (see
 * {@link IndexSchema#VECTOR_KEY}); a vector found stands for every chunk with this vector that passes
 * the filter, with the vector's score. The vectors are quantized to 7 bits, and HNSW is approximate. The
 * meaning side therefore asks the graph for {@link Request#overfetch()} times the depth and orders
 * those candidates by the exact dot product of the raw float vectors, which the quantized format
 * keeps; while the vectors found stand for fewer chunks than the depth, it asks again for twice as
 * many.
 * </p>
 *
 * <p>
 * <b>Near, not only nearest.</b> The graph answers the nearest chunks however far they are, so a
 * query that nothing means answers unrelated text by meaning. A chunk whose exact cosine is below
 * {@link Request#minSimilarity()} is not found by meaning; words can still find it.
 * </p>
 */
public final class HybridSearch {

	/** The largest number of candidates the vector graph is asked for. */
	public static final int MAX_KNN = 10_000;

	/** The stored field a {@link Ranking} reads of a chunk. */
	private static final Set<String> OBJECT_FIELD = Set.of(IndexSchema.OBJECT);

	/** The tie breaker of the disjunction over the two language fields. */
	private static final float LANGUAGE_TIE_BREAKER = 0.1f;

	private HybridSearch() {
		// Static utility.
	}

	/**
	 * What to search.
	 *
	 * @param words
	 *        The word query without filter, or <code>null</code> for no word side; see
	 *        {@link HybridSearch#words(Analyzer, String)}.
	 * @param vector
	 *        The query vector, or <code>null</code> for no meaning side.
	 * @param filter
	 *        Which chunks may be found.
	 * @param depth
	 *        How many objects each side ranks at most.
	 * @param maxChunks
	 *        How many chunks each side reads at most, also when it has ranked fewer objects than
	 *        {@code depth}.
	 * @param overfetch
	 *        How many times the depth the vector graph is asked for, before the exact re-score.
	 * @param fusion
	 *        How the two rankings are fused.
	 * @param minSimilarity
	 *        The lowest cosine to the query vector a chunk of the meaning side needs; a chunk below it
	 *        is not found by meaning. 0 or less finds the nearest chunks however far they are.
	 */
	public record Request(Query words, float[] vector, IndexFilter filter, int depth, int maxChunks, int overfetch,
			Rrf fusion, float minSimilarity) {
		// A plain carrier.
	}

	/**
	 * One object found, with the best chunk that found it.
	 *
	 * @param object
	 *        The object identifier.
	 * @param score
	 *        The fused score.
	 * @param wordRank
	 *        The object's rank on the word side, from 1; 0 when words did not find it.
	 * @param meaningRank
	 *        The object's rank on the meaning side, from 1; 0 when meaning did not find it.
	 * @param cosine
	 *        The cosine of the object's best chunk to the query vector; {@link Float#NaN} when meaning
	 *        did not find it.
	 * @param chunk
	 *        The chunk that ranked the object best.
	 */
	public record ObjectHit(String object, double score, int wordRank, int meaningRank, float cosine,
			StoredChunk chunk) {
		// A plain carrier.
	}

	/**
	 * The fused objects of a search.
	 *
	 * @param hits
	 *        Every object either side found, best first.
	 * @param chunksRead
	 *        How many chunks and vectors both sides read together; bounded by the request, not by the
	 *        index.
	 * @param exhausted
	 *        Whether both sides read every chunk they could find, so a deeper search would find
	 *        nothing more.
	 */
	public record Result(List<ObjectHit> hits, int chunksRead, boolean exhausted) {
		// A plain carrier.
	}

	/**
	 * How many words of the index a beginning of a word stands for at most; the most frequent ones
	 * are taken, each weighed like a word of the query.
	 */
	private static final int PREFIX_EXPANSIONS = 50;

	/** A word of the user's text: letters and digits. */
	private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

	/**
	 * The word query for a text the user wrote, the last word also matching as the beginning of a
	 * word.
	 *
	 * @see #words(Analyzer, String, boolean)
	 */
	public static Query words(Analyzer analyzer, String text) {
		return words(analyzer, text, false);
	}

	/**
	 * The word query for a text the user wrote: its terms on both language fields, as one
	 * disjunction, so a word that matches in both fields does not count twice. One of the words
	 * suffices; the more of them a chunk holds, the higher it ranks.
	 *
	 * <p>
	 * Unless the match is exact, the last word of the text also matches as the beginning of a word,
	 * so a search while typing finds "Ticket" from "Tick". A text that holds the word as a whole ranks
	 * higher, as it matches both as the word and as its beginning. Every word before the last matches
	 * only as a whole.
	 * </p>
	 *
	 * @param exact
	 *        Whether the last word matches only as a whole word.
	 * @return The query, or <code>null</code> when the text has no searchable word (only stop words).
	 *
	 * @see #wordClauses(Analyzer, String, boolean)
	 */
	public static Query words(Analyzer analyzer, String text, boolean exact) {
		if (text == null || text.isBlank()) {
			return null;
		}
		QueryBuilder builder = new QueryBuilder(analyzer);
		Matcher last = lastWord(text);
		List<Query> perField = new ArrayList<>(IndexSchema.WORD_FIELDS.length);
		for (String field : IndexSchema.WORD_FIELDS) {
			Query query = builder.createBooleanQuery(field, text, Occur.SHOULD);
			if (query == null) {
				continue;
			}
			if (!exact && last != null) {
				Query prefix = prefix(analyzer, field, last.group());
				if (prefix != null) {
					query = new BooleanQuery.Builder()
						.add(query, Occur.SHOULD)
						.add(prefix, Occur.SHOULD)
						.build();
				}
			}
			perField.add(query);
		}
		return perField.isEmpty() ? null : new DisjunctionMaxQuery(perField, LANGUAGE_TIE_BREAKER);
	}

	/**
	 * One query per searchable word of the text, each matching the chunks that hold this word, on
	 * either language field; the last word, unless exact, also as the beginning of a word.
	 *
	 * <p>
	 * A stop word has no clause: the texts do not hold it either. The clauses decide which objects
	 * hold every word of a text, see {@link AllWords}; {@link #words(Analyzer, String, boolean)}
	 * ranks them.
	 * </p>
	 *
	 * @param exact
	 *        Whether the last word matches only as a whole word.
	 */
	public static List<Query> wordClauses(Analyzer analyzer, String text, boolean exact) {
		List<Query> result = new ArrayList<>();
		if (text == null) {
			return result;
		}
		QueryBuilder builder = new QueryBuilder(analyzer);
		Matcher words = WORD.matcher(text);
		boolean found = words.find();
		while (found) {
			String word = words.group();
			found = words.find();
			boolean isLast = !found;
			List<Query> perField = new ArrayList<>(IndexSchema.WORD_FIELDS.length);
			for (String field : IndexSchema.WORD_FIELDS) {
				Query whole = builder.createBooleanQuery(field, word, Occur.SHOULD);
				if (whole == null) {
					continue;
				}
				Query prefix = isLast && !exact ? prefix(analyzer, field, word) : null;
				perField.add(prefix == null ? whole
					: new BooleanQuery.Builder()
						.add(whole, Occur.SHOULD)
						.add(prefix, Occur.SHOULD)
						.build());
			}
			if (!perField.isEmpty()) {
				result.add(new DisjunctionMaxQuery(perField, LANGUAGE_TIE_BREAKER));
			}
		}
		return result;
	}

	/**
	 * The query for words beginning with the given word, or <code>null</code> when it normalizes to
	 * nothing.
	 */
	private static Query prefix(Analyzer analyzer, String field, String word) {
		BytesRef prefix = analyzer.normalize(field, word);
		if (prefix.length == 0) {
			return null;
		}
		return new PrefixQuery(new Term(field, prefix),
			new MultiTermQuery.TopTermsBlendedFreqScoringRewrite(PREFIX_EXPANSIONS));
	}

	/**
	 * The match of the last word of the text, or <code>null</code> when it has none.
	 */
	private static Matcher lastWord(String text) {
		Matcher words = WORD.matcher(text);
		int start = -1;
		while (words.find()) {
			start = words.start();
		}
		if (start < 0) {
			return null;
		}
		Matcher last = WORD.matcher(text);
		last.find(start);
		return last;
	}

	/**
	 * The word query for "objects like these texts": the most characteristic terms of the texts, by
	 * Lucene's {@link MoreLikeThis}, on both language fields.
	 *
	 * @return The query, or <code>null</code> when the texts have no characteristic term.
	 */
	public static Query like(IndexSearcher searcher, Analyzer analyzer, List<String> texts) throws IOException {
		if (texts.isEmpty()) {
			return null;
		}
		MoreLikeThis mlt = new MoreLikeThis(searcher.getIndexReader());
		mlt.setAnalyzer(analyzer);
		mlt.setMinTermFreq(1);
		mlt.setMinDocFreq(1);
		mlt.setMaxQueryTerms(25);
		List<Query> perField = new ArrayList<>(IndexSchema.WORD_FIELDS.length);
		for (String field : IndexSchema.WORD_FIELDS) {
			mlt.setFieldNames(new String[] { field });
			StringReader[] readers = new StringReader[texts.size()];
			for (int i = 0; i < readers.length; i++) {
				readers[i] = new StringReader(texts.get(i));
			}
			Query query = mlt.like(field, readers);
			if (query instanceof BooleanQuery bool && bool.clauses().isEmpty()) {
				continue;
			}
			perField.add(query);
		}
		return perField.isEmpty() ? null : new DisjunctionMaxQuery(perField, LANGUAGE_TIE_BREAKER);
	}

	/**
	 * Runs the search.
	 */
	public static Result search(IndexSearcher searcher, Request request) throws IOException {
		Query filter = request.filter().toQuery();
		StoredFields stored = searcher.storedFields();

		Ranking words = new Ranking(stored, request);
		boolean wordsExhausted = true;
		if (request.words() != null) {
			Query query = request.words();
			if (filter != null) {
				query = new BooleanQuery.Builder()
					.add(query, Occur.MUST)
					.add(filter, Occur.FILTER)
					.build();
			}
			wordsExhausted = words(searcher, query, words);
		}

		Ranking meanings = new Ranking(stored, request);
		int vectorsRead = 0;
		boolean meaningExhausted = true;
		if (request.vector() != null) {
			Meaning meaning = meaning(searcher, Vectors.normalized(request.vector()), request, filter);
			meanings = meaning.ranking();
			vectorsRead = meaning.vectorsRead();
			meaningExhausted = meaning.exhausted();
		}

		Rrf fusion = request.fusion();
		Map<String, ObjectHit> fused = new HashMap<>();
		for (Map.Entry<String, Side> entry : words.objects().entrySet()) {
			String object = entry.getKey();
			Side word = entry.getValue();
			Side meaning = meanings.objects().get(object);
			int meaningRank = meaning == null ? 0 : meaning.rank();
			int bestDoc = meaning != null && fusion.meaning(meaningRank) > fusion.word(word.rank()) ? meaning.doc()
				: word.doc();
			fused.put(object, new ObjectHit(object, fusion.score(word.rank(), meaningRank), word.rank(), meaningRank,
				meaning == null ? Float.NaN : meaning.score(), StoredChunk.read(bestDoc, stored.document(bestDoc))));
		}
		for (Map.Entry<String, Side> entry : meanings.objects().entrySet()) {
			String object = entry.getKey();
			if (fused.containsKey(object)) {
				continue;
			}
			Side meaning = entry.getValue();
			fused.put(object, new ObjectHit(object, fusion.score(0, meaning.rank()), 0, meaning.rank(),
				meaning.score(), StoredChunk.read(meaning.doc(), stored.document(meaning.doc()))));
		}
		List<ObjectHit> hits = new ArrayList<>(fused.values());
		hits.sort(Comparator.comparingDouble(ObjectHit::score).reversed().thenComparing(ObjectHit::object));
		boolean exhausted = wordsExhausted && meaningExhausted;
		return new Result(hits, words.chunks() + vectorsRead, exhausted);
	}

	/**
	 * Ranks the objects of the chunks the word query finds, reading the chunks best first in pages
	 * until the ranking is full.
	 *
	 * @return Whether every chunk the query finds was read.
	 */
	private static boolean words(IndexSearcher searcher, Query query, Ranking ranking) throws IOException {
		int page = Math.max(1, Math.min(ranking.depth(), ranking.maxChunks()));
		ScoreDoc after = null;
		while (true) {
			ScoreDoc[] chunks =
				(after == null ? searcher.search(query, page) : searcher.searchAfter(after, query, page)).scoreDocs;
			for (ScoreDoc chunk : chunks) {
				if (!ranking.add(chunk.doc, chunk.score)) {
					return false;
				}
			}
			if (chunks.length < page) {
				return true;
			}
			int left = ranking.maxChunks() - ranking.chunks();
			if (left <= 0) {
				return false;
			}
			after = chunks[chunks.length - 1];
			page = Math.min(page * 2, left);
		}
	}

	/**
	 * The objects of the meaning side.
	 *
	 * @param ranking
	 *        The objects, nearest first.
	 * @param vectorsRead
	 *        How many vectors the graph answered with.
	 * @param exhausted
	 *        Whether a deeper search would find no further chunk.
	 */
	private record Meaning(Ranking ranking, int vectorsRead, boolean exhausted) {
		// A plain carrier.
	}

	/**
	 * The objects of the chunks nearest to the given vector that pass the filter, at most
	 * {@link Request#depth()}.
	 *
	 * @param chunkFilter
	 *        The filter of the chunks, or <code>null</code> for every chunk.
	 */
	private static Meaning meaning(IndexSearcher searcher, float[] vector, Request request, Query chunkFilter)
			throws IOException {
		int depth = request.depth();
		StoredFields stored = searcher.storedFields();
		Query vectors = null;
		Query restriction = request.filter().withoutExclusions().toQuery();
		if (restriction != null) {
			List<BytesRef> keys = vectorKeys(searcher, restriction);
			if (keys.isEmpty()) {
				return new Meaning(new Ranking(stored, request), 0, true);
			}
			vectors = new TermInSetQuery(IndexSchema.VECTOR_KEY, keys);
		}
		int k = Math.min(MAX_KNN, Math.max(depth, depth * request.overfetch()));
		while (true) {
			ScoreDoc[] candidates =
				searcher.search(new KnnFloatVectorQuery(IndexSchema.VECTOR, vector, k, vectors), k).scoreDocs;
			boolean graphDone = candidates.length < k;
			List<ScoreDoc> nearest = rescore(searcher, vector, candidates);
			int near = 0;
			while (near < nearest.size() && nearest.get(near).score >= request.minSimilarity()) {
				near++;
			}
			if (request.minSimilarity() > 0 && near < nearest.size()) {
				// The rest is ordered by the exact cosine, so nothing deeper in the graph is nearer.
				nearest = nearest.subList(0, near);
				graphDone = true;
			}
			Ranking ranking = new Ranking(stored, request);
			if (!expand(searcher, nearest, chunkFilter, ranking)) {
				return new Meaning(ranking, candidates.length, false);
			}
			if (graphDone || k >= MAX_KNN) {
				return new Meaning(ranking, candidates.length, graphDone);
			}
			k = Math.min(MAX_KNN, k * 2);
		}
	}

	/**
	 * The distinct {@link IndexSchema#VECTOR_KEY keys} of the vectors of the chunks that pass the
	 * given filter.
	 */
	private static List<BytesRef> vectorKeys(IndexSearcher searcher, Query filter) throws IOException {
		Weight weight = searcher.createWeight(searcher.rewrite(filter), ScoreMode.COMPLETE_NO_SCORES, 1);
		Set<BytesRef> result = new HashSet<>();
		for (LeafReaderContext leaf : searcher.getIndexReader().leaves()) {
			Scorer scorer = weight.scorer(leaf);
			SortedDocValues keys = leaf.reader().getSortedDocValues(IndexSchema.VECTOR_REF);
			if (scorer == null || keys == null) {
				continue;
			}
			Bits live = leaf.reader().getLiveDocs();
			DocIdSetIterator docs = scorer.iterator();
			for (int doc = docs.nextDoc(); doc != DocIdSetIterator.NO_MORE_DOCS; doc = docs.nextDoc()) {
				if ((live == null || live.get(doc)) && keys.advanceExact(doc)) {
					result.add(BytesRef.deepCopyOf(keys.lookupOrd(keys.ordValue())));
				}
			}
		}
		return new ArrayList<>(result);
	}

	/**
	 * Adds to the ranking the chunks of the given vectors that pass the filter, in the order of the
	 * vectors, each with the score of its vector, until the ranking is full.
	 *
	 * @param vectors
	 *        Vector documents, nearest first.
	 * @param chunkFilter
	 *        The filter of the chunks, or <code>null</code> for every chunk.
	 * @return Whether every chunk of the vectors is in the ranking.
	 */
	private static boolean expand(IndexSearcher searcher, List<ScoreDoc> vectors, Query chunkFilter,
			Ranking ranking) throws IOException {
		StoredFields stored = searcher.storedFields();
		Set<String> keyField = Set.of(IndexSchema.VECTOR_KEY);
		for (ScoreDoc vector : vectors) {
			String key = stored.document(vector.doc, keyField).get(IndexSchema.VECTOR_KEY);
			Query chunks = new TermQuery(new Term(IndexSchema.VECTOR_REF, key));
			if (chunkFilter != null) {
				chunks = new BooleanQuery.Builder()
					.add(chunks, Occur.FILTER)
					.add(chunkFilter, Occur.FILTER)
					.build();
			}
			Weight weight = searcher.createWeight(searcher.rewrite(chunks), ScoreMode.COMPLETE_NO_SCORES, 1);
			for (LeafReaderContext leaf : searcher.getIndexReader().leaves()) {
				Scorer scorer = weight.scorer(leaf);
				if (scorer == null) {
					continue;
				}
				Bits live = leaf.reader().getLiveDocs();
				DocIdSetIterator docs = scorer.iterator();
				for (int doc = docs.nextDoc(); doc != DocIdSetIterator.NO_MORE_DOCS; doc = docs.nextDoc()) {
					if ((live == null || live.get(doc)) && !ranking.add(leaf.docBase + doc, vector.score)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/**
	 * The candidates ordered by the exact dot product of their raw vectors with the query, with that
	 * product as score.
	 */
	private static List<ScoreDoc> rescore(IndexSearcher searcher, float[] vector, ScoreDoc[] candidates)
			throws IOException {
		int[] docs = new int[candidates.length];
		for (int i = 0; i < docs.length; i++) {
			docs[i] = candidates[i].doc;
		}
		Map<Integer, float[]> raw = Vectors.read(searcher.getIndexReader(), IndexSchema.VECTOR, docs);
		List<ScoreDoc> exact = new ArrayList<>(candidates.length);
		for (ScoreDoc candidate : candidates) {
			float[] stored = raw.get(candidate.doc);
			if (stored != null) {
				exact.add(new ScoreDoc(candidate.doc, Vectors.dot(stored, vector)));
			}
		}
		exact.sort(Comparator.comparingDouble((ScoreDoc doc) -> doc.score).reversed()
			.thenComparingInt(doc -> doc.doc));
		return exact;
	}

	/** An object's place on one side: its rank, its best chunk and that chunk's score. */
	private record Side(int rank, int doc, float score) {
		// A plain carrier.
	}

	/**
	 * The objects of one side, ranked by the first of their chunks in the order the chunks are added.
	 */
	private static final class Ranking {

		private final StoredFields _stored;

		private final int _depth;

		private final int _maxChunks;

		private final Map<String, Side> _objects = new LinkedHashMap<>();

		private int _chunks;

		Ranking(StoredFields stored, Request request) {
			_stored = stored;
			_depth = request.depth();
			_maxChunks = request.maxChunks();
		}

		/**
		 * How many objects the ranking holds at most.
		 */
		int depth() {
			return _depth;
		}

		/**
		 * How many chunks the ranking reads at most.
		 */
		int maxChunks() {
			return _maxChunks;
		}

		/**
		 * How many chunks the ranking has read.
		 */
		int chunks() {
			return _chunks;
		}

		/**
		 * The objects with their ranks, best first.
		 */
		Map<String, Side> objects() {
			return _objects;
		}

		/**
		 * Adds the next chunk in rank order.
		 *
		 * @return Whether the chunk was taken; <code>false</code> when the ranking has read
		 *         {@link #maxChunks()} chunks or the chunk belongs to an object behind
		 *         {@link #depth()} objects, so no later chunk changes the ranking.
		 */
		boolean add(int doc, float score) throws IOException {
			if (_chunks >= _maxChunks) {
				return false;
			}
			String object = _stored.document(doc, OBJECT_FIELD).get(IndexSchema.OBJECT);
			if (!_objects.containsKey(object)) {
				if (_objects.size() >= _depth) {
					return false;
				}
				_objects.put(object, new Side(_objects.size() + 1, doc, score));
			}
			_chunks++;
			return true;
		}
	}

}
