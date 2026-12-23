/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.query;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.top_logic.base.services.SearchFactory;
import com.top_logic.basic.Logger;
import com.top_logic.dob.ex.NoSuchAttributeException;
import com.top_logic.element.meta.AttributeException;
import com.top_logic.element.meta.kbbased.WebFolderAttributeOperations;
import com.top_logic.knowledge.analyze.SearchResult;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.searching.QueryConfig;
import com.top_logic.knowledge.searching.SearchResultSet;
import com.top_logic.knowledge.wrap.Document;
import com.top_logic.knowledge.wrap.WebFolder;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.model.TLObject;

/**
 * Filter for full text search.
 *
 * <p>
 * Passes the objects whose texts contain the words of the {@link #getPattern() pattern}, all of
 * them or one of them ({@link #getMode()}), as whole words or the last one also as a beginning
 * ({@link #getExactMatch()}), as the
 * {@link SearchFactory#getSearchService() search service} finds them for the current user.
 * </p>
 *
 * <p>
 * A hit on a {@link Document} or a {@link WebFolder} counts for the object holding the folder, see
 * {@link WebFolderAttributeOperations#searchResultFor(TLObject)}, as in the quick search. With all
 * words, every word must occur in the same indexed object: the texts of the object itself, or one
 * of the documents of its folders.
 * </p>
 *
 * @author    <a href="mailto:fma@top-logic.com">Franka Musz</a>
 */
public class FulltextFilter extends BasicCollectionFilter {

	/** key for value Map to store pattern. */
	public static final String KEY_PATTERN = "pattern";

	/** Key for value Map to store {@link #getMode()}. */
	public static final String KEY_MODE = "mode";

	/** Key for value Map to store {@link #getExactMatch()}. */
	public static final String KEY_EXACT_MATCH = "exactMatch";

	/** Value of {@link #getMode()}: all words must occur. */
	public static final boolean MODE_AND = true;

	/** Value of {@link #getExactMatch()}: no word matches as the beginning of a longer word. */
	public static final boolean EXACT_MATCH = true;

	/**
	 * Small sort order, since a full text filter should be quite selective.
	 */
	protected static final Integer SORT_ORDER = Integer.valueOf(9);

	/** How long a search may take. */
	private static final long SEARCH_TIMEOUT_MILLIS = 50000;

	/** The text to search for. */
	private String _pattern;

	/** See {@link #getMode()}. */
	private boolean _mode;

	/** See {@link #getExactMatch()}. */
	private boolean _exactMatch;

	/**
	 * Creates a {@link FulltextFilter} for the given text.
	 *
	 * @param pattern
	 *        The text the user searches for.
	 * @param mode
	 *        See {@link #getMode()}.
	 * @param exactMatch
	 *        See {@link #getExactMatch()}.
	 * @param doNegate
	 *        The negation flag.
	 * @param isRelevant
	 *        The relevant flag.
	 */
	public FulltextFilter(String pattern, boolean mode, boolean exactMatch, boolean doNegate, boolean isRelevant) {
		super(doNegate, isRelevant);

		_pattern = pattern;
		_mode = mode;
		_exactMatch = exactMatch;
	}

	/**
	 * CTor that gets all values from a Map.
	 *
	 * @param aValueMap
	 *        the Map with all values. Must not be <code>null</code>.
	 *
	 * @throws IllegalArgumentException
	 *         if the map is <code>null</code> or some of its values do not match the filter's
	 *         constraints.
	 */
	public FulltextFilter(Map aValueMap) throws IllegalArgumentException {
		super(aValueMap);
	}

	@Override
	public Collection filter(Collection aList) throws NoSuchAttributeException, AttributeException {
		if (!this.isRelevant()) {
			return aList;
		}

		Set<TLObject> found = getSearchObjectsForDocuments(getDocumentResult());
		if (this.getNegate()) {
			aList.removeAll(found);
		} else {
			aList.retainAll(found);
		}

		return aList;
	}

