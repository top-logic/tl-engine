/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.util.Map;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.CharArraySet;
import org.apache.lucene.analysis.core.KeywordAnalyzer;
import org.apache.lucene.analysis.de.GermanAnalyzer;
import org.apache.lucene.analysis.en.EnglishAnalyzer;
import org.apache.lucene.analysis.miscellaneous.PerFieldAnalyzerWrapper;
import org.apache.lucene.search.FieldExistsQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.util.Version;

/**
 * The fields of a chunk document and how the word fields are analysed.
 *
 * <p>
 * One Lucene document holds one chunk of one object. A short object has one chunk, a long text many.
 * Every chunk carries the filter fields of its object (type, filter attributes), so a filter inside the
 * query sees every chunk.
 * </p>
 *
 * <p>
 * A vector is held once, in a vector document of its own ({@link #VECTOR_KEY}, {@link #VECTOR}),
 * however many chunks have it; a chunk names it by its {@link #VECTOR_REF}. The vector graph then
 * holds each distinct vector once: many equal vectors in the graph fill each other's neighbour
 * lists, and a search through it no longer reaches the nearest ones. Equal vectors come from equal
 * texts, but also from different texts, e.g. texts that agree up to the input limit of the model. A
 * vector document has none of the chunk fields, so no query for chunks finds it.
 * </p>
 */
public final class IndexSchema {

	/**
	 * The version of the document layout.
	 *
	 * <p>
	 * Part of every generation's fingerprint: a change of a field or of an analyzer must raise it, so
	 * that the index is built again rather than read with a layout it was not written with.
	 * </p>
	 */
	public static final int SCHEMA_VERSION = 4;

	/** The object a chunk belongs to, as {@code ObjectKey.asString()}. Term of replace and delete. */
	public static final String OBJECT = "object";

	/** The identifier of a chunk: {@code <object>#<attribute>#<n>}. */
	public static final String CHUNK = "chunk";

	/** The qualified name of the object's type and of each of its super types. */
	public static final String TYPE = "type";

	/** Prefix of the field of a filter attribute, e.g. {@code kw.status}. */
	public static final String KEYWORD_PREFIX = "kw.";

	/** The attribute the chunk's text came from; the reader must be allowed to read it. */
	public static final String ATTRIBUTE = "attr";

	/** Where in the attribute's text the chunk lies, see {@link Locator}. */
	public static final String LOCATOR = "loc";

	/** The revision of the object that was indexed. */
	public static final String REVISION = "rev";

	/** The chunk text itself, for the snippet of a hit. */
	public static final String TEXT = "text";

	/** Hash of the text that was embedded, to reuse a vector when the text did not change. */
	public static final String TEXT_HASH = "text_hash";

	/**
	 * The {@link #VECTOR_KEY} of the chunk's vector. Indexed, stored and as doc values.
	 */
	public static final String VECTOR_REF = "vec_ref";

	/**
	 * A query for all chunk documents, leaving out the vector documents.
	 */
	public static Query chunks() {
		return new FieldExistsQuery(REVISION);
	}

	/** The {@link Vectors#key(float[]) key} of the vector a vector document holds. */
	public static final String VECTOR_KEY = "vec_key";

	/** The embedding model that computed the chunk's vector. */
	public static final String MODEL = "model";

	/** The chunk text, analysed for German. */
	public static final String TEXT_DE = "text_de";

	/** The chunk text, analysed for English. */
	public static final String TEXT_EN = "text_en";

	/** The normalized embedding of a vector document, see {@link #VECTOR_KEY}. */
	public static final String VECTOR = "vec";

	/** The label of the chunk's object, analysed for German. */
	public static final String LABEL_DE = "label_de";

	/** The label of the chunk's object, analysed for English. */
	public static final String LABEL_EN = "label_en";

	/**
	 * The labels of the type of the chunk's object in every language of the application, analysed
	 * for German.
	 */
	public static final String TYPE_LABEL_DE = "type_de";

	/**
	 * The labels of the type of the chunk's object in every language of the application, analysed
	 * for English.
	 */
	public static final String TYPE_LABEL_EN = "type_en";

	/** The fields of the chunk text, each analysed for one language. */
	public static final String[] WORD_FIELDS = { TEXT_DE, TEXT_EN };

	/** The fields of the object's label, each analysed for one language. */
	public static final String[] LABEL_FIELDS = { LABEL_DE, LABEL_EN };

	/** The fields of the labels of the object's type, each analysed for one language. */
	public static final String[] TYPE_LABEL_FIELDS = { TYPE_LABEL_DE, TYPE_LABEL_EN };

	private IndexSchema() {
		// Constants only.
	}

	/**
	 * The field of the filter attribute of the given name.
	 */
	public static String keywordField(String name) {
		return KEYWORD_PREFIX + name;
	}

	/**
	 * The analyzer of the index: German for {@link #TEXT_DE}, {@link #LABEL_DE} and
	 * {@link #TYPE_LABEL_DE}, English for {@link #TEXT_EN}, {@link #LABEL_EN} and
	 * {@link #TYPE_LABEL_EN}, none for every other field.
	 *
	 * <p>
	 * {@link GermanAnalyzer} is standard tokenizer, lower case, stop words,
	 * {@code GermanNormalizationFilter} and {@code GermanLightStemFilter} - the chain the engine's
	 * word index uses. It splits no compounds: no compound data with a licence this product can
	 * ship exists, and the meaning side covers many compounds.
	 * </p>
	 *
	 * <p>
	 * Both fields remove the stop words of both languages ({@link #STOP_WORDS}). Every text goes
	 * into both fields, whatever its language, so a field that knows only its own stop words matches
	 * the other language's: the English "at" in the German field, the German "die" in the English
	 * one. A query of function words and one rare word then finds every text that shares only a
	 * function word. The price: the English words "die", "war", "man", "hat", "den", "bin", "nun" and
	 * the German "Not" are not found by words; the meaning side still finds them.
	 * </p>
	 */
	public static Analyzer analyzer() {
		return new PerFieldAnalyzerWrapper(new KeywordAnalyzer(),
			Map.of(TEXT_DE, new GermanAnalyzer(STOP_WORDS), TEXT_EN, new EnglishAnalyzer(STOP_WORDS),
				LABEL_DE, new GermanAnalyzer(STOP_WORDS), LABEL_EN, new EnglishAnalyzer(STOP_WORDS),
				TYPE_LABEL_DE, new GermanAnalyzer(STOP_WORDS), TYPE_LABEL_EN, new EnglishAnalyzer(STOP_WORDS)));
	}

	/** The German and the English stop words of Lucene, see {@link #analyzer()}. */
	static final CharArraySet STOP_WORDS;

	static {
		CharArraySet stopWords = new CharArraySet(GermanAnalyzer.getDefaultStopSet(), true);
		stopWords.addAll(EnglishAnalyzer.ENGLISH_STOP_WORDS_SET);
		STOP_WORDS = CharArraySet.unmodifiableSet(stopWords);
	}

	/**
	 * The major version of the Lucene that writes the index; part of the fingerprint.
	 */
	public static int luceneMajor() {
		return Version.LATEST.major;
	}

}
