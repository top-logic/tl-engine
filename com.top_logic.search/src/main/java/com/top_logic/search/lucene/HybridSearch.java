/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.index.SortedDocValues;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.index.Term;
import org.apache.lucene.queries.mlt.MoreLikeThis;
import org.apache.lucene.search.BooleanClause.Occur;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.BoostQuery;
import org.apache.lucene.search.DisjunctionMaxQuery;
import org.apache.lucene.search.DocIdSetIterator;
import org.apache.lucene.search.FieldExistsQuery;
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
 * the filter, with the vector's score. When at most {@link #MAX_KNN} vectors pass the filter, all of them
 * are compared with the query, so no near vector is missed. Among more vectors the graph is searched. The
 * graph is approximate, and its vectors are quantized to 7 bits. The meaning side therefore asks it for
 * {@link Request#overfetch()} times the depth and orders those candidates by the exact dot product of
 * the raw float vectors, which the quantized format keeps; while the vectors found stand for fewer chunks
 * than the depth, it asks again for twice as many.
 * </p>
 *
 * <p>
 * <b>Near, not only nearest.</b> The graph answers the nearest chunks however far they are, so a
 * query that nothing means answers unrelated text by meaning. A chunk whose exact cosine is below
 * {@link Request#minSimilarity()} is not found by meaning; words can still find it.
 * </p>
 */
public final class HybridSearch {

	/**
	 * The largest number of candidates the vector graph is asked for, and the largest number of vectors that are all
	 * compared with the query.
	 */
	public static final int MAX_KNN = 10_000;

	/** The stored field a {@link Ranking} reads of a chunk. */
	private static final Set<String> OBJECT_FIELD = Set.of(IndexSchema.OBJECT);

	/** The tie breaker of the disjunction over the fields a word can match in. */
	private static final float LANGUAGE_TIE_BREAKER = 0.1f;

	private HybridSearch() {
		// Static utility.
	}

	/**
	 * What to search.
	 *
	 * @param words
	 *        The word query without filter, or <code>null</code> for no word side; see
	 *        {@link HybridSearch#words(Analyzer, String, boolean, WordWeights, Languages, Query)}.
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

	/**
	 * How much a match of a query word counts in each kind of field, relative to a match in the text
	 * of a chunk.
	 *
	 * @param label
	 *        The weight of a match in the label of the object in the language of the reader, see
	 *        {@link IndexSchema#labelField(String)}.
	 * @param type
	 *        The weight of a match in a label of the object's type in the language of the reader,
	 *        see {@link IndexSchema#typeLabelField(String)}.
	 * @param otherLanguage
	 *        The factor of {@link #label()} and {@link #type()} for a match in a label in another
	 *        language than the reader's.
	 */
	public record WordWeights(float label, float type, float otherLanguage) {

		/** The default weight of a match in the label of the object. */
		public static final float DEFAULT_LABEL = 4;

		/** The default weight of a match in a label of the object's type. */
		public static final float DEFAULT_TYPE = 3;

		/** The default factor for a match in a label in another language than the reader's. */
		public static final float DEFAULT_OTHER_LANGUAGE = 0.5f;

		/** {@link #DEFAULT_LABEL}, {@link #DEFAULT_TYPE} and {@link #DEFAULT_OTHER_LANGUAGE}. */
		public static final WordWeights DEFAULT =
			new WordWeights(DEFAULT_LABEL, DEFAULT_TYPE, DEFAULT_OTHER_LANGUAGE);
	}

	/**
	 * The languages whose label fields a word query searches.
	 *
	 * @param reader
	 *        The {@link java.util.Locale#getLanguage() language} of the reader; a match in its label
	 *        fields counts fully. <code>null</code> when unknown: then every language counts as
	 *        another language.
	 * @param all
	 *        The languages of the application, see {@link IndexSchema#labelField(String)}.
	 */
	public record Languages(String reader, Collection<String> all) {

		/** No label field is searched. */
		public static final Languages NONE = new Languages(null, List.of());
	}

	/**
	 * How much a match of the last query word as the beginning of a word counts, relative to a match
	 * of the whole word.
	 */
	public static final float PREFIX_WEIGHT = 0.5f;

	/**
	 * The word query for a text the user wrote over the texts only, the last word also matching as
	 * the beginning of a word.
	 *
	 * @see #words(Analyzer, String, boolean, WordWeights, Languages, Query)
	 */
	public static Query words(Analyzer analyzer, String text) {
		return words(analyzer, text, false);
	}

	/**
	 * The word query for a text the user wrote over the texts only.
	 *
	 * @see #words(Analyzer, String, boolean, WordWeights, Languages, Query)
	 */
	public static Query words(Analyzer analyzer, String text, boolean exact) {
		return words(analyzer, text, exact, WordWeights.DEFAULT, Languages.NONE, null);
	}

	/**
	 * The word query for a text the user wrote: one of its words or {@link QueryText phrases}
	 * suffices; the more of them a chunk holds, the higher it ranks.
	 *
	 * <p>
	 * Each word and each phrase is one
	 * {@link #wordClauses(Analyzer, String, boolean, WordWeights, Languages, Query) clause}. A word
	 * has its best match among the text of the chunk, the labels of the object and the labels of its
	 * type. A match in the label counts more than one in the text, so an object named by the query
	 * ranks above a long text that mentions the word; a label in the language of the reader counts
	 * more than one in another language. A phrase matches in the text of the chunk.
	 * </p>
	 *
	 * <p>
	 * Unless the match is exact, the last word of the text also matches as the beginning of a word,
	 * so a search while typing finds "Ticket" from "Tick". Such a match counts {@link #PREFIX_WEIGHT}
	 * of a match of the whole word, so a text that holds the word as a whole ranks higher. Every word
	 * before the last and every word of a phrase matches only as a whole; a text that ends with a
	 * phrase has no such last word.
	 * </p>
	 *
	 * <p>
	 * A single letter that an apostrophe {@link QueryText.Word#splitOff() splits off} a longer part of a
	 * word raises the rank of a chunk, but does not find one, unless the text has nothing else to
	 * search: "O'Neill" finds "Neill", but not "O'Brien".
	 * </p>
	 *
	 * <p>
	 * The query does not require a phrase: which objects hold every phrase decide
	 * {@link #phraseClauses(Analyzer, String)} and {@link AllWords}.
	 * </p>
	 *
	 * @param exact
	 *        Whether the last word matches only as a whole word.
	 * @param weights
	 *        How much a match in the labels of the object and of its type counts.
	 * @param languages
	 *        The languages of the label fields and the reader's among them.
	 * @param textOnly
	 *        The chunks whose labels match a word only together with their text, see
	 *        {@link IndexFilter#restricted()}; <code>null</code> for none.
	 * @return The query, or <code>null</code> when the text has no searchable word (only stop words).
	 */
	public static Query words(Analyzer analyzer, String text, boolean exact, WordWeights weights,
			Languages languages, Query textOnly) {
		List<Clause> clauses = clauses(analyzer, text, exact, weights, languages, textOnly);
		if (clauses.isEmpty()) {
			return null;
		}
		List<Query> finding = clauses.stream().filter(clause -> !clause.splitOff()).map(Clause::query).toList();
		if (finding.isEmpty() || finding.size() == clauses.size()) {
			return anyOf(clauses.stream().map(Clause::query).toList());
		}
		BooleanQuery.Builder result = new BooleanQuery.Builder().add(anyOf(finding), Occur.MUST);
		for (Clause clause : clauses) {
			if (clause.splitOff()) {
				result.add(clause.query(), Occur.SHOULD);
			}
		}
		return result.build();
	}

	private static Query anyOf(List<Query> queries) {
		BooleanQuery.Builder result = new BooleanQuery.Builder();
		for (Query query : queries) {
			result.add(query, Occur.SHOULD);
		}
		return result.build();
	}

	/**
	 * The {@link #wordClauses(Analyzer, String, boolean, WordWeights, Languages, Query) clauses} of
	 * the words of a text over the texts only.
	 */
	public static List<Query> wordClauses(Analyzer analyzer, String text, boolean exact) {
		return wordClauses(analyzer, text, exact, WordWeights.DEFAULT, Languages.NONE, null);
	}

	/**
	 * One query per searchable word of the text, each matching the chunks that hold this word in
	 * their text, in a label of their object or in a label of its type; the last word, unless exact,
	 * also as the beginning of a word. Then one query per {@link QueryText phrase}, see
	 * {@link #phraseClauses(Analyzer, String)}.
	 *
	 * <p>
	 * A stop word has no clause: the texts do not hold it either. The clauses decide which objects
	 * hold every word of a text, see {@link AllWords};
	 * {@link #words(Analyzer, String, boolean, WordWeights, Languages, Query)} ranks them.
	 * </p>
	 *
	 * <p>
	 * A chunk matching the query {@code textOnly} is not found by its labels alone: it matches a word only
	 * when its text holds the word, and then a match in the labels still counts with its weight.
	 * </p>
	 *
	 * @param exact
	 *        Whether the last word matches only as a whole word.
	 * @param weights
	 *        How much a match in the labels of the object and of its type counts.
	 * @param languages
	 *        The languages of the label fields and the reader's among them.
	 * @param textOnly
	 *        The chunks that a word finds by their text only, see {@link IndexFilter#restricted()};
	 *        <code>null</code> for none.
	 */
	public static List<Query> wordClauses(Analyzer analyzer, String text, boolean exact, WordWeights weights,
			Languages languages, Query textOnly) {
		return clauses(analyzer, text, exact, weights, languages, textOnly).stream().map(Clause::query).toList();
	}

	/**
	 * The query for a word or a phrase.
	 *
	 * @param splitOff
	 *        See {@link QueryText.Word#splitOff()}.
	 */
	private record Clause(Query query, boolean splitOff) {
		// A plain carrier.
	}

	private static List<Clause> clauses(Analyzer analyzer, String text, boolean exact, WordWeights weights,
			Languages languages, Query textOnly) {
		List<Clause> result = new ArrayList<>();
		if (text == null) {
			return result;
		}
		QueryText query = QueryText.parse(text);
		QueryBuilder builder = new QueryBuilder(analyzer);
		List<QueryText.Word> words = query.splitWords();
		boolean prefixes = !exact && query.endsWithWords();
		for (int n = 0; n < words.size(); n++) {
			QueryText.Word word = words.get(n);
			boolean last = n == words.size() - 1;
			List<Query> texts = new ArrayList<>();
			List<Query> labels = new ArrayList<>();
			addWord(texts, labels, builder, analyzer, word.text(), prefixes && last, weights, languages);
			if (word.joined() != null) {
				boolean partOfLast = word.end() == words.get(words.size() - 1).end();
				addWord(texts, labels, builder, analyzer, word.joined(), prefixes && partOfLast, weights, languages);
			}
			List<Query> perField = new ArrayList<>(texts);
			if (textOnly == null) {
				perField.addAll(labels);
			} else {
				Query withoutText = withoutText(textOnly, texts);
				for (Query label : labels) {
					perField.add(new BooleanQuery.Builder()
						.add(label, Occur.MUST)
						.add(withoutText, Occur.MUST_NOT)
						.build());
				}
			}
			if (!perField.isEmpty()) {
				result.add(new Clause(new DisjunctionMaxQuery(perField, LANGUAGE_TIE_BREAKER), word.splitOff()));
			}
		}
		for (Query phrase : phraseClauses(builder, query)) {
			result.add(new Clause(phrase, false));
		}
		return result;
	}

	/**
	 * One query per {@link QueryText phrase} of the text, each matching the chunks that hold the
	 * words of the phrase one after the other in this order, on either language field.
	 *
	 * <p>
	 * A phrase of stop words only has no clause. A search requires every phrase in a text of the
	 * object, see {@link AllWords}.
	 * </p>
	 */
	public static List<Query> phraseClauses(Analyzer analyzer, String text) {
		return phraseClauses(new QueryBuilder(analyzer), QueryText.parse(text));
	}

	private static List<Query> phraseClauses(QueryBuilder builder, QueryText query) {
		List<Query> result = new ArrayList<>();
		for (String phrase : query.phrases()) {
			List<Query> perField = new ArrayList<>(IndexSchema.WORD_FIELDS.length);
			for (String field : IndexSchema.WORD_FIELDS) {
				Query phraseQuery = builder.createPhraseQuery(field, phrase);
				if (phraseQuery != null) {
					perField.add(phraseQuery);
				}
			}
			if (!perField.isEmpty()) {
				result.add(new DisjunctionMaxQuery(perField, LANGUAGE_TIE_BREAKER));
			}
		}
		return result;
	}

	/**
	 * The chunks matching the given query whose text matches none of the given queries.
	 */
	private static Query withoutText(Query chunks, List<Query> texts) {
		BooleanQuery.Builder result = new BooleanQuery.Builder().add(chunks, Occur.FILTER);
		for (Query text : texts) {
			result.add(text, Occur.MUST_NOT);
		}
		return result.build();
	}

	/**
	 * Adds the queries for the given word on the text fields and on the label fields of all languages.
	 *
	 * @param prefix
	 *        Whether the word also matches as the beginning of a word, with {@link #PREFIX_WEIGHT}.
	 */
	private static void addWord(List<Query> texts, List<Query> labels, QueryBuilder builder, Analyzer analyzer,
			String word, boolean prefix, WordWeights weights, Languages languages) {
		addFields(texts, builder, analyzer, IndexSchema.WORD_FIELDS, word, prefix, 1);
		for (String language : languages.all()) {
			float factor = language.equals(languages.reader()) ? 1 : weights.otherLanguage();
			addField(labels, builder, analyzer, IndexSchema.labelField(language), word, prefix,
				weights.label() * factor);
			addField(labels, builder, analyzer, IndexSchema.typeLabelField(language), word, prefix,
				weights.type() * factor);
		}
	}

	/**
	 * Adds the queries for the given word on the given fields.
	 *
	 * @param prefix
	 *        Whether the word also matches as the beginning of a word, with {@link #PREFIX_WEIGHT}.
	 * @param weight
	 *        How much a match on these fields counts.
	 */
	private static void addFields(List<Query> result, QueryBuilder builder, Analyzer analyzer, String[] fields,
			String word, boolean prefix, float weight) {
		for (String field : fields) {
			addField(result, builder, analyzer, field, word, prefix, weight);
		}
	}

	/**
	 * Adds the query for the given word on the given field.
	 *
	 * @param prefix
	 *        Whether the word also matches as the beginning of a word, with {@link #PREFIX_WEIGHT}.
	 * @param weight
	 *        How much a match on this field counts.
	 */
	private static void addField(List<Query> result, QueryBuilder builder, Analyzer analyzer, String field,
			String word, boolean prefix, float weight) {
		Query whole = builder.createBooleanQuery(field, word, Occur.SHOULD);
		if (whole == null) {
			return;
		}
		Query start = prefix ? prefix(analyzer, field, word) : null;
		Query query = start == null ? whole
			: new BooleanQuery.Builder()
				.add(whole, Occur.SHOULD)
				.add(new BoostQuery(start, PREFIX_WEIGHT), Occur.SHOULD)
				.build();
		result.add(weight == 1 ? query : new BoostQuery(query, weight));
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
	 * The word query for "objects like these texts": the most characteristic terms of the texts, by
	 * Lucene's {@link MoreLikeThis}, on both language fields. A single letter that an apostrophe splits
	 * off a longer part of a word is not characteristic.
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
				readers[i] = new StringReader(Apostrophes.withoutSplitOffLetters(texts.get(i)));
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
		int eligible;
		Query restriction = request.filter().withoutExclusions().toQuery();
		if (restriction != null) {
			List<BytesRef> keys = vectorKeys(searcher, restriction);
			if (keys.isEmpty()) {
				return new Meaning(new Ranking(stored, request), 0, true);
			}
			vectors = new TermInSetQuery(IndexSchema.VECTOR_KEY, keys);
			eligible = keys.size();
		} else {
			eligible = searcher.count(new FieldExistsQuery(IndexSchema.VECTOR));
		}
		int k = Math.min(MAX_KNN, Math.max(depth, depth * request.overfetch()));
		// Asked for at least as many vectors as there are, Lucene compares all of them instead of following the graph.
		boolean complete = eligible <= MAX_KNN;
		if (complete) {
			k = Math.max(k, eligible);
		}
		while (true) {
			ScoreDoc[] candidates =
				searcher.search(new KnnFloatVectorQuery(IndexSchema.VECTOR, vector, k, vectors), k).scoreDocs;
			boolean graphDone = complete || candidates.length < k;
			List<ScoreDoc> nearest = rescore(searcher, vector, candidates);
			int near = 0;
			while (near < nearest.size() && nearest.get(near).score >= request.minSimilarity()) {
				near++;
			}
			if (request.minSimilarity() > 0 && near < nearest.size()) {
				// The candidates reach beyond the near vectors, so a deeper search is not worth its costs.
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