	/**
	 * Get the objects found objects belong to.
	 *
	 * @param aDocs
	 *        the objects found by the search engine
	 * @return the objects found objects belong to.
	 */
	protected Set<TLObject> getSearchObjectsForDocuments(Collection<? extends SearchResult> aDocs) {
		Set<TLObject> theObjects = new HashSet<>(aDocs.size());
		for (SearchResult theRes : aDocs) {
			TLObject theDoc = WrapperFactory.getWrapper((KnowledgeItem) theRes.getResult());
			TLObject theObject = this.getSearchObjectFor(theDoc);
			if (theObject != null) {
				theObjects.add(theObject);
			}
		}
		return theObjects;
	}

	/**
	 * The object a hit of the search counts for.
	 *
	 * @param aDoc
	 *        The object found by the search engine.
	 * @return The object the hit counts for, see
	 *         {@link WebFolderAttributeOperations#searchResultFor(TLObject)}.
	 */
	protected TLObject getSearchObjectFor(TLObject aDoc) {
		return WebFolderAttributeOperations.searchResultFor(aDoc);
	}

	@Override
	public Integer getSortOrder() {
		return SORT_ORDER;
	}

	/**
	 * The objects the search service finds for the pattern, every one of them; none without a
	 * search service.
	 */
	private Collection<? extends SearchResult> getDocumentResult() {
		if (!SearchFactory.Module.INSTANCE.isActive()) {
			Logger.info("No search service, the full-text filter finds nothing.", FulltextFilter.class);
			return Collections.emptyList();
		}
		QueryConfig query = new QueryConfig();
		query.setText(_pattern);
		query.setAllWords(_mode);
		query.setExactMatch(_exactMatch);
		query.setLimit(QueryConfig.UNLIMITED);

		SearchResultSet result = SearchFactory.getSearchService().search(query);
		if (!result.waitForClosed(SEARCH_TIMEOUT_MILLIS)) {
			Logger.warn("Full-text search for '" + _pattern + "' did not finish in time.", FulltextFilter.class);
		}
		return result.getSearchResults();
	}

	/**
	 * Add pattern, mode and exact match.
	 *
	 * @see com.top_logic.element.meta.query.CollectionFilter#getValueMap()
	 */
	@Override
	public Map<String, Object> getValueMap() {
		Map<String, Object> theMap = super.getValueMap();

		theMap.put(KEY_PATTERN, _pattern);
		theMap.put(KEY_MODE, Boolean.valueOf(_mode));
		theMap.put(KEY_EXACT_MATCH, Boolean.valueOf(_exactMatch));
		return theMap;
	}

	/**
	 * Get and set pattern, mode and exact match.
	 *
	 * @see com.top_logic.element.meta.query.CollectionFilter#setUpFromValueMap(java.util.Map)
	 */
	@Override
	public void setUpFromValueMap(Map aValueMap) throws IllegalArgumentException {
		super.setUpFromValueMap(aValueMap);

		Object thePattern = aValueMap.get(KEY_PATTERN);
		if (!(thePattern instanceof String)) { // No null value allowed!!
			throw new IllegalArgumentException("Value for key " + KEY_PATTERN + " must be a String!");
		}
		_pattern = (String) thePattern;
		_mode = flag(aValueMap, KEY_MODE);
		_exactMatch = flag(aValueMap, KEY_EXACT_MATCH);
	}

	private static boolean flag(Map<?, ?> valueMap, String key) {
		Object value = valueMap.get(key);
		if (!(value instanceof Boolean)) {
			throw new IllegalArgumentException("Value for key " + key + " must be a Boolean!");
		}
		return ((Boolean) value).booleanValue();
	}

	/**
	 * Get the current search pattern
	 *
	 * @return the current search pattern
	 */
	public String getPattern() {
		return _pattern;
	}

	/**
	 * Whether all words of the {@link #getPattern() pattern} must occur; otherwise one of them
	 * suffices.
	 */
	public boolean getMode() {
		return _mode;
	}

	/**
	 * Whether the words of the {@link #getPattern() pattern} only match whole words; otherwise the
	 * last word also matches as the beginning of a longer word.
	 */
	public boolean getExactMatch() {
		return _exactMatch;
	}

}
