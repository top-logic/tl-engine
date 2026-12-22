/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

import junit.framework.TestCase;

/**
 * Many chunks have the same vector, of the same text or of different ones. The meaning side of an
 * index of this kind still finds the chunk nearest to the query first, although that chunk is a
 * single one among thousands of copies that are almost as near.
 *
 * <p>
 * An HNSW graph that held each copy does not reliably lead to the nearest chunk: the neighbour lists
 * of the copies hold mostly each other. The graph therefore holds each distinct vector once.
 * </p>
 */
public class TestNearestAmongDuplicates extends TestCase {

	private static final int DIMENSIONS = 64;

	/** Copies of one vector, nearly as near to the query as the nearest chunk. */
	private static final int COPIES = 3_000;

	/** Chunks of unrelated vectors. */
	private static final int OTHERS = 500;

	private static final int DEPTH = 30;

	private static final String NEAREST = "Item:nearest";

	/** The text of every other copy; the rest have texts of their own, with the same vector. */
	private static final String COPY_TEXT = "copy";

	private Path _dir;

	private IndexGeneration _index;

	private float[] _query;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = IndexFixture.tempDir("tl-search-duplicates");
		Random random = new Random(11);
		float[] copy = Vectors.normalized(IndexFixture.gauss(random, DIMENSIONS, 1));
		_query = IndexFixture.plus(copy, IndexFixture.gauss(random, DIMENSIONS, 0.1));
		float[] nearest = IndexFixture.plus(_query, IndexFixture.gauss(random, DIMENSIONS, 0.05));
		_index = IndexGeneration.open(_dir);
		int number = 0;
		for (int i = 0; i < COPIES; i++) {
			add("Item:copy" + i, i % 2 == 0 ? COPY_TEXT : COPY_TEXT + " " + i, copy);
			if (i == COPIES / 2) {
				add(NEAREST, "nearest", nearest);
			}
		}
		for (int i = 0; i < OTHERS; i++) {
			add("Item:other" + i, "other " + i, Vectors.normalized(IndexFixture.gauss(random, DIMENSIONS, 1)));
		}
		_index.commit(Map.of(IndexGeneration.WATERMARK, "1"));
	}

	private void add(String object, String text, float[] vector) throws IOException {
		_index.replace(object, List.of(IndexFixture.chunk(object, text, vector)));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_index != null) {
			_index.close();
		}
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/** The copies have one vector. */
	public void testCopiesShareOneVector() throws IOException {
		assertEquals(COPIES + 1 + OTHERS, _index.chunkCount());
		assertEquals(2 + OTHERS, _index.vectorCount());
	}

	/**
	 * The nearest chunk is the first the meaning side finds, the copies follow, as many as the depth
	 * allows.
	 */
	public void testNearestIsFound() throws IOException {
		List<String> found = meaning(IndexFilter.NONE);
		assertEquals(NEAREST, found.get(0));
		assertEquals(DEPTH, found.size());
		assertTrue(found.get(1), found.get(1).startsWith("Item:copy"));
	}

	/** Excluding copies lets the meaning side find the next ones. */
	public void testExcludedCopiesAreSkipped() throws IOException {
		List<String> first = meaning(IndexFilter.NONE);
		List<String> next = meaning(IndexFilter.NONE.excluding(new HashSet<>(first)));
		assertEquals(DEPTH, next.size());
		for (String object : next) {
			assertFalse(object, first.contains(object));
			assertTrue(object, object.startsWith("Item:copy"));
		}
	}

	private List<String> meaning(IndexFilter filter) throws IOException {
		return _index.search(searcher -> {
			HybridSearch.Result result = HybridSearch.search(searcher,
				new HybridSearch.Request(null, _query, filter, DEPTH, 2_000, 4, Rrf.DEFAULT, 0f));
			List<String> objects = new ArrayList<>();
			for (HybridSearch.ObjectHit hit : result.hits()) {
				objects.add(hit.object());
			}
			return objects;
		});
	}

}
