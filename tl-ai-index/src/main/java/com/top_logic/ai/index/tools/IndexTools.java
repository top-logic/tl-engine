/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.index.tools;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.representation.AgentRepresentation;
import com.top_logic.ai.core.representation.AgentRepresentations;
import com.top_logic.ai.core.representation.AgentRepresentations.Level;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.model.TidResolver;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.query.Hit;
import com.top_logic.search.query.Hits;
import com.top_logic.search.query.SearchMode;
import com.top_logic.search.query.SearchRefusedException;
import com.top_logic.search.query.SearchRequest;

/**
 * The agent tools of the index: {@code index.search} and {@code index.similar}.
 *
 * <p>
 * Both read under the run's rights - the same {@link ModelSecurity} every other read tool uses - and
 * put every hit on the run's reading list, so the answer may cite it. Their answers are business
 * data and are marked as such.
 * </p>
 *
 * <p>
 * A hit whose type has an {@link AgentRepresentation} with a brief description carries this
 * description next to its identity.
 * </p>
 */
public class IndexTools {

	/**
	 * How many objects a tool answers when the model gives no limit; each hit costs the run the
	 * context of its passage.
	 */
	public static final int DEFAULT_LIMIT = 10;

	/** How many objects a tool answers at most, whatever limit the model gives. */
	public static final int MAX_LIMIT = 50;

	/** How the tools describe their limit parameter to the model. */
	private static final String LIMIT_DESCRIPTION =
		"How many objects to answer, default " + DEFAULT_LIMIT + ", at most " + MAX_LIMIT;

	private final Supplier<SearchIndex> _index;

	private final boolean _ofService;

	/**
	 * The tools of the application's {@link SearchIndexService}.
	 */
	public IndexTools() {
		_index = () -> SearchIndexService.getInstance().index();
		_ofService = true;
	}

	/**
	 * The tools of the given index.
	 */
	public IndexTools(Supplier<SearchIndex> index) {
		_index = index;
		_ofService = false;
	}

	/**
	 * How the tools describe their filter parameter to the model.
	 */
	private static final String FILTERS_DESCRIPTION = "Filters as \"name=value\" by an attribute with an"
		+ " enumeration, reference or truth value: the name of the enumeration value, the id of the referenced"
		+ " object or true/false, e.g. [\"kind=RISK\"]; several values of one name are alternatives";

	/**
	 * Searches the index.
	 */
	@ToolMethod(description = "Search the application's objects by words and by meaning in one query. It finds an"
		+ " object by what its text is about, also when the text uses other words or another language: a German"
		+ " question finds an English text. Answers the best objects you may read, best first, each with its"
		+ " identity (pass its " + ReadFilter.TID + " to other tools), a brief description where its type has one, the passage that matched and where that passage is (the page of a document). Use it to find objects by"
		+ " their content; use a query on attributes for exact conditions.",
		mode = ToolMode.READ, group = ToolGroups.DATA_READ, unavailable = "unavailable")
	public String search(
			@P("What to look for, in your own words or the user's; any language") String query,
			@P(value = "Qualified type names to search, e.g. [\"my:Statement\"]; omit for every indexed type",
				required = false) List<String> types,
			@P(value = FILTERS_DESCRIPTION, required = false) List<String> filters,
			@P(value = "\"hybrid\" (default) for words and meaning, \"words\" for exact terms and codes, \"meaning\""
				+ " for paraphrases", required = false) String mode,
			@P(value = LIMIT_DESCRIPTION, required = false) Integer limit,
			ToolExecutionContext context) {
		if (query == null || query.isBlank()) {
			return "error: Give the words to search for in 'query'.";
		}
		SearchMode searchMode = mode(mode);
		if (searchMode == null) {
			return "error: Unknown mode '" + mode + "'. Use hybrid, words or meaning.";
		}
		SearchRequest request = request(query, types, filters, searchMode, limit);
		if (request == null) {
			return "error: A filter must be written as name=value, e.g. kind=RISK.";
		}
		try {
			ReadFilter reader = ReadFilter.of(context);
			Hits hits = IndexReadingList.register(_index.get().search(request, new RunSearchSecurity(reader.security())));
			return render("Search for '" + query.strip() + "'", hits, reader);
		} catch (SearchRefusedException ex) {
			return "error: " + ex.getMessage();
		}
	}

