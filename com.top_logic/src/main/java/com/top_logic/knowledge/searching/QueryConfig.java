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

import com.top_logic.base.search.Query;
import com.top_logic.base.search.QueryNode;
import com.top_logic.base.search.nodes.BinaryNode;
import com.top_logic.base.search.nodes.BinaryOper;
import com.top_logic.base.search.nodes.LiteralNode;
import com.top_logic.base.search.nodes.UnaryFilter;
import com.top_logic.basic.StringServices;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;


/** 
 * Container for all information which are of importance for the search process.
 *
 * @author    <a href="mailto:mga@top-logic.com">Michael G&auml;nsler</a>
 */
public class QueryConfig {

    /** The definition of the engines and additional parameters for search. */
    private Precondition cond;

    /** The query to be executed. */
    private Query query;

    /** The filter for post processing. */
    private Filter filter;

	/** special docType: values to search in lucene */
	private String[] luceneKOTypes;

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
     * Return the precondition to be used from the search service and the
     * search engines.
     * 
     * If the given precondition is <code>null</code>, the search service
     * will ask all known search engines for answer to the query, whereas
     * the engines has to ignore the missing preconditions.
     * 
     * @return    The precondition to be used (may be <code>null</code>).
     */
    public Precondition getPrecondition() {
        return (this.cond);
    }

    /**
     * Define the precondition to be used from the search service and the
     * search engines.
     * 
     * If the given precondition is <code>null</code>, the search service
     * will ask all known search engines for answer to the query, whereas
     * the engines has to ignore the missing preconditions.
     * 
     * @param    aPrecondition    The precondition to be used.
     */
    public void setPrecondition(Precondition aPrecondition) {
        this.cond = aPrecondition;
    }

    /**
     * Return the query to be executed in the search engines.
     * 
     * The query is never <code>null</code>, because the search has to 
     * do something.
     * 
     * @return    The query to be executed.
     * @throws    IllegalStateException    If there is no defined query.
     */
    public Query getQuery() throws IllegalStateException {
        if (this.query == null) {
            throw new IllegalStateException("Calling for query before " +
                                            "a query was defined.");
        }

        return (this.query);
    }

	/**
	 * Whether a query to be executed is defined, see {@link #getQuery()}.
	 */
	public boolean hasQuery() {
		return query != null;
	}

    /**
     * Define the query to be executed in the search engines.
     * 
     * The query must be not <code>null</code>, because the execution will
     * depend on the given query. If the given is <code>null</code>, an
     * exception will be thrown.
     * 
     * @param    aQuery    The query to be used for searching.
     * @throws   IllegalArgumentException    If the given query is 
     *                                       <code>null</code>.
     */
    public void setQuery(Query aQuery) throws IllegalArgumentException {
        if (aQuery != null) {
            this.query = aQuery;
        }
        else {
            throw new IllegalArgumentException("Given query is null.");
        }
    }

    /** Interlnale helper mehtof to create a FTSQueryNode */
    static final QueryNode createFTSNode(String aWord) {
        LiteralNode literal  = new LiteralNode(LiteralNode.STRING_LITERAL, (Object) aWord);
        QueryNode   aFTSNode = new UnaryFilter(UnaryFilter.TEXT, literal);
        return aFTSNode;
    }

    /**
     * Define a query searching for a single word.
     * 
     * @param    aWord    The word to search for, must not be null.
     */
    public void setSearchWord(String aWord) throws IllegalArgumentException {
        setQuery(new Query(createFTSNode(aWord), null));
    }

    /**
     * Define a query searching for a several words (using OR).
     * 
     * @param    someWords  The words to search for, must not be null or empty.
     */
    public void setSearchWords(String someWords[]) throws IllegalArgumentException {
        
        int len = someWords.length;
        QueryNode node = createFTSNode(someWords[0]);
        for (int i=1; i < len; i++) {
            QueryNode tmp = createFTSNode(someWords[i]);
            node = new BinaryOper(BinaryNode.OR, node, tmp);
        }
        setQuery(new Query(node, null));
    }

    /**
     * Define a query searching for a several words sperated by spaces, using OR.
     * 
     * @param  someWords  The words to search for, must not be null
     */
    public void setSearchWords(String someWords) throws IllegalArgumentException {
        
        String words[] = StringServices.toArray(someWords, ' ');
        if (words != null)
            setSearchWords(words);
    }

    /**
     * Return the filter to be used after all engines has processed the 
     * search request.
     * 
     * If the returned filter is <code>null</code>, no post processing of the
     * search result will be performed.
     * 
     * @return    The filter to be used (may be <code>null</code>).
     */
    public Filter getFilter() {
        return (this.filter);
    }

    /**
     * Define the filter to be used after all engines has processed the 
     * search request.
     * 
     * If the given filter is <code>null</code>, no post processing of the
     * search result will be performed.
     * 
     * @param    aFilter    The filter to be used.
     */
    public void setFilter(Filter aFilter) {
        this.filter = aFilter;
    }

	/**
	 * Set special types that are used to search the lucene specific "docType:" field
	 */
	public void setKOTypesForLucene(String[] types) {
		this.luceneKOTypes = types;
	}

	/**
	 * Get special types that are used to search the lucene specific "docType:" field
	 */
	public String[] getKOTypesForLucene() {
		return this.luceneKOTypes;
	}

	/**
	 * The text the user searches for, as entered, or <code>null</code> when the search is defined
	 * by {@link #getQuery()}.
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
