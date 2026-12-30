/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.content.IndexedClass;
import com.top_logic.util.Resources;
import com.top_logic.search.embed.Embedder;
import com.top_logic.search.embed.EmbeddingException;
import com.top_logic.search.lucene.AllWords;
import com.top_logic.search.lucene.HybridSearch;
import com.top_logic.search.lucene.IndexFilter;
import com.top_logic.search.lucene.IndexGeneration;
import com.top_logic.search.lucene.QueryText;
import com.top_logic.search.lucene.Rrf;
import com.top_logic.search.lucene.StoredChunk;
import com.top_logic.search.lucene.Vectors;
import com.top_logic.search.sync.IndexStatus;
import com.top_logic.search.sync.IndexSync;
import com.top_logic.util.TLContext;

/**
 * Searches the index for a reader: only what the reader may read, filtered inside the index where
 * it can be and checked object by object where it must be.
 *
 * <h2>The rule</h2>
 *
 * <ol>
 * <li><b>No reader, no search.</b> A call in a system context, or without a user, is refused: the
 * engine allows every read there.</li>
 * <li><b>Filters inside the query.</b> The requested types, attribute values, the attributes whose
 * texts may find an object and the excluded objects filter both the word and the meaning side inside
 * the index.</li>
 * <li><b>All words per object.</b> A request that requires {@link WordMatch#allWords() all words}
 * finds an object only when each word occurs in one of its chunks that passes these filters and
 * whose attribute the reader may read, see {@link AllWords}; the objects are ranked by the words
 * as without the requirement.</li>
 * <li><b>Phrases per object.</b> Each {@link QueryText phrase} of the query must occur, its words
 * one after the other in this order, in one chunk of the object that passes these filters and whose
 * attribute the reader may read. This restricts both the word and the meaning side: meaning finds
 * no object that lacks a phrase.</li>
 * <li><b>Each hit checked.</b> In rank order, each object is resolved under the reader's rights,
 * and the reader must be allowed to read the attribute the chunk's text comes from and every
 * attribute the search filters by. A hit that fails is dropped with its text. The checks stop when
 * the page is full.</li>
 * <li><b>Deeper until the page is full.</b> When the page is not full and the index has more for
 * the query, the search goes on with the next round behind the objects already checked, each round
 * reading up to {@code max-candidates} chunks per side, until the page is full or the index has
 * nothing more for the query. A page is never short while readable hits remain. The answer says
 * whether more is available, never how many hits were dropped. A request without a limit reads
 * round after round until the index has nothing more for the query.</li>
 * </ol>
 *
 * <h2>The order</h2>
 *
 * <p>
 * The first round ranks {@code fusion-depth} objects per side and fuses them; each further round
 * ranks twice as many objects per side as the one before, behind the objects of the rounds before.
 * The rounds and their depths do not depend on the limit of the request: a limit only decides where
 * the reading stops. So the first n hits are the same objects in the same order for every limit of
 * at least n, and without a limit.
 * </p>
 */
public final class IndexSearch {

	/** How many times a page the vector graph is asked for, before the exact re-score. */
	private static final int OVERFETCH = 4;

	/** The most chunks of an object a similarity search starts from. */
	private static final int SIMILAR_CHUNKS = 50;

	/**
	 * How a search turns an identifier into an object the reader may read.
	 */
	@FunctionalInterface
	interface Resolver {

		/**
		 * The object, or <code>null</code> when it does not exist or the reader may not read it.
		 */
		TLObject resolve(String id, SearchSecurity security);
	}

	private final IndexSync _sync;

	private final Embedder _embedder;

	private final KnowledgeBase _kb;

	private final int _fusionDepth;

	private final int _maxCandidates;

	private final float _minSimilarity;

	private final HybridSearch.WordWeights _weights;

	private final Rrf _fusion;

	private Resolver _resolver = this::resolveChecked;

	private volatile int _lastChunksRead;

