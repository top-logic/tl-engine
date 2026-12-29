/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.util.Collection;
import java.util.Map;

import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field.Store;
import org.apache.lucene.document.KnnFloatVectorField;
import org.apache.lucene.document.LongPoint;
import org.apache.lucene.document.NumericDocValuesField;
import org.apache.lucene.document.SortedDocValuesField;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.VectorSimilarityFunction;
import org.apache.lucene.util.BytesRef;

/**
 * One chunk of one object, as it is written into the index.
 *
 * @param object
 *        The object, as {@code ObjectKey.asString()}, e.g. {@code Statement:4711}.
 * @param attribute
 *        The name of the attribute the text came from.
 * @param locator
 *        Where the text lies in the attribute.
 * @param types
 *        The qualified names of the object's type and of its super types.
 * @param keywords
 *        The values of the object's filter attributes by attribute name.
 * @param labels
 *        Per {@link java.util.Locale#getLanguage() language} of the application the labels of the
 *        object in it, see {@link IndexSchema#labelField(String)}.
 * @param typeLabels
 *        Per language of the application the labels of the object's type in it, see
 *        {@link IndexSchema#typeLabelField(String)}.
 * @param revision
 *        The revision of the object that was indexed.
 * @param text
 *        The chunk's text: what the word fields analyse and what a hit shows.
 * @param spellings
 *        Other spellings of the values in the text, e.g. a number in the format of each language: the
 *        word fields analyse them, a hit does not show them.
 * @param textHash
 *        Hash of the text that was embedded (which may carry a prefix the chunk text does not).
 * @param model
 *        The embedding model that computed {@code vector}; <code>null</code> without a vector.
 * @param vector
 *        The normalized embedding, or <code>null</code> when the chunk has none (word mode). It is not
 *        part of the chunk's document but of the {@link #vectorDocument(String, float[]) vector
 *        document} of its {@link #vectorKey()}.
 */
public record ChunkDocument(String object, String attribute, Locator locator, Collection<String> types,
		Map<String, ? extends Collection<String>> keywords, Map<String, ? extends Collection<String>> labels,
		Map<String, ? extends Collection<String>> typeLabels,
		long revision, String text, Collection<String> spellings,
		String textHash, String model, float[] vector) {

	/**
	 * The identifier of the chunk, unique in the index.
	 */
	public String chunkId() {
		return object + "#" + attribute + "#" + locator.chunk();
	}

	/**
	 * The Lucene document of this chunk.
	 */
	public Document toDocument() {
		Document doc = new Document();
		doc.add(new StringField(IndexSchema.OBJECT, object, Store.YES));
		doc.add(new StringField(IndexSchema.CHUNK, chunkId(), Store.YES));
		for (String type : types) {
			doc.add(new StringField(IndexSchema.TYPE, type, Store.NO));
		}
		for (Map.Entry<String, ? extends Collection<String>> keyword : keywords.entrySet()) {
			String field = IndexSchema.keywordField(keyword.getKey());
			for (String value : keyword.getValue()) {
				doc.add(new StringField(field, value, Store.NO));
			}
		}
		doc.add(new StringField(IndexSchema.ATTRIBUTE, attribute, Store.YES));
		doc.add(new StoredField(IndexSchema.LOCATOR, locator.format()));
		doc.add(new LongPoint(IndexSchema.REVISION, revision));
		doc.add(new NumericDocValuesField(IndexSchema.REVISION, revision));
		doc.add(new StoredField(IndexSchema.REVISION, revision));
		doc.add(new StoredField(IndexSchema.TEXT, text));
		for (String field : IndexSchema.WORD_FIELDS) {
			doc.add(new TextField(field, text, Store.NO));
			for (String spelling : spellings) {
				doc.add(new TextField(field, spelling, Store.NO));
			}
		}
		for (Map.Entry<String, ? extends Collection<String>> language : labels.entrySet()) {
			addLabels(doc, IndexSchema.labelField(language.getKey()), language.getValue());
		}
		for (Map.Entry<String, ? extends Collection<String>> language : typeLabels.entrySet()) {
			addLabels(doc, IndexSchema.typeLabelField(language.getKey()), language.getValue());
		}
		if (vector != null) {
			doc.add(new StringField(IndexSchema.TEXT_HASH, textHash, Store.YES));
			String key = vectorKey();
			doc.add(new StringField(IndexSchema.VECTOR_REF, key, Store.YES));
			doc.add(new SortedDocValuesField(IndexSchema.VECTOR_REF, new BytesRef(key)));
			doc.add(new StringField(IndexSchema.MODEL, model, Store.YES));
		}
		return doc;
	}

	private static void addLabels(Document doc, String field, Collection<String> labels) {
		for (String label : labels) {
			if (label != null && !label.isBlank()) {
				doc.add(new TextField(field, label, Store.NO));
			}
		}
	}

	/**
	 * The {@link Vectors#key(float[]) key} of the chunk's normalized vector, <code>null</code> when
	 * it has none.
	 */
	public String vectorKey() {
		return vector == null ? null : Vectors.key(Vectors.normalized(vector));
	}

	/**
	 * The vector document of the given vector with the given {@link #vectorKey() key}, see
	 * {@link IndexSchema#VECTOR_KEY}.
	 */
	public static Document vectorDocument(String key, float[] vector) {
		Document doc = new Document();
		doc.add(new StringField(IndexSchema.VECTOR_KEY, key, Store.YES));
		doc.add(new KnnFloatVectorField(IndexSchema.VECTOR, Vectors.normalized(vector),
			VectorSimilarityFunction.DOT_PRODUCT));
		return doc;
	}

}
