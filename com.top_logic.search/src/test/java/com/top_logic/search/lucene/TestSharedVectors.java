/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.TestCase;

import org.apache.lucene.document.Document;
import org.apache.lucene.document.KnnFloatVectorField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.VectorSimilarityFunction;
import org.apache.lucene.store.FSDirectory;

/**
 * The chunks of one vector share one vector document: it is written with the first chunk of the
 * vector, stays while any chunk of the vector is in the index, and goes with the last one.
 */
public class TestSharedVectors extends TestCase {

	private static final float[] SAME = Vectors.normalized(new float[] { 1, 0, 0, 0 });

	private static final float[] OTHER = Vectors.normalized(new float[] { 0, 1, 0, 0 });

	private static final float[] CHANGED = Vectors.normalized(new float[] { 0, 0, 1, 0 });

	private Path _dir;

	private IndexGeneration _index;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = IndexFixture.tempDir("tl-search-shared");
		_index = IndexGeneration.open(_dir);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_index != null) {
			_index.close();
		}
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/**
	 * Two objects of the same text have one vector; it stays when one of them goes, its text
	 * changes or it is written again, and goes with the last chunk of the text.
	 */
	public void testVectorLivesAsLongAsItsText() throws IOException {
		put("Item:a", "same", SAME);
		put("Item:b", "same", SAME);
		put("Item:c", "other", OTHER);
		commit();
		assertEquals(2, _index.vectorCount());
		assertEquals(Set.of("same", "other"), texts());

		_index.delete("Item:a");
		commit();
		assertEquals(Set.of("same", "other"), texts());
		assertEquals(List.of("Item:b"), nearest(SAME));

		put("Item:c", "same", SAME);
		commit();
		assertEquals("The text of the other object is gone with its only chunk.", Set.of("same"), texts());
		assertEquals(Set.of("Item:b", "Item:c"), Set.copyOf(nearest(SAME)));

		put("Item:b", "changed", CHANGED);
		commit();
		assertEquals(Set.of("same", "changed"), texts());

		_index.delete("Item:c");
		commit();
		assertEquals(Set.of("changed"), texts());
		assertEquals(List.of(), nearest(SAME));
		assertEquals(List.of("Item:b"), nearest(CHANGED));

		_index.deleteAll();
		commit();
		assertEquals(0, _index.vectorCount());
		assertEquals(0, _index.chunkCount());
	}

	/** A text written again in a later commit keeps its one vector. */
	public void testTextOfALaterCommitReusesTheVector() throws IOException {
		put("Item:a", "same", SAME);
		commit();
		put("Item:b", "same", SAME);
		commit();
		put("Item:a", "same", SAME);
		commit();
		assertEquals(1, _index.vectorCount());
		assertEquals(Set.of("Item:a", "Item:b"), Set.copyOf(nearest(SAME)));
	}

	/**
	 * Different texts with the same vector share it; it stays while one of them is in the index.
	 */
	public void testDifferentTextsOfTheSameVectorShareIt() throws IOException {
		put("Item:a", "same", SAME);
		put("Item:b", "other", SAME);
		commit();
		assertEquals(1, _index.vectorCount());
		assertEquals(Set.of("Item:a", "Item:b"), Set.copyOf(nearest(SAME)));

		_index.delete("Item:a");
		commit();
		assertEquals(1, _index.vectorCount());
		assertEquals(List.of("Item:b"), nearest(SAME));

		_index.delete("Item:b");
		commit();
		assertEquals(0, _index.vectorCount());
	}

	/**
	 * An index of the layout before {@link IndexSchema#SCHEMA_VERSION} 3 holds the vector in the
	 * chunk document; a rebuild still finds it by the text, so it needs not embed the text again.
	 */
	public void testVectorOfTheEarlierLayoutIsFoundByText() throws IOException {
		_index.close();
		_index = null;
		IndexWriterConfig config = new IndexWriterConfig(IndexSchema.analyzer());
		config.setCodec(new IndexCodec());
		try (FSDirectory directory = FSDirectory.open(_dir);
				IndexWriter writer = new IndexWriter(directory, config)) {
			Document doc = IndexFixture.chunk("Item:a", "same", SAME).toDocument();
			doc.removeFields(IndexSchema.VECTOR_REF);
			doc.add(new KnnFloatVectorField(IndexSchema.VECTOR, SAME, VectorSimilarityFunction.DOT_PRODUCT));
			writer.addDocument(doc);
			writer.commit();
		}
		_index = IndexGeneration.open(_dir);
		Map<String, float[]> found =
			_index.search(searcher -> IndexGeneration.vectorsOfTexts(searcher, List.of(hash("same"), hash("other"))));
		assertEquals(Set.of(hash("same")), found.keySet());
		assertTrue(Arrays.equals(SAME, found.get(hash("same"))));
	}

	/** A text written and removed before a commit leaves no vector. */
	public void testTextRemovedBeforeTheCommitLeavesNoVector() throws IOException {
		put("Item:a", "same", SAME);
		_index.delete("Item:a");
		put("Item:b", "other", OTHER);
		commit();
		assertEquals(Set.of("other"), texts());
	}

	private void put(String object, String text, float[] vector) throws IOException {
		_index.replace(object, List.of(IndexFixture.chunk(object, text, vector)));
	}

	private void commit() throws IOException {
		_index.commit(Map.of(IndexGeneration.WATERMARK, "1"));
	}

	/** The texts the index holds a vector of. */
	private Set<String> texts() throws IOException {
		Map<String, float[]> vectors = _index.search(searcher -> IndexGeneration.vectorsOfTexts(searcher,
			List.of(hash("same"), hash("other"), hash("changed"))));
		assertEquals("One vector per text.", vectors.size(), _index.vectorCount());
		Set<String> result = new HashSet<>();
		for (String text : List.of("same", "other", "changed")) {
			if (vectors.containsKey(hash(text))) {
				result.add(text);
			}
		}
		return result;
	}

	/** The objects the meaning side finds with the given vector, without the far ones. */
	private List<String> nearest(float[] query) throws IOException {
		return _index.search(searcher -> {
			HybridSearch.Result result = HybridSearch.search(searcher,
				new HybridSearch.Request(null, query, IndexFilter.NONE, 10, 2_000, 4, Rrf.DEFAULT, 0.5f));
			List<String> objects = new ArrayList<>();
			for (HybridSearch.ObjectHit hit : result.hits()) {
				objects.add(hit.object());
			}
			return objects;
		});
	}

	/** The text hash {@link IndexFixture} gives a chunk of the given text. */
	private static String hash(String text) {
		return "hash-" + text.hashCode();
	}

}
