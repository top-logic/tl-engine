/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.lucene.index.FloatVectorValues;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.index.ReaderUtil;
import org.apache.lucene.util.VectorUtil;

/**
 * Vector arithmetic and reading the raw vectors back from the index.
 */
public final class Vectors {

	private Vectors() {
		// Static utility.
	}

	/**
	 * The dot product of two vectors of the same length; their cosine when both are normalized.
	 */
	public static float dot(float[] a, float[] b) {
		return VectorUtil.dotProduct(a, b);
	}

	/**
	 * The given vector scaled to length 1; the vector itself when it already has that length.
	 *
	 * <p>
	 * The index compares vectors by their dot product, which is their cosine only for normalized
	 * vectors.
	 * </p>
	 */
	public static float[] normalized(float[] vector) {
		double sum = 0;
		for (float x : vector) {
			sum += x * x;
		}
		if (Math.abs(sum - 1) < 1e-4 || sum == 0) {
			return vector;
		}
		float norm = (float) Math.sqrt(sum);
		float[] result = new float[vector.length];
		for (int i = 0; i < vector.length; i++) {
			result[i] = vector[i] / norm;
		}
		return result;
	}

	/**
	 * A key of the given vector: equal vectors have the same key, different ones different keys.
	 */
	public static String key(float[] vector) {
		MessageDigest digest;
		try {
			digest = MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 is not available.", ex);
		}
		ByteBuffer bytes = ByteBuffer.allocate(Float.BYTES * vector.length);
		for (float x : vector) {
			bytes.putFloat(x);
		}
		return HexFormat.of().formatHex(digest.digest(bytes.array()), 0, 16);
	}

	/**
	 * The normalized mean of the given vectors, or <code>null</code> for none.
	 */
	public static float[] mean(List<float[]> vectors) {
		if (vectors.isEmpty()) {
			return null;
		}
		float[] sum = new float[vectors.get(0).length];
		for (float[] vector : vectors) {
			for (int i = 0; i < sum.length; i++) {
				sum[i] += vector[i];
			}
		}
		return normalized(sum);
	}

	/**
	 * The raw float vectors of the given documents, by document number; a document without a vector
	 * is missing from the result.
	 *
	 * <p>
	 * The quantized vector format keeps these beside the quantized bytes. Read leaf by leaf in
	 * ascending document order, because the values are an iterator that only moves forward.
	 * </p>
	 *
	 * @param reader
	 *        The reader the document numbers belong to.
	 * @param field
	 *        The vector field.
	 * @param docs
	 *        Top-level document numbers.
	 */
	public static Map<Integer, float[]> read(IndexReader reader, String field, int[] docs) throws IOException {
		int[] sorted = docs.clone();
		Arrays.sort(sorted);
		List<LeafReaderContext> leaves = reader.leaves();
		Map<Integer, float[]> result = new HashMap<>();
		FloatVectorValues values = null;
		int currentLeaf = -1;
		LeafReaderContext leaf = null;
		for (int doc : sorted) {
			int leafIndex = ReaderUtil.subIndex(doc, leaves);
			if (leafIndex != currentLeaf) {
				currentLeaf = leafIndex;
				leaf = leaves.get(leafIndex);
				values = leaf.reader().getFloatVectorValues(field);
			}
			if (values == null) {
				continue;
			}
			int local = doc - leaf.docBase;
			int found = values.docID() >= local ? values.docID() : values.advance(local);
			if (found == local) {
				result.put(doc, values.vectorValue().clone());
			}
		}
		return result;
	}

}