	/**
	 * Creates an {@link IndexSearch}.
	 *
	 * @param fusionDepth
	 *        How many objects each side ranks in the first round, see
	 *        {@link com.top_logic.search.SearchIndexConfig#getFusionDepth()}.
	 * @param maxCandidates
	 *        How many chunks each side reads at most in one round, see
	 *        {@link com.top_logic.search.SearchIndexConfig#getMaxCandidates()}.
	 * @param weights
	 *        How much a query word counts in the label of an object and of its type, see
	 *        {@link com.top_logic.search.SearchIndexConfig#getLabelBoost()}.
	 */
	public IndexSearch(IndexSync sync, Embedder embedder, KnowledgeBase kb, int fusionDepth, int maxCandidates,
			HybridSearch.WordWeights weights) {
		_sync = sync;
		_embedder = embedder;
		_kb = kb;
		_fusionDepth = Math.max(1, fusionDepth);
		_maxCandidates = Math.max(1, maxCandidates);
		_minSimilarity = embedder == null ? 0 : embedder.minSimilarity();
		_weights = weights;
		_fusion = Rrf.DEFAULT;
	}

	/**
	 * The resolver of production: the object of the identifier, if the reader may read it.
	 */
	TLObject resolveChecked(String id, SearchSecurity security) {
		TLObject object = ObjectIds.resolve(_kb, id);
		return object != null && security.canRead(object) ? object : null;
	}

	/**
	 * Test seam: how identifiers are resolved, e.g. counted.
	 */
	void setResolver(Resolver resolver) {
		_resolver = resolver;
	}

	/**
	 * Test seam: how many chunks the index read for the last page, over all rounds.
	 */
	int lastChunksRead() {
		return _lastChunksRead;
	}

	/**
	 * Searches for the request's words.
	 *
	 * @param request
	 *        What to search.
	 * @param security
	 *        The reader's rights.
	 * @return The page, every object found when the request has no limit.
	 * @throws SearchRefusedException
	 *         When the call runs in a system context or without a user.
	 */
	public Hits search(SearchRequest request, SearchSecurity security) {
		refuseWithoutReader();
		if (request.query() == null || request.query().isBlank()) {
			return empty(request.mode(), "The query has no word to search for.");
		}
		awaitIfAsked(request);
		IndexFilter filter = filter(request);
		if (filter == null) {
			return empty(request.mode(), "Nothing to search: none of the requested types is indexed.");
		}
		// Before the switch lock: an embedding call can take minutes, and a switch waits for every search.
		QueryVector query = embed(request);
		try {
			return _sync.withServing(serving -> {
				if (serving == null) {
					return empty(request.mode(), "The index is being built and cannot be searched yet.");
				}
				SearchMode mode = request.mode();
				String notice = null;
				float[] vector = null;
				if (mode != SearchMode.WORDS) {
					String unavailable = meaningUnavailable(serving);
					if (unavailable == null) {
						vector = query.vector();
						unavailable = query.problem();
					}
					if (unavailable == null && vector == null) {
						// The generation switched to one with vectors after the query was embedded.
						unavailable = "The meaning search is not available now; these hits come from words only.";
					}
					if (unavailable != null) {
						if (mode == SearchMode.MEANING) {
							return empty(mode, unavailable);
						}
						mode = SearchMode.WORDS;
						notice = unavailable;
					}
				}
				Query words = mode == SearchMode.MEANING ? null
					: HybridSearch.words(serving.index().analyzer(), request.query(), request.match().exact(),
						_weights, languages(), filter);
				if (words == null && vector == null) {
					return empty(mode, "The query has no word to search for.");
				}
				IndexFilter found = filter;
				List<Query> required = requiredClauses(serving.index(), request, filter);
				if (!required.isEmpty()) {
					Set<String> covering = covering(serving.index(), required, filter, security);
					if (covering.isEmpty()) {
						return empty(mode, null);
					}
					found = filter.restrictedTo(covering);
				}
				return page(serving.index(), words, vector, found, request.limit(), security, mode, notice);
			});
		} catch (IOException ex) {
			throw new IllegalStateException("The index cannot be read: " + ex.getMessage(), ex);
		}
	}

	/**
	 * The query's vector, or why there is none.
	 */
	private record QueryVector(float[] vector, String problem) {
		// A plain carrier.
	}

	private QueryVector embed(SearchRequest request) {
		if (request.mode() == SearchMode.WORDS || _embedder == null || !_sync.servesVectors()) {
			return new QueryVector(null, null);
		}
		try {
			return new QueryVector(_embedder.embedQuery(request.query()), null);
		} catch (EmbeddingException ex) {
			return new QueryVector(null,
				"The meaning search is not available now (" + ex.getMessage() + "); these hits come from words only.");
		}
	}

