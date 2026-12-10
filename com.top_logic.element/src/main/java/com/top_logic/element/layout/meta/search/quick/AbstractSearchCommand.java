/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta.search.quick;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.base.services.SearchFactory;
import com.top_logic.basic.NamedConstant;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.col.factory.CollectionFactory;
import com.top_logic.element.layout.meta.search.quick.QuickSearchCommand.SearchTypeConfig;
import com.top_logic.element.meta.kbbased.WebFolderAttributeOperations;
import com.top_logic.element.meta.kbbased.WebFolderAttributeOperations.ResponsibilityData;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.knowledge.analyze.SearchResult;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.searching.QueryConfig;
import com.top_logic.knowledge.searching.SearchResultSet;
import com.top_logic.knowledge.searching.SearchService;
import com.top_logic.knowledge.wrap.Document;
import com.top_logic.knowledge.wrap.WebFolder;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.Command;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLType;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.tool.boundsec.commandhandlers.GotoHandler;
import com.top_logic.util.model.ModelService;

/**
 * {@link Command} that searches objects using the {@link SearchService}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public abstract class AbstractSearchCommand implements Command {

	/**
	 * Search result entry constant to indicate that there are more results.
	 */
	public static final Object MORE_RESULTS_REFINE_SEARCH = new NamedConstant("moreResultsRefineSearch");

	/**
	 * Static configuration of some {@link AbstractSearchCommand}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public static class SearchConfig {

		private int _maxResults = 20;

		private int _minSearchStringLength = 3;

		private final Set<TLType> _includeTypes = new HashSet<>();

		private final Set<TLType> _excludeTypes = new HashSet<>();

		private final Map<TLType, LayoutComponent> _gotoTargets = new HashMap<>();

		private final Map<TLClass, List<TLClassPart>> _searchAttributes = new HashMap<>();

		/**
		 * Set of {@link TLType}s which an object must have to be added into the result list. If the
		 * set is empty, all results are added.
		 */
		public Set<TLType> getIncludeTypes() {
			return _includeTypes;
		}

		/**
		 * Set of {@link TLType}s which an object must have to be <b>not</b> added into the result
		 * list. If the set is empty, no search result is rejected explicitly.
		 * 
		 * <p>
		 * Entries in this set override entries in {@link #getIncludeTypes()}.
		 * </p>
		 */
		public Set<TLType> getExcludeTypes() {
			return _excludeTypes;
		}

		/**
		 * Configuration of the targets to go to when some search result is navigated.
		 */
		public Map<TLType, LayoutComponent> getGotoTargets() {
			return _gotoTargets;
		}

		/**
		 * Map of {@link TLClass}es with their configured attributes that should be used for the
		 * search exclusively.
		 * 
		 * <p>
		 * An object of such a class or one of its specializations is only found by the texts of the
		 * configured attributes.
		 * </p>
		 */
		public Map<TLClass, List<TLClassPart>> getSearchAttributes() {
			return (_searchAttributes);
		}

		/**
		 * Setter for {@link #getMaxResults()}.
		 */
		public void setMaxResults(int maxResults) {
			_maxResults = maxResults;
		}

		/**
		 * The maximum results shown in the drop-down dialog box.
		 */
		public int getMaxResults() {
			return _maxResults;
		}

		/**
		 * Setter for {@link #getMinSearchStringLength()}.
		 */
		public void setMinSearchStringLength(int minLength) {
			_minSearchStringLength = minLength;
		}

		/**
		 * The minimum length that the search string must have to execute the search.
		 */
		public int getMinSearchStringLength() {
			return _minSearchStringLength;
		}

		/**
		 * Service method that resolves a sequence of types.
		 */
		public static Set<TLType> resolveTypes(List<String> typeNames) {
			if (typeNames.isEmpty()) {
				return Collections.emptySet();
			}
			TLModel applicationModel = ModelService.getApplicationModel();
			Set<TLType> resolvedTypes = CollectionFactory.set();
			for (String typeName : typeNames) {
				TLType resolvedType = TLModelUtil.findType(applicationModel, typeName);
				if (resolvedType instanceof TLClass) {
					resolvedTypes.addAll(TLModelUtil.getConcreteSpecializations((TLClass) resolvedType));
				} else {
					resolvedTypes.add(resolvedType);
				}
			}
			return resolvedTypes;
		}

		/**
		 * Resolves the attributes of a {@link TLClass} that shall be used for the search.
		 * 
		 * @param searchAttributesConfig
		 *        {@link Map} of search attributes with the qualified name of the {@link TLClass} as
		 *        the key and a {@link SearchConfig} as the value.
		 * @return {@link Map} of search attributes with the {@link TLClass} as the key and a
		 *         {@link List} of attributes as the value.
		 */
		public static Map<TLClass, List<TLClassPart>> resolveAttributes(
				Map<String, SearchTypeConfig> searchAttributesConfig) {
			Map<TLClass, List<TLClassPart>> attributes = new HashMap<>();
			Collection<SearchTypeConfig> typeConfigs = searchAttributesConfig.values();
			for (SearchTypeConfig typeConfig : typeConfigs) {
				{
					TLClass type = (TLClass) TLModelUtil.resolveQualifiedName(typeConfig.getType());
					List<TLClassPart> searchAttributes = new ArrayList<>();
					for (String attribute : typeConfig.getAttributes()) {
						searchAttributes.add((TLClassPart) type.getPartOrFail(attribute));
					}
					attributes.put(type, searchAttributes);
				}
			}
			return attributes;
		}
	}

	/** How long a search may take. */
	private static final long SEARCH_TIMEOUT_MILLIS = 50000;

	/** Supplier delivering the string to search for. */
	private Supplier<String> _searchString;

	private SearchConfig _searchConfig;

	/**
	 * Creates a new {@link AbstractSearchCommand}.
	 */
	public AbstractSearchCommand(Supplier<String> searchString, SearchConfig searchConfig) {
		_searchString = searchString;
		_searchConfig = searchConfig;
	}

	/**
	 * This method returns the static {@link SearchConfig} of this command.
	 */
	public SearchConfig getSearchConfig() {
		return _searchConfig;
	}

	@Override
	public HandlerResult executeCommand(DisplayContext context) {
		String searchText = getSearch();

		if (!StringServices.isEmpty(searchText)) {
			int minLength = getSearchConfig().getMinSearchStringLength();
			if (searchText.length() >= minLength) {
				List<Object> searchResult = search(searchText);

				return displayResult(context, searchResult);
			} else {
				InfoService.showInfo(I18NConstants.SEARCH_STRING_TOO_SHORT__MIN.fill(minLength));
				return HandlerResult.DEFAULT_RESULT;
			}
		}

		return HandlerResult.DEFAULT_RESULT;
	}

	/**
	 * Displays the given search results.
	 * 
	 * @param context
	 *        {@link DisplayContext} used to execute this command.
	 * @param searchResult
	 *        The search result.
	 * @return Return value of {@link #executeCommand(DisplayContext)}.
	 */
	protected abstract HandlerResult displayResult(DisplayContext context, List<Object> searchResult);

	/**
	 * Delivers the string to search for.
	 */
	protected String getSearch() {
		return _searchString.get();
	}

	/**
	 * Searches via the {@link SearchFactory#getSearchService()} for the given text.
	 * 
	 * <p>
	 * A hit on a {@link Document} or a {@link WebFolder} counts for the object holding the folder,
	 * see {@link #resultFor(TLObject)}. Hits that cannot be shown (see {@link #canShow(Object)}) or
	 * that have no search type (see {@link #hasSearchType(TLObject)}) are dropped, and further hits
	 * are fetched until the result holds {@link SearchConfig#getMaxResults()} objects or the search
	 * has no more hits.
	 * </p>
	 * 
	 * @param searchText
	 *        The quick search string.
	 * @return The objects found for the requested string. The last item can be
	 *         {@link #MORE_RESULTS_REFINE_SEARCH} and is used as a hint that there are more
	 *         results.
	 */
	public List<Object> search(String searchText) {
		SearchService service = SearchFactory.getSearchService();
		int maxResults = getSearchConfig().getMaxResults();
		Set<TLObject> read = new HashSet<>();
		Set<Object> found = new LinkedHashSet<>();
		boolean more = false;
		fetch:
		while (true) {
			QueryConfig query = getQueryConfiguration(searchText);
			query.setLimit(maxResults + 1 - found.size());
			query.setExcluded(read);
			SearchResultSet page = service.search(query);
			page.waitForClosed(SEARCH_TIMEOUT_MILLIS);

			boolean progress = false;
			for (SearchResult hit : page.getSearchResults()) {
				TLObject object = findWrapper((KnowledgeItem) hit.getResult());
				if (object == null || !read.add(object)) {
					continue;
				}
				progress = true;
				if (isExcludedType(object)) {
					continue;
				}
				TLObject result = resultFor(object);
				if (found.contains(result) || !hasSearchType(result) || !canShow(result)) {
					continue;
				}
				if (found.size() >= maxResults) {
					more = true;
					break fetch;
				}
				found.add(result);
			}
			if (!progress || !page.isMoreAvailable()) {
				break;
			}
		}

		List<Object> result = new ArrayList<>(found);
		sortResult(result);
		if (more) {
			result.add(MORE_RESULTS_REFINE_SEARCH);
		}
		return result;
	}

	/**
	 * Return the query configuration to be send to the search engines.
	 * 
	 * <p>
	 * The search finds objects of the {@link SearchConfig#getIncludeTypes() included types}, and
	 * documents and folders, which count for the object holding the folder, see
	 * {@link #resultFor(TLObject)}. An object of a type with
	 * {@link SearchConfig#getSearchAttributes() search attributes} is only found by the texts of
	 * these attributes. Every word of the text must occur, the last one may be the beginning of a
	 * word.
	 * </p>
	 * 
	 * @param searchText
	 *        The text the user entered.
	 * @return The requested query configuration.
	 */
	protected QueryConfig getQueryConfiguration(String searchText) {
		QueryConfig query = new QueryConfig();
		query.setText(searchText);
		query.setAllWords(true);
		query.setExactMatch(false);

		Set<TLType> includeTypes = getSearchConfig().getIncludeTypes();
		if (!includeTypes.isEmpty()) {
			Set<TLStructuredType> types = new LinkedHashSet<>();
			for (TLType type : includeTypes) {
				if (type instanceof TLStructuredType structuredType) {
					types.add(structuredType);
				}
			}
			types.add(Document.getDocumentType());
			types.add(WebFolder.getWebFolderType());
			query.setTypes(types);
		}
		query.setAttributes(getSearchConfig().getSearchAttributes());
		return query;
	}

	/**
	 * The object to show for a hit of the search.
	 * 
	 * <p>
	 * A {@link Document} or a {@link WebFolder} is mapped to the object holding the folder in one of
	 * its attributes, see {@link WebFolderAttributeOperations#getResponsibilityData(WebFolder)}: a
	 * document or folder itself is no target of navigation. Every other object is shown itself.
	 * </p>
	 * 
	 * @param hit
	 *        An object found by the search.
	 * @return The object to show for it.
	 */
	protected TLObject resultFor(TLObject hit) {
		WebFolder folder;
		if (hit instanceof Document document) {
			folder = WebFolder.getWebFolder(document);
		} else if (hit instanceof WebFolder hitFolder) {
			folder = hitFolder;
		} else {
			return hit;
		}
		if (folder == null) {
			return hit;
		}
		ResponsibilityData holder = WebFolderAttributeOperations.getResponsibilityData(folder);
		if (holder == null || holder.getResponsibleObject() == null) {
			return hit;
		}
		return holder.getResponsibleObject();
	}

	/**
	 * Whether the given object can be shown as result, i.e. a goto target for it exists.
	 * 
	 * <p>
	 * The search answers only objects the user may read; this decides whether the user can navigate
	 * to the object.
	 * </p>
	 * 
	 * @param result
	 *        An object found by the search, see {@link #resultFor(TLObject)}.
	 */
	protected boolean canShow(Object result) {
		return GotoHandler.canShow(result, gotoTargetForObject(result));
	}

	/**
	 * Fetches the Goto target for the given search result.
	 * 
	 * @param item
	 *        Some search result.
	 * 
	 * @return May be <code>null</code>.
	 */
	protected LayoutComponent gotoTargetForObject(Object item) {
		return TLModelUtil.getBestMatch(item, getSearchConfig().getGotoTargets());
	}

	/**
	 * Sorts the given search result to be displayed on the client.
	 * 
	 * @param rawResult
	 *        All objects matching the {@link #getSearch() search string}.
	 */
	protected abstract void sortResult(List<Object> rawResult);

	/**
	 * Whether the given search result has the correct {@link TLType} to be added to final search
	 * result.
	 */
	protected boolean hasSearchType(TLObject result) {
		if (isExcludedType(result)) {
			return false;
		}
		Set<TLType> includeTypes = getSearchConfig().getIncludeTypes();
		return includeTypes.isEmpty() || includeTypes.contains(result.tType());
	}

	/**
	 * Whether the given object has one of the {@link SearchConfig#getExcludeTypes() excluded
	 * types}.
	 */
	protected boolean isExcludedType(TLObject object) {
		Set<TLType> excludeTypes = getSearchConfig().getExcludeTypes();
		return !excludeTypes.isEmpty() && excludeTypes.contains(object.tType());
	}

	/**
	 * {@link Wrapper} for the given KB result.
	 */
	protected Wrapper findWrapper(KnowledgeItem result) {
		return WrapperFactory.getWrapper(result);
	}

}

