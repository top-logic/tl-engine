/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;


import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;


/** 
 * Container for all information which are of importance for the search process.
 *
 * @author    <a href="mailto:mga@top-logic.com">Michael G&auml;nsler</a>
 */
public class QueryConfig {

	/** Value of {@link #getLimit()} that asks for every object the text matches. */
	public static final int UNLIMITED = Integer.MAX_VALUE;

	private String _text;

	private final Set<TLStructuredType> _types = new LinkedHashSet<>();

	private final Map<TLStructuredType, Set<TLStructuredTypePart>> _attributes = new LinkedHashMap<>();

	private final Set<TLObject> _excluded = new LinkedHashSet<>();

	private int _limit = UNLIMITED;

	private boolean _allWords;

	private boolean _exactMatch;

    /**
     * Constructor for {@link QueryConfig}.
     */
    public QueryConfig() {
        super();
    }

	/**
	 * The text the user searches for, as entered.
	 */
	public String getText() {
		return _text;
	}

	/**
	 * Sets {@link #getText()}.
	 */
	public void setText(String text) {
		_text = text;
	}

	/**
	 * Whether every word of the {@link #getText() text} must occur in a result; otherwise one of
	 * them suffices.
	 */
	public boolean isAllWords() {
		return _allWords;
	}

	/**
	 * Sets {@link #isAllWords()}.
	 */
	public void setAllWords(boolean allWords) {
		_allWords = allWords;
	}

	/**
	 * Whether the words of the {@link #getText() text} match only whole words; otherwise the last
	 * word also matches as the beginning of a longer word.
	 */
	public boolean isExactMatch() {
		return _exactMatch;
	}

	/**
	 * Sets {@link #isExactMatch()}.
	 */
	public void setExactMatch(boolean exactMatch) {
		_exactMatch = exactMatch;
	}

	/**
	 * The types of which a result object must have one, or a specialization of one; empty for any
	 * type.
	 */
	public Set<TLStructuredType> getTypes() {
		return Collections.unmodifiableSet(_types);
	}

	/**
	 * Sets {@link #getTypes()}.
	 */
	public void setTypes(Collection<? extends TLStructuredType> types) {
		_types.clear();
		_types.addAll(types);
	}

	/**
	 * Per type the attributes whose texts find an object of this type or one of its
	 * specializations.
	 * 
	 * <p>
	 * The texts of the other attributes of such an object do not find it. An object of a type not
	 * given here is found by the texts of all its attributes.
	 * </p>
	 */
	public Map<TLStructuredType, Set<TLStructuredTypePart>> getAttributes() {
		return Collections.unmodifiableMap(_attributes);
	}

	/**
	 * Sets {@link #getAttributes()}.
	 */
	public void setAttributes(Map<? extends TLStructuredType, ? extends Collection<? extends TLStructuredTypePart>> attributes) {
		_attributes.clear();
		for (Map.Entry<? extends TLStructuredType, ? extends Collection<? extends TLStructuredTypePart>> entry : attributes
			.entrySet()) {
			_attributes.put(entry.getKey(), new LinkedHashSet<>(entry.getValue()));
		}
	}

	/**
	 * Objects that are no results, e.g. the results of the pages read before.
	 */
	public Set<TLObject> getExcluded() {
		return Collections.unmodifiableSet(_excluded);
	}

	/**
	 * Sets {@link #getExcluded()}.
	 */
	public void setExcluded(Collection<? extends TLObject> excluded) {
		_excluded.clear();
		_excluded.addAll(excluded);
	}

	/**
	 * How many objects the result holds at most, the best ones; {@link #UNLIMITED} for every object
	 * the text matches.
	 * 
	 * <p>
	 * Whether a limited result left out further objects is answered by
	 * {@link SearchResultSet#isMoreAvailable()}.
	 * </p>
	 */
	public int getLimit() {
		return _limit;
	}

	/**
	 * Sets {@link #getLimit()}.
	 */
	public void setLimit(int limit) {
		_limit = limit;
	}
}