	/**
	 * Searches for objects near the given one, in meaning and in their characteristic words.
	 *
	 * <p>
	 * Starts from the texts of the object the reader may read, never from an attribute hidden from
	 * them. The object itself is not a hit.
	 * </p>
	 *
	 * @param object
	 *        The object to start from; the reader must be allowed to read it.
	 * @param request
	 *        Types, filters, mode and limit; its words are ignored.
	 * @param security
	 *        The reader's rights.
	 * @throws SearchRefusedException
	 *         When the call runs in a system context or without a user.
	 * @throws IllegalArgumentException
	 *         When the reader may not read the object.
	 */
	public Hits similar(TLObject object, SearchRequest request, SearchSecurity security) {
		refuseWithoutReader();
		if (object == null || !security.canRead(object)) {
			throw new IllegalArgumentException("No such object.");
		}
		awaitIfAsked(request);
		String id = ObjectIds.idOf(object);
		IndexFilter filter = filter(request);
		if (filter == null) {
			return empty(request.mode(), "Nothing to search: none of the requested types is indexed.");
		}
		IndexFilter others = filter.excluding(Set.of(id));
		try {
			return _sync.withServing(serving -> {
				if (serving == null) {
					return empty(request.mode(), "The index is being built and cannot be searched yet.");
				}
				IndexGeneration index = serving.index();
				return index.search(searcher -> {
					List<StoredChunk> readable = readableChunks(searcher, object, id, security);
					if (readable.isEmpty()) {
						return empty(request.mode(), "The object has no indexed text you may read.");
					}
					SearchMode mode = request.mode();
					String notice = null;
					float[] vector = null;
					if (mode != SearchMode.WORDS) {
						String unavailable = meaningUnavailable(serving);
						if (unavailable == null) {
							vector = meanVector(searcher, readable);
						}
						if (vector == null) {
							if (mode == SearchMode.MEANING) {
								return empty(mode, unavailable == null ? "The object has no vector." : unavailable);
							}
							mode = SearchMode.WORDS;
							notice = unavailable;
						}
					}
					Query words = null;
					if (mode != SearchMode.MEANING) {
						List<String> texts = new ArrayList<>();
						for (StoredChunk chunk : readable) {
							texts.add(chunk.text());
						}
						words = HybridSearch.like(searcher, index.analyzer(), texts);
					}
					if (words == null && vector == null) {
						return empty(mode, "The object's text has nothing to compare with.");
					}
					return page(index, words, vector, others, request.limit(), security, mode, notice);
				});
			});
		} catch (IOException ex) {
			throw new IllegalStateException("The index cannot be read: " + ex.getMessage(), ex);
		}
	}

	/**
	 * The words and phrases an object must hold to be found: every word and every phrase when the
	 * request {@link WordMatch#allWords() requires all words}, otherwise every phrase. Only words and phrases
	 * the search evaluates are required, see
	 * {@link HybridSearch#words(org.apache.lucene.analysis.Analyzer, String, boolean, HybridSearch.WordWeights, HybridSearch.Languages, IndexFilter)}.
	 */
	private List<Query> requiredClauses(IndexGeneration index, SearchRequest request, IndexFilter filter) {
		if (request.match().allWords()) {
			return HybridSearch.wordClauses(index.analyzer(), request.query(), request.match().exact(),
				_weights, languages(), filter);
		}
		return HybridSearch.phraseClauses(index.analyzer(), request.query(), request.match().exact(), _weights,
			languages(), filter);
	}

	/**
	 * The objects that hold each of the given words and phrases in a text part the reader may read,
	 * see {@link WordMatch#allWords()} and {@link QueryText}.
	 *
	 * <p>
	 * A word or phrase counts across all chunks of an object, but only from a chunk that passes the
	 * filter - so with an attribute restriction only from the allowed attributes - and whose
	 * attribute the reader may read. Both the word and the meaning side find only these objects.
	 * </p>
	 *
	 * @param clauses
	 *        One query per word or phrase, see {@link #requiredClauses(IndexGeneration, SearchRequest, IndexFilter)}.
	 */
	private Set<String> covering(IndexGeneration index, List<Query> clauses, IndexFilter filter,
			SearchSecurity security) throws IOException {
		Map<String, List<Set<String>>> candidates =
			index.search(searcher -> AllWords.attributes(searcher, clauses, filter.toQuery()));
		Set<String> result = new HashSet<>();
		for (Map.Entry<String, List<Set<String>>> entry : candidates.entrySet()) {
			TLObject object = _resolver.resolve(entry.getKey(), security);
			if (object == null) {
				continue;
			}
			IndexedClass type = _sync.types().forObject(object);
			if (type != null && everyWordReadable(object, type, entry.getValue(), security)) {
				result.add(entry.getKey());
			}
		}
		return result;
	}