	/**
	 * Finds objects near a given one.
	 */
	@ToolMethod(description = "Find the objects whose content is closest to a given object's - in meaning and in"
		+ " their characteristic words - without a query: duplicates, related statements, the documents about"
		+ " the same thing. Answers the objects you may read, best first, each with its identity and the passage that"
		+ " matched. The given object itself is not in the answer.",
		mode = ToolMode.READ, group = ToolGroups.DATA_READ, unavailable = "unavailable")
	public String similar(
			@P("The id of the object to start from, e.g. \"GenericObject:4711\"") String id,
			@P(value = "Qualified type names to search, e.g. [\"my:Statement\"]; omit for every indexed type",
				required = false) List<String> types,
			@P(value = FILTERS_DESCRIPTION, required = false) List<String> filters,
			@P(value = LIMIT_DESCRIPTION, required = false) Integer limit,
			ToolExecutionContext context) {
		ReadFilter reader = ReadFilter.of(context);
		ModelSecurity security = reader.security();
		TLObject object;
		try {
			object = TidResolver.resolve(id, security);
		} catch (IllegalArgumentException ex) {
			return "error: " + ex.getMessage();
		}
		SearchRequest request = request(null, types, filters, SearchMode.HYBRID, limit);
		if (request == null) {
			return "error: A filter must be written as name=value, e.g. kind=RISK.";
		}
		try {
			Hits hits =
				IndexReadingList.register(_index.get().similar(object, request, new RunSearchSecurity(security)));
			return render("Objects similar to " + ReadFilter.identityJson(object), hits, reader);
		} catch (SearchRefusedException ex) {
			return "error: " + ex.getMessage();
		}
	}

	/**
	 * Why the tools can do nothing in this run, or <code>null</code>.
	 */
	public String unavailable(ToolExecutionContext context) {
		if (_ofService && !SearchIndexService.Module.INSTANCE.isActive()) {
			return "This application has no search index.";
		}
		return null;
	}

	private static SearchMode mode(String mode) {
		if (mode == null || mode.isBlank()) {
			return SearchMode.HYBRID;
		}
		try {
			return SearchMode.valueOf(mode.strip().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}

	private static SearchRequest request(String query, List<String> types, List<String> filters,
			SearchMode mode, Integer limit) {
		Map<String, Set<String>> keywords = new HashMap<>();
		if (filters != null) {
			for (String filter : filters) {
				int equals = filter.indexOf('=');
				if (equals <= 0) {
					return null;
				}
				keywords.computeIfAbsent(filter.substring(0, equals).strip(), x -> new LinkedHashSet<>())
					.add(filter.substring(equals + 1).strip());
			}
		}
		return new SearchRequest(query, types == null ? Set.of() : Set.copyOf(types), keywords, mode,
			limit(limit), 0, 0);
	}

	/**
	 * The number of objects a tool answers for the limit the model gave.
	 */
	static int limit(Integer limit) {
		if (limit == null || limit.intValue() <= 0) {
			return DEFAULT_LIMIT;
		}
		return Math.min(limit.intValue(), MAX_LIMIT);
	}

	/**
	 * The answer: one entry per hit with its identity ({@link ReadFilter#identityJson(TLObject)}), where
	 * the passage is, its brief {@link AgentRepresentation} if it has one, and the passage itself, then
	 * what the search could not see.
	 */
	static String render(String title, Hits hits, ReadFilter reader) {
		StringBuilder out = new StringBuilder();
		out.append(title).append(": ");
		if (hits.hits().isEmpty()) {
			out.append("nothing found that you may read.");
		} else {
			out.append(hits.hits().size()).append(hits.hits().size() == 1 ? " object" : " objects")
				.append(", best first (").append(describe(hits.mode())).append(").");
		}
		int number = 0;
		for (Hit hit : hits.hits()) {
			out.append("\n\n").append(++number).append(". ").append(ReadFilter.identityJson(hit.object()))
				.append(", text '").append(hit.part()).append('\'');
			if (hit.locator().page() > 0) {
				out.append(", page ").append(hit.locator().page());
			}
			out.append(", characters ").append(hit.locator().start()).append('-').append(hit.locator().end());
			if (hit.stale()) {
				out.append(" (changed since it was indexed; the new state is on its way)");
			}
			String brief = AgentRepresentations.represent(reader, hit.object(), Level.BRIEF);
			if (brief != null) {
				out.append("\nBrief: ").append(brief);
			}
			out.append('\n').append(hit.text().strip());
		}
		if (hits.moreAvailable()) {
			out.append("\n\nMore objects match: narrow the search or ask for a larger limit.");
		}
		if (hits.pendingRevisions() > 0) {
			out.append("\n\nThe index does not hold the newest ").append(hits.pendingRevisions())
				.append(hits.pendingRevisions() == 1 ? " commit" : " commits")
				.append(" yet; an object changed seconds ago may be missing or out of date.");
		}
		if (hits.notice() != null) {
			out.append("\n\n").append(hits.notice());
		}
		return out.toString();
	}

	private static String describe(SearchMode mode) {
		return switch (mode) {
			case HYBRID -> "by words and meaning";
			case WORDS -> "by words";
			case MEANING -> "by meaning";
		};
	}

}
