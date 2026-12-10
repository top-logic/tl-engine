package com.top_logic.ai.core.tools.model.messages;

/**
 * Model search response.
 */
public class SearchResponse extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.core.tools.model.messages.SearchResponse} instance.
	 */
	public static com.top_logic.ai.core.tools.model.messages.SearchResponse create() {
		return new com.top_logic.ai.core.tools.model.messages.SearchResponse();
	}

	/** Identifier for the {@link com.top_logic.ai.core.tools.model.messages.SearchResponse} type in JSON format. */
	public static final String SEARCH_RESPONSE__TYPE = "SearchResponse";

	/** @see #getResultCount() */
	public static final String RESULT_COUNT__PROP = "resultCount";

	/** @see #getTotalCount() */
	public static final String TOTAL_COUNT__PROP = "totalCount";

	/** @see #isAllWordsMatched() */
	public static final String ALL_WORDS_MATCHED__PROP = "allWordsMatched";

	/** @see #getUnmatchedWords() */
	public static final String UNMATCHED_WORDS__PROP = "unmatchedWords";

	/** @see #getResults() */
	public static final String RESULTS__PROP = "results";

	/** @see #getError() */
	public static final String ERROR__PROP = "error";

	private int _resultCount = 0;

	private int _totalCount = 0;

	private boolean _allWordsMatched = false;

	private final java.util.List<String> _unmatchedWords = new java.util.ArrayList<>();

	private final java.util.List<com.top_logic.ai.core.tools.model.messages.SearchResult> _results = new java.util.ArrayList<>();

	private String _error = "";

	/**
	 * Creates a {@link SearchResponse} instance.
	 *
	 * @see com.top_logic.ai.core.tools.model.messages.SearchResponse#create()
	 */
	protected SearchResponse() {
		super();
	}

	/**
	 * Number of results.
	 */
	public final int getResultCount() {
		return _resultCount;
	}

	/**
	 * @see #getResultCount()
	 */
	public com.top_logic.ai.core.tools.model.messages.SearchResponse setResultCount(int value) {
		internalSetResultCount(value);
		return this;
	}

	/** Internal setter for {@link #getResultCount()} without chain call utility. */
	protected final void internalSetResultCount(int value) {
		_resultCount = value;
	}

	/**
	 * Number of elements that qualify as results. Is greater than {@link #getResultCount()} if more
	 * elements matched than {@link #getResults()} holds.
	 */
	public final int getTotalCount() {
		return _totalCount;
	}

	/**
	 * @see #getTotalCount()
	 */
	public com.top_logic.ai.core.tools.model.messages.SearchResponse setTotalCount(int value) {
		internalSetTotalCount(value);
		return this;
	}

	/** Internal setter for {@link #getTotalCount()} without chain call utility. */
	protected final void internalSetTotalCount(int value) {
		_totalCount = value;
	}

	/**
	 * Whether all words of the query count for each of the {@link #getResults()}. If no element
	 * matches all words, the results are the elements that match at least one word, ordered by the
	 * number of their {@link SearchResult#getMatchedWords()}.
	 */
	public final boolean isAllWordsMatched() {
		return _allWordsMatched;
	}

	/**
	 * @see #isAllWordsMatched()
	 */
	public com.top_logic.ai.core.tools.model.messages.SearchResponse setAllWordsMatched(boolean value) {
		internalSetAllWordsMatched(value);
		return this;
	}

	/** Internal setter for {@link #isAllWordsMatched()} without chain call utility. */
	protected final void internalSetAllWordsMatched(boolean value) {
		_allWordsMatched = value;
	}

	/**
	 * The words of the query that match no element.
	 */
	public final java.util.List<String> getUnmatchedWords() {
		return _unmatchedWords;
	}

	/**
	 * @see #getUnmatchedWords()
	 */
	public com.top_logic.ai.core.tools.model.messages.SearchResponse setUnmatchedWords(java.util.List<? extends String> value) {
		internalSetUnmatchedWords(value);
		return this;
	}

	/** Internal setter for {@link #getUnmatchedWords()} without chain call utility. */
	protected final void internalSetUnmatchedWords(java.util.List<? extends String> value) {
		_unmatchedWords.clear();
		_unmatchedWords.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getUnmatchedWords()} list.
	 */
	public com.top_logic.ai.core.tools.model.messages.SearchResponse addUnmatchedWord(String value) {
		internalAddUnmatchedWord(value);
		return this;
	}

	/** Implementation of {@link #addUnmatchedWord(String)} without chain call utility. */
	protected final void internalAddUnmatchedWord(String value) {
		_unmatchedWords.add(value);
	}

	/**
	 * Removes a value from the {@link #getUnmatchedWords()} list.
	 */
	public final void removeUnmatchedWord(String value) {
		_unmatchedWords.remove(value);
	}

	/**
	 * List of search results.
	 */
	public final java.util.List<com.top_logic.ai.core.tools.model.messages.SearchResult> getResults() {
		return _results;
	}

	/**
	 * @see #getResults()
	 */
	public com.top_logic.ai.core.tools.model.messages.SearchResponse setResults(java.util.List<? extends com.top_logic.ai.core.tools.model.messages.SearchResult> value) {
		internalSetResults(value);
		return this;
	}

	/** Internal setter for {@link #getResults()} without chain call utility. */
	protected final void internalSetResults(java.util.List<? extends com.top_logic.ai.core.tools.model.messages.SearchResult> value) {
		if (value == null) throw new IllegalArgumentException("Property 'results' cannot be null.");
		_results.clear();
		_results.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getResults()} list.
	 */
	public com.top_logic.ai.core.tools.model.messages.SearchResponse addResult(com.top_logic.ai.core.tools.model.messages.SearchResult value) {
		internalAddResult(value);
		return this;
	}

	/** Implementation of {@link #addResult(com.top_logic.ai.core.tools.model.messages.SearchResult)} without chain call utility. */
	protected final void internalAddResult(com.top_logic.ai.core.tools.model.messages.SearchResult value) {
		_results.add(value);
	}

	/**
	 * Removes a value from the {@link #getResults()} list.
	 */
	public final void removeResult(com.top_logic.ai.core.tools.model.messages.SearchResult value) {
		_results.remove(value);
	}

	/**
	 * Error message, empty if the search ran. A search that found nothing is not an error, so this
	 * is the only thing that says the search failed.
	 */
	public final String getError() {
		return _error;
	}

	/**
	 * @see #getError()
	 */
	public com.top_logic.ai.core.tools.model.messages.SearchResponse setError(String value) {
		internalSetError(value);
		return this;
	}

	/** Internal setter for {@link #getError()} without chain call utility. */
	protected final void internalSetError(String value) {
		_error = value;
	}

	@Override
	public String jsonType() {
		return SEARCH_RESPONSE__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			RESULT_COUNT__PROP, 
			TOTAL_COUNT__PROP, 
			ALL_WORDS_MATCHED__PROP, 
			UNMATCHED_WORDS__PROP, 
			RESULTS__PROP, 
			ERROR__PROP);
		PROPERTIES = java.util.Collections.unmodifiableList(local);
	}

	static final java.util.Set<String> TRANSIENT_PROPERTIES;
	static {
		java.util.HashSet<String> tmp = new java.util.HashSet<>();
		tmp.addAll(java.util.Arrays.asList(
				));
		TRANSIENT_PROPERTIES = java.util.Collections.unmodifiableSet(tmp);
	}

	@Override
	public java.util.List<String> properties() {
		return PROPERTIES;
	}

	@Override
	public java.util.Set<String> transientProperties() {
		return TRANSIENT_PROPERTIES;
	}

	@Override
	public Object get(String field) {
		switch (field) {
			case RESULT_COUNT__PROP: return getResultCount();
			case TOTAL_COUNT__PROP: return getTotalCount();
			case ALL_WORDS_MATCHED__PROP: return isAllWordsMatched();
			case UNMATCHED_WORDS__PROP: return getUnmatchedWords();
			case RESULTS__PROP: return getResults();
			case ERROR__PROP: return getError();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case RESULT_COUNT__PROP: internalSetResultCount((int) value); break;
			case TOTAL_COUNT__PROP: internalSetTotalCount((int) value); break;
			case ALL_WORDS_MATCHED__PROP: internalSetAllWordsMatched((boolean) value); break;
			case UNMATCHED_WORDS__PROP: internalSetUnmatchedWords(de.haumacher.msgbuf.util.Conversions.asList(String.class, value)); break;
			case RESULTS__PROP: internalSetResults(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.core.tools.model.messages.SearchResult.class, value)); break;
			case ERROR__PROP: internalSetError((String) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.core.tools.model.messages.SearchResponse readSearchResponse(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.core.tools.model.messages.SearchResponse result = new com.top_logic.ai.core.tools.model.messages.SearchResponse();
		result.readContent(in);
		return result;
	}

	@Override
	public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		writeContent(out);
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(out);
		out.name(RESULT_COUNT__PROP);
		out.value(getResultCount());
		out.name(TOTAL_COUNT__PROP);
		out.value(getTotalCount());
		out.name(ALL_WORDS_MATCHED__PROP);
		out.value(isAllWordsMatched());
		out.name(UNMATCHED_WORDS__PROP);
		out.beginArray();
		for (String x : getUnmatchedWords()) {
			out.value(x);
		}
		out.endArray();
		out.name(RESULTS__PROP);
		out.beginArray();
		for (com.top_logic.ai.core.tools.model.messages.SearchResult x : getResults()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(ERROR__PROP);
		out.value(getError());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case RESULT_COUNT__PROP: setResultCount(in.nextInt()); break;
			case TOTAL_COUNT__PROP: setTotalCount(in.nextInt()); break;
			case ALL_WORDS_MATCHED__PROP: setAllWordsMatched(in.nextBoolean()); break;
			case UNMATCHED_WORDS__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setUnmatchedWords(newValue);
			}
			break;
			case RESULTS__PROP: {
				java.util.List<com.top_logic.ai.core.tools.model.messages.SearchResult> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.core.tools.model.messages.SearchResult.readSearchResult(in));
				}
				in.endArray();
				setResults(newValue);
			}
			break;
			case ERROR__PROP: setError(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			default: super.readField(in, field);
		}
	}

}