	private static boolean everyWordReadable(TLObject object, IndexedClass type, List<Set<String>> attributesPerWord,
			SearchSecurity security) {
		for (Set<String> attributes : attributesPerWord) {
			if (attributes.stream().noneMatch(attribute -> mayRead(object, type, attribute, security))) {
				return false;
			}
		}
		return true;
	}

	private List<StoredChunk> readableChunks(IndexSearcher searcher, TLObject object, String id, SearchSecurity security)
			throws IOException {
		IndexedClass type = _sync.types().forObject(object);
		List<StoredChunk> result = new ArrayList<>();
		if (type == null) {
			return result;
		}
		for (StoredChunk chunk : IndexGeneration.chunksOf(searcher, id)) {
			if (result.size() >= SIMILAR_CHUNKS) {
				break;
			}
			if (mayRead(object, type, chunk.attribute(), security)) {
				result.add(chunk);
			}
		}
		return result;
	}

	/**
	 * The mean of the vectors of the given chunks, <code>null</code> when none of them has one.
	 */
	private static float[] meanVector(IndexSearcher searcher, List<StoredChunk> chunks) throws IOException {
		Set<String> keys = new HashSet<>();
		for (StoredChunk chunk : chunks) {
			if (chunk.vectorKey() != null) {
				keys.add(chunk.vectorKey());
			}
		}
		Map<String, float[]> byKey = IndexGeneration.vectorsOf(searcher, keys);
		List<float[]> vectors = new ArrayList<>();
		for (StoredChunk chunk : chunks) {
			float[] vector = chunk.vectorKey() == null ? null : byKey.get(chunk.vectorKey());
			if (vector != null) {
				vectors.add(vector);
			}
		}
		return Vectors.mean(vectors);
	}

	private void refuseWithoutReader() {
		if (ThreadContext.isSecurityBypassed() || TLContext.currentUser() == null) {
			throw new SearchRefusedException("This search runs without a user account, in a system context where"
				+ " the application checks no rights. The index is only searched in the name of a user.");
		}
	}

	private void awaitIfAsked(SearchRequest request) {
		if (request.minRevision() > 0) {
			_sync.awaitRevision(request.minRevision(), request.waitMillis());
		}
	}

	private String meaningUnavailable(IndexSync.Serving serving) {
		if (_embedder == null) {
			return "The meaning search is not configured or its model is not installed; these hits come from"
				+ " words only.";
		}
		if (!serving.vectors()) {
			return "The index is being rebuilt for another embedding model; until then it searches words only.";
		}
		return null;
	}

	/**
	 * The filter of the request inside the index, or <code>null</code> when it can find nothing.
	 */
	/**
	 * The languages of the label fields, the one of the current reader first in weight.
	 */
	private static HybridSearch.Languages languages() {
		return new HybridSearch.Languages(Resources.getCurrentLocale().getLanguage(), IndexedClass.languages());
	}

	private IndexFilter filter(SearchRequest request) {
		Set<String> types = new LinkedHashSet<>(request.types());
		if (types.isEmpty()) {
			types.addAll(_sync.types().names());
		}
		if (types.isEmpty()) {
			return null;
		}
		return new IndexFilter(types, request.filters(), request.attributes(), request.excluded());
	}

