/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.knowledge.analyze.AnalyzeService;
import com.top_logic.knowledge.analyze.DefaultAnalyzeService;
import com.top_logic.knowledge.analyze.KnowledgeObjectResult;
import com.top_logic.knowledge.analyze.KnowledgeObjectResultImpl;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.query.Hit;
import com.top_logic.search.query.Hits;
import com.top_logic.search.query.SearchRequest;
import com.top_logic.search.query.SearchSecurity;
import com.top_logic.util.TLContext;

/**
 * {@link AnalyzeService} whose similar objects come from the index of the
 * {@link SearchIndexService}.
 *
 * <p>
 * The objects similar to an object are objects of its type or of one of its specializations, close
 * to it in meaning and in their characteristic words, that the current user may read; at most
 * {@link #SIMILAR_LIMIT} of them, best first.
 * </p>
 *
 * @see com.top_logic.search.SearchIndex#similar(TLObject, SearchRequest, SearchSecurity)
 */
public class IndexAnalyzeService extends DefaultAnalyzeService<DefaultAnalyzeService.Config<?>> {

	/** How many similar objects are answered at most. */
	public static final int SIMILAR_LIMIT = 10;

	/**
	 * Creates an {@link IndexAnalyzeService} from configuration.
	 */
	@CalledByReflection
	public IndexAnalyzeService(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public boolean serviceAvailable() {
		return SearchIndexService.Module.INSTANCE.isActive();
	}

	@Override
	public Collection<? extends KnowledgeObject> findSimilar(KnowledgeObject document) {
		List<KnowledgeObject> result = new ArrayList<>();
		for (Hit hit : similar(document).hits()) {
			if (hit.object().tHandle() instanceof KnowledgeObject item) {
				result.add(item);
			}
		}
		return result;
	}

	/**
	 * The similar objects; the relevance of each is its score relative to the best one's.
	 */
	@Override
	public Collection<? extends KnowledgeObjectResult> findSimilarRanked(KnowledgeItem document) {
		Hits hits = similar(document);
		double best = hits.hits().isEmpty() ? 0 : hits.hits().get(0).score();
		List<KnowledgeObjectResult> result = new ArrayList<>();
		for (Hit hit : hits.hits()) {
			if (hit.object().tHandle() instanceof KnowledgeObject item) {
				result.add(new KnowledgeObjectResultImpl(item, best > 0 ? Math.min(1, hit.score() / best) : 0));
			}
		}
		return result;
	}

	private Hits similar(KnowledgeItem item) {
		TLObject object = item.getWrapper();
		SearchRequest request = SearchRequest.of(null).withTypes(Set.of(TLModelUtil.qualifiedName(object.tType())))
			.withLimit(SIMILAR_LIMIT);
		return SearchIndexService.getInstance().index().similar(object, request,
			SearchSecurity.forAccount(TLContext.currentUser()));
	}

}
