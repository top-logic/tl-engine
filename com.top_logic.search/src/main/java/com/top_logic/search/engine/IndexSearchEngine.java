/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.engine;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.base.services.SearchFactory;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.searching.AbstractSearchEngine;
import com.top_logic.knowledge.searching.QueryConfig;
import com.top_logic.knowledge.searching.SearchAttribute;
import com.top_logic.knowledge.searching.SearchEngine;
import com.top_logic.knowledge.searching.SearchResult;
import com.top_logic.knowledge.searching.SearchResultSetSPI;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.query.Hit;
import com.top_logic.search.query.Hits;
import com.top_logic.search.query.SearchMode;
import com.top_logic.search.query.SearchRequest;
import com.top_logic.search.query.WordMatch;
import com.top_logic.search.query.SearchSecurity;
import com.top_logic.util.TLContext;

/**
 * {@link SearchEngine} of the {@link SearchFactory} that searches the index of the
 * {@link SearchIndexService}.
 *
 * <p>
 * The engine searches the {@link QueryConfig#getText() text the user entered} under the rights of
 * the current user, restricted to the {@link QueryConfig#getTypes() types} and the
 * {@link QueryConfig#getAttributes() attributes} of the query and without its
 * {@link QueryConfig#getExcluded() excluded objects}:
 * </p>
 *
 * <ul>
 * <li>A search with a {@link QueryConfig#getLimit() limit} answers the best objects, found by
 * words and meaning, and tells whether more are available.</li>
 * <li>A search without limit ({@link QueryConfig#UNLIMITED}) answers every object the words of
 * the text find. It searches by words only: every object is near to a text in meaning.</li>
 * </ul>
 *
 * <p>
 * A query may require all words of the text and may require whole words, without matching the
 * last word as the beginning of a word. A query that requires all words is searched by words only.
 * </p>
 *
 * <p>
 * A query without text, defined by a {@link QueryConfig#getQuery() query expression} only, is left
 * to the other engines.
 * </p>
 *
 * @see QueryConfig#isAllWords()
 * @see QueryConfig#isExactMatch()
 * @see WordMatch
 * @see SearchRequest#match()
 */
public class IndexSearchEngine extends AbstractSearchEngine<IndexSearchEngine.Config<?>> {

	/**
	 * Configuration of the {@link IndexSearchEngine}.
	 */
	public interface Config<I extends IndexSearchEngine> extends AbstractSearchEngine.Config<I> {
		// No properties of its own.
	}

	/**
	 * Creates an {@link IndexSearchEngine} from configuration.
	 */
	@CalledByReflection
	public IndexSearchEngine(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public boolean engineAvailable() {
		return SearchIndexService.Module.INSTANCE.isActive();
	}

	@Override
	public List<SearchAttribute> getSearchAttributes() {
		return Collections.emptyList();
	}

	@Override
	public void search(QueryConfig config, SearchResultSetSPI result) {
		try {
			String text = config.getText();
			if (text == null || text.isBlank() || !engineAvailable()) {
				return;
			}
			SearchIndex index = SearchIndexService.getInstance().index();
			SearchSecurity security = SearchSecurity.forAccount(TLContext.currentUser());
			SearchRequest request = request(config);
			if (config.getLimit() == QueryConfig.UNLIMITED) {
				searchAll(index, request.withMode(SearchMode.WORDS).withLimit(SearchRequest.MAX_LIMIT), security,
					result);
			} else {
				Hits hits = index.search(request.withLimit(config.getLimit()), security);
				add(result, hits);
				result.setMoreAvailable(hits.moreAvailable());
			}
		} finally {
			result.finished(this);
		}
	}

	/**
	 * Reads page after page, each without the objects of the pages before, until the index has no
	 * more for the request.
	 */
	private void searchAll(SearchIndex index, SearchRequest request, SearchSecurity security,
			SearchResultSetSPI result) {
		Set<String> read = new LinkedHashSet<>(request.excluded());
		while (true) {
			Hits hits = index.search(request.excluding(read), security);
			add(result, hits);
			boolean progress = false;
			for (Hit hit : hits.hits()) {
				progress |= read.add(hit.id());
			}
			if (!progress || !hits.moreAvailable()) {
				return;
			}
		}
	}

	private void add(SearchResultSetSPI result, Hits hits) {
		for (Hit hit : hits.hits()) {
			if (hit.object().tHandle() instanceof KnowledgeObject item) {
				result.addSearchResult(new SearchResult(item, this));
			}
		}
	}

	/**
	 * The request of the index for the given query.
	 */
	static SearchRequest request(QueryConfig config) {
		Set<String> types = new LinkedHashSet<>();
		for (TLStructuredType type : config.getTypes()) {
			types.add(TLModelUtil.qualifiedName(type));
		}
		Map<String, Set<String>> attributes = new LinkedHashMap<>();
		for (Map.Entry<TLStructuredType, Set<TLStructuredTypePart>> entry : config.getAttributes().entrySet()) {
			attributes.put(TLModelUtil.qualifiedName(entry.getKey()), names(entry.getValue()));
		}
		Set<String> excluded = new LinkedHashSet<>();
		for (TLObject object : config.getExcluded()) {
			excluded.add(ObjectIds.idOf(object));
		}
		return SearchRequest.of(config.getText())
			.withMatch(new WordMatch(config.isAllWords(), config.isExactMatch()))
			.withTypes(types)
			.withAttributes(attributes)
			.excluding(excluded);
	}

	private static Set<String> names(Collection<? extends TLStructuredTypePart> parts) {
		Set<String> result = new LinkedHashSet<>();
		for (TLStructuredTypePart part : parts) {
			result.add(part.getName());
		}
		return result;
	}

}