	/**
	 * The page: searches, checks hit by hit in rank order, and searches on behind the checked
	 * objects while the page is not full and the index has more for the query.
	 *
	 * <p>
	 * Each round excludes the objects of the rounds before, so it finds the objects ranked next on
	 * each side. A round's ranks continue the ranks of the rounds before: the objects found before
	 * on a side are exactly the best ones of this side.
	 * </p>
	 *
	 * @param limit
	 *        How many hits the page holds at most; {@link SearchRequest#NO_LIMIT} for every hit.
	 */
	private Hits page(IndexGeneration index, Query words, float[] vector, IndexFilter filter, int limit,
			SearchSecurity security, SearchMode mode, String notice) throws IOException {
		int size = limit == SearchRequest.NO_LIMIT ? Integer.MAX_VALUE : limit;
		List<Hit> page = new ArrayList<>();
		Set<String> checked = new HashSet<>();
		int wordsBefore = 0;
		int meaningsBefore = 0;
		int chunksRead = 0;
		int depth = Math.min(_maxCandidates, _fusionDepth);
		while (true) {
			IndexFilter round = filter.excluding(checked);
			int roundDepth = depth;
			HybridSearch.Result result = index.search(searcher -> HybridSearch.search(searcher,
				new HybridSearch.Request(words, vector, round, roundDepth, _maxCandidates, OVERFETCH, _fusion,
					_minSimilarity)));
			chunksRead += result.chunksRead();
			int wordsFound = 0;
			int meaningsFound = 0;
			boolean unchecked = false;
			for (HybridSearch.ObjectHit candidate : result.hits()) {
				if (page.size() >= size) {
					unchecked = true;
					break;
				}
				checked.add(candidate.object());
				int wordRank = candidate.wordRank() == 0 ? 0 : wordsBefore + candidate.wordRank();
				int meaningRank = candidate.meaningRank() == 0 ? 0 : meaningsBefore + candidate.meaningRank();
				wordsFound = Math.max(wordsFound, candidate.wordRank());
				meaningsFound = Math.max(meaningsFound, candidate.meaningRank());
				Hit hit = check(candidate, wordRank, meaningRank, filter.keywords().keySet(), security);
				if (hit != null) {
					page.add(hit);
				}
			}
			if (page.size() >= size || result.exhausted() || result.hits().isEmpty()) {
				_lastChunksRead = chunksRead;
				IndexStatus status = _sync.status();
				boolean more = page.size() >= size && (unchecked || !result.exhausted());
				return new Hits(List.copyOf(page), more, mode, status.indexedRevision(), status.pendingRevisions(),
					notice);
			}
			wordsBefore += wordsFound;
			meaningsBefore += meaningsFound;
			depth = (int) Math.min(_maxCandidates, 2L * depth);
		}
	}

	/**
	 * The hit for a candidate, or <code>null</code> when the reader may not see it.
	 *
	 * @param wordRank
	 *        The candidate's rank on the word side over all rounds; 0 when words did not find it.
	 * @param meaningRank
	 *        The candidate's rank on the meaning side over all rounds; 0 when meaning did not find it.
	 * @param filters
	 *        The attributes the search filters by: the reader must be allowed to read them, or the
	 *        filter would tell the value of an attribute the reader may not read.
	 */
	private Hit check(HybridSearch.ObjectHit candidate, int wordRank, int meaningRank, Set<String> filters,
			SearchSecurity security) {
		TLObject object = _resolver.resolve(candidate.object(), security);
		if (object == null) {
			return null;
		}
		IndexedClass type = _sync.types().forObject(object);
		StoredChunk chunk = candidate.chunk();
		if (type == null || !mayRead(object, type, chunk.attribute(), security)) {
			return null;
		}
		for (String filter : filters) {
			TLStructuredTypePart attribute = type.filter(filter);
			if (attribute == null || !security.canRead(object, attribute)) {
				return null;
			}
		}
		return new Hit(object, candidate.object(), MetaLabelProvider.INSTANCE.getLabel(object),
			TLModelUtil.qualifiedName(object.tType()), chunk.attribute(), chunk.text(), chunk.locator(),
			wordRank, meaningRank, candidate.cosine(), _fusion.score(wordRank, meaningRank),
			stale(object, chunk));
	}

	private static boolean mayRead(TLObject object, IndexedClass type, String part, SearchSecurity security) {
		TLStructuredTypePart attribute = type.part(part);
		return attribute != null && security.canRead(object, attribute);
	}

	private boolean stale(TLObject object, StoredChunk chunk) {
		KnowledgeItem item = object.tHandle();
		return item != null && _kb.getHistoryManager().getLastUpdate(item) > chunk.revision();
	}

	private Hits empty(SearchMode mode, String notice) {
		IndexStatus status = _sync.status();
		return new Hits(List.of(), false, mode, status.indexedRevision(), status.pendingRevisions(), notice);
	}

}
