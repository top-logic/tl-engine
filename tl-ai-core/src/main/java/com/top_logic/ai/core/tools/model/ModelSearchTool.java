/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.resources.TLTypePartResourceProvider;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.model.visit.LabelVisitor;
import com.top_logic.ai.core.tools.model.messages.SearchResponse;
import com.top_logic.ai.core.tools.model.messages.SearchResult;
import com.top_logic.ai.core.tools.util.DataClassSerializer;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * Tool for searching across the TopLogic application model.
 * <p>
 * This tool provides text search across modules, types (classes, enumerations, datatypes), and
 * properties/references. The query is split into words at whitespace and at punctuation that
 * cannot occur in a model name. Each word is scored against the technical name, the qualified
 * name, and the labels and descriptions in all supported languages of the application. A word that matches name or label of a type also counts
 * for the attributes defined in that type.
 * </p>
 * <p>
 * If there are elements for which all words count, only these are results. Otherwise every element
 * that matches at least one word is a result, ordered by the number of words that count for it. The
 * top 10 results are returned with contextual information.
 * </p>
 */
public class ModelSearchTool {

	/**
	 * Configuration for {@link ModelSearchTool}.
	 */
	public interface Config extends PolymorphicConfiguration<ModelSearchTool> {
		// no additional properties
	}

	/**
	 * Creates a new {@link ModelSearchTool}.
	 */
	public ModelSearchTool() {
		// stateless tool
	}

	/**
	 * Creates a new {@link ModelSearchTool} from configuration.
	 */
	@SuppressWarnings("unused")
	@CalledByReflection
	public ModelSearchTool(InstantiationContext context, Config config) {
		// no-op for stateless tools
	}

	/**
	 * The characters that separate the words of a query, as content of a regular expression
	 * character class: whitespace and punctuation that cannot occur in a model name.
	 *
	 * <p>
	 * The characters <code>. : # _ -</code> are not separators: they occur in names and qualified
	 * names (<code>module:Type#part</code>), so a qualified name stays one word.
	 * </p>
	 */
	public static final String WORD_SEPARATORS = "\\s,;!?\"'`()\\[\\]{}<>/\\\\|\u201E\u201C\u201D\u201A\u2018\u2019\u00AB\u00BB";

	private static final Pattern WORD_SEPARATOR_PATTERN = Pattern.compile("[" + WORD_SEPARATORS + "]+");

	/** Maximum number of results to return. */
	private static final int MAX_RESULTS = 10;

	// Score values for different match types
	private static final int SCORE_EXACT_NAME = 1000;

	private static final int SCORE_NAME_PREFIX = 500;

	private static final int SCORE_NAME_CONTAINS = 250;

	private static final int SCORE_QUALIFIED_NAME = 200;

	private static final int SCORE_LABEL = 100;

	private static final int SCORE_DESCRIPTION = 50;

	/**
	 * Searches for model elements by the words of a query.
	 *
	 * <p>
	 * Searches across modules, types, and properties/references. Returns the top 10 matches, sorted
	 * by the number of words that count for them and then by relevance score. Per word, exact name
	 * matches score highest, followed by prefix matches, contains matches, qualified name matches,
	 * label matches, and description matches.
	 * </p>
	 *
	 * @param query
	 *        Search query, one or more words (case-insensitive).
	 * @param moduleFilter
	 *        Optional list of module names to limit search to. Null or empty = search all modules.
	 * @param kindFilter
	 *        Optional list of kinds to search (module, class, enumeration, datatype, property,
	 *        reference). Null or empty = search all kinds.
	 * @return JSON object with search results and relevance scores.
	 */
	@ToolMethod(description = "Search for model elements by the words of a query. A word matches a module, type or attribute"
		+ " if it occurs in its name, qualified name, label or description; labels and descriptions are checked in all"
		+ " languages of the application. A word matching the name or label of a type also counts for the attributes"
		+ " defined in that type, so 'Project members' finds the attribute members of the type Project. If elements"
		+ " match all words, only these are returned (allWordsMatched true), so a further word narrows the search."
		+ " Otherwise every element matching at least one word is returned, ordered by the number of matched words"
		+ " (useful for synonyms). Returns the top 10 matches; each names its matchedWords, unmatchedWords lists the"
		+ " words that matched nothing, totalCount the number of all candidates.", mode = ToolMode.READ, group = ToolGroups.DATA_READ)
	public String searchModel(
			@P("Search query: one or more words, case-insensitive, in any language of the application. Words are separated"
				+ " by whitespace and by , ; ! ? quotes, brackets, / and |. The characters . : # _ - stay inside a word, so"
				+ " a qualified name such as module:Type#attribute is one word.") String query,
			@P("Optional: Limit to specific modules") List<String> moduleFilter,
			@P("Optional: Limit to specific kinds (module, class, enumeration, datatype, property, reference)") List<String> kindFilter) {

		try {
			// System interaction returns data class
			SearchResponse response = doSearchModel(query, moduleFilter, kindFilter);

			// Serialize to JSON using DataClassSerializer with tracking
			Map<String, Object> args = new HashMap<>();
			args.put("query", query);
			args.put("moduleFilter", moduleFilter);
			args.put("kindFilter", kindFilter);
			return DataClassSerializer.toJson(response, ModelSearchTool.class, "searchModel()", args);

		} catch (Exception ex) {
			Logger.error("searchModel() error: " + ex.getMessage(), ex, ModelSearchTool.class);

			// A non-empty error is what says the search did not run.
			SearchResponse errorResponse = SearchResponse.create();
			errorResponse.setError("Search failed: " + ex.getMessage());

			Map<String, Object> args = new HashMap<>();
			args.put("query", query);
			args.put("moduleFilter", moduleFilter);
			args.put("kindFilter", kindFilter);
			return DataClassSerializer.toJson(errorResponse, ModelSearchTool.class, "searchModel()", args);
		}
	}

	private SearchResponse doSearchModel(String query, List<String> moduleFilter, List<String> kindFilter) {
		// Validate parameters
		List<String> words = query == null ? List.of() : words(query);
		if (words.isEmpty()) {
			throw new IllegalArgumentException("Search query is required");
		}

		return performSearch(words, moduleFilter, kindFilter);
	}

	/**
	 * The distinct words of the given query, lower case, in the order of the query.
	 */
	private static List<String> words(String query) {
		Set<String> words = new LinkedHashSet<>();
		for (String word : WORD_SEPARATOR_PATTERN.split(query)) {
			if (!word.isEmpty()) {
				words.add(word.toLowerCase(Locale.ROOT));
			}
		}
		return new ArrayList<>(words);
	}

	/**
	 * Performs the actual search across the model.
	 *
	 * @param words
	 *        The words of the search query.
	 * @param moduleFilter
	 *        Optional list of module names to search within.
	 * @param kindFilter
	 *        Optional list of element kinds to include.
	 * @return The response with the results of the applicable stage, sorted by relevance, limited to
	 *         the top 10.
	 */
	private static SearchResponse performSearch(
			List<String> words,
			List<String> moduleFilter,
			List<String> kindFilter) {

		TLModel model = ModelService.getApplicationModel();
		Search search = new Search(words, kindFilter);

		// Get modules to search (filtered if specified)
		List<TLModule> modules = model.getModules().stream()
			.filter(m -> moduleFilter == null || moduleFilter.isEmpty() || moduleFilter.contains(m.getName()))
			.collect(Collectors.toList());

		for (TLModule module : modules) {
			search.searchModule(module);
		}

		List<SearchResult> candidates = search.results();

		Set<String> matched = new HashSet<>();
		for (SearchResult candidate : candidates) {
			matched.addAll(candidate.getMatchedWords());
		}

		List<SearchResult> allWords = candidates.stream()
			.filter(r -> r.getMatchedWords().size() == words.size())
			.collect(Collectors.toList());
		boolean allWordsMatched = !allWords.isEmpty();
		List<SearchResult> stage = allWordsMatched ? allWords : candidates;

		stage.sort(Comparator
			.comparingInt((SearchResult r) -> r.getMatchedWords().size()).reversed()
			.thenComparing(Comparator.comparingInt(SearchResult::getScore).reversed())
			.thenComparingInt(r -> getKindRank(r.getKind()))
			.thenComparing(SearchResult::getName));

		SearchResponse response = SearchResponse.create();
		response.setAllWordsMatched(allWordsMatched);
		response.setTotalCount(stage.size());
		for (String word : words) {
			if (!matched.contains(word)) {
				response.addUnmatchedWord(word);
			}
		}
		List<SearchResult> top = stage.subList(0, Math.min(MAX_RESULTS, stage.size()));
		response.setResultCount(top.size());
		for (SearchResult result : top) {
			response.addResult(result);
		}
		return response;
	}

	/**
	 * The texts of a model element a word is searched in.
	 *
	 * @param name
	 *        The technical name.
	 * @param qualifiedName
	 *        The qualified name, <code>null</code> if the element has none.
	 * @param isPart
	 *        Whether the element is a part. A word is checked against the qualified name of a part
	 *        only if it contains the {@link TLModelUtil#QUALIFIED_NAME_PART_SEPARATOR}: the qualified
	 *        name of a part starts with that of its type, and a word matching only the type or the
	 *        module is no match of the part.
	 * @param labels
	 *        The labels in all supported languages.
	 * @param descriptions
	 *        The descriptions in all supported languages.
	 */
	private record Texts(String name, String qualifiedName, boolean isPart, List<String> labels,
			List<String> descriptions) {
		// Pure data.
	}

	/**
	 * State of one search: the words, the languages, and the candidates found so far.
	 */
	private static final class Search {

		private final List<String> _words;

		private final List<String> _kindFilter;

		/** The resources of the session's language, for the texts shown in a result. */
		private final Resources _display;

		/** The resources of all languages a label or description is searched in. */
		private final List<Resources> _allResources;

		private final List<SearchResult> _results = new ArrayList<>();

		Search(List<String> words, List<String> kindFilter) {
			_words = words;
			_kindFilter = kindFilter;
			_display = Resources.getInstance();
			_allResources = new ArrayList<>();
			_allResources.add(_display);
			for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
				if (!locale.equals(_display.getLocale())) {
					_allResources.add(Resources.getInstance(locale));
				}
			}
		}

		List<SearchResult> results() {
			return _results;
		}

		/**
		 * Searches within a specific module.
		 */
		void searchModule(TLModule module) {
			// Search module itself
			if (shouldSearchKind("module", _kindFilter)) {
				SearchResult moduleResult = checkModuleMatch(module);
				if (moduleResult != null) {
					_results.add(moduleResult);
				}
			}

			// Search types in module
			for (TLType type : module.getTypes()) {
				// Skip associations (internal implementation details)
				if (type.getModelKind() == ModelKind.ASSOCIATION) {
					continue;
				}

				searchType(module, type);
			}
		}

		/**
		 * Searches within a specific type.
		 */
		private void searchType(TLModule module, TLType type) {
			String kind = getTypeKind(type);
			if (shouldSearchKind(kind, _kindFilter)) {
				SearchResult typeResult = checkTypeMatch(module, type);
				if (typeResult != null) {
					_results.add(typeResult);
				}
			}

			// Search parts if structured type
			if (type instanceof TLStructuredType) {
				TLStructuredType structuredType = (TLStructuredType) type;

				// The words matching name or label of the type, which count for its parts.
				Texts typeTexts = new Texts(type.getName(), null, false,
					texts(TLModelNamingConvention.getTypeLabelKey(type)), List.of());
				Map<String, Integer> typeWords = scores(typeTexts);

				for (TLStructuredTypePart part : structuredType.getLocalParts()) {
					if (shouldSearchKind(getPartKind(part), _kindFilter)) {
						SearchResult partResult = checkPartMatch(module, structuredType, part, typeWords);
						if (partResult != null) {
							_results.add(partResult);
						}
					}
				}
			}
		}

		/**
		 * Checks if a module matches the search query.
		 */
		private SearchResult checkModuleMatch(TLModule module) {
			ResKey labelKey = LabelVisitor.getModuleResourceKey(module);
			Texts texts = new Texts(module.getName(), null, false, texts(labelKey), texts(labelKey.tooltip()));
			Map<String, Integer> scores = scores(texts);
			if (scores.isEmpty()) {
				return null;
			}

			String label = _display.getString(labelKey, null);
			String description = _display.getString(labelKey.tooltip(), null);

			// Build context
			long typeCount = module.getTypes().stream()
				.filter(type -> type.getModelKind() != ModelKind.ASSOCIATION)
				.count();

			// Build result data class
			SearchResult result = SearchResult.create();
			result.setKind("module");
			result.setName(module.getName());
			setMatch(result, texts, scores, Map.of());
			result.putContext("typeCount", String.valueOf(typeCount));
			result.setLabel(label != null && !label.isEmpty() ? label : module.getName());
			if (description != null && !description.isEmpty()) {
				result.setDescription(description);
			}

			return result;
		}

		/**
		 * Checks if a type matches the search query.
		 */
		private SearchResult checkTypeMatch(TLModule module, TLType type) {
			String qualifiedName = TLModelUtil.qualifiedName(type);
			ResKey labelKey = TLModelNamingConvention.getTypeLabelKey(type);
			Texts texts = new Texts(type.getName(), qualifiedName, false, texts(labelKey), texts(labelKey.tooltip()));
			Map<String, Integer> scores = scores(texts);
			if (scores.isEmpty()) {
				return null;
			}

			String label = _display.getString(labelKey, null);
			String description = _display.getString(labelKey.tooltip(), null);

			// Build result data class
			SearchResult result = SearchResult.create();
			result.setKind(getTypeKind(type));
			result.setName(type.getName());
			result.setQualifiedName(qualifiedName);
			setMatch(result, texts, scores, Map.of());

			// Add context
			result.putContext("module", module.getName());
			String moduleLabel = _display.getString(LabelVisitor.getModuleResourceKey(module), null);
			if (moduleLabel != null && !moduleLabel.isEmpty()) {
				result.putContext("moduleLabel", moduleLabel);
			}

			// Add classifier count for enumerations, part count for other structured types
			if (type instanceof TLEnumeration) {
				result.putContext("classifierCount", String.valueOf(((TLEnumeration) type).getClassifiers().size()));
			} else if (type instanceof TLStructuredType) {
				result.putContext("partCount", String.valueOf(((TLStructuredType) type).getLocalParts().size()));
			}

			// Add inheritance info for classes
			if (type instanceof TLClass) {
				TLClass tlClass = (TLClass) type;
				if (!tlClass.getGeneralizations().isEmpty()) {
					List<String> generalizations = tlClass.getGeneralizations().stream()
						.map(TLModelUtil::qualifiedName)
						.collect(Collectors.toList());
					result.putContext("generalizations", generalizations.toString());
				}
			}

			result.setLabel(label != null && !label.isEmpty() ? label : type.getName());
			if (description != null && !description.isEmpty()) {
				result.setDescription(description);
			}

			return result;
		}

		/**
		 * Checks if a part (property/reference) matches the search query.
		 *
		 * @param typeWords
		 *        The scores of the words matching name or label of the owner type. They count for
		 *        the part only if the part matches a word itself.
		 */
		private SearchResult checkPartMatch(
				TLModule module,
				TLStructuredType ownerType,
				TLStructuredTypePart part,
				Map<String, Integer> typeWords) {

			String qualifiedName = TLModelUtil.qualifiedName(part);
			ResKey labelKey = TLTypePartResourceProvider.labelKey(part);
			Texts texts = new Texts(part.getName(), qualifiedName, true, texts(labelKey), texts(labelKey.tooltip()));
			Map<String, Integer> scores = scores(texts);
			if (scores.isEmpty()) {
				return null;
			}

			String label = _display.getString(labelKey, null);
			String description = _display.getString(labelKey.tooltip(), null);

			// Build result data class
			SearchResult result = SearchResult.create();
			result.setKind(getPartKind(part));
			result.setName(part.getName());
			result.setQualifiedName(qualifiedName);
			setMatch(result, texts, scores, typeWords);

			// Add context
			result.putContext("module", module.getName());
			result.putContext("type", ownerType.getName());
			result.putContext("typeQualifiedName", TLModelUtil.qualifiedName(ownerType));

			String ownerTypeLabel = _display.getString(TLModelNamingConvention.getTypeLabelKey(ownerType), null);
			if (ownerTypeLabel != null && !ownerTypeLabel.isEmpty()) {
				result.putContext("typeLabel", ownerTypeLabel);
			}

			// Add part type
			if (part.getType() != null) {
				result.putContext("partType", TLModelUtil.qualifiedName(part.getType()));
			}

			// Add multiplicity info
			result.putContext("mandatory", String.valueOf(part.isMandatory()));
			result.putContext("multiple", String.valueOf(part.isMultiple()));
			if (part.isMultiple()) {
				result.putContext("ordered", String.valueOf(part.isOrdered()));
				result.putContext("bag", String.valueOf(part.isBag()));
			}

			// Add structural properties
			result.putContext("abstract", String.valueOf(part.isAbstract()));
			result.putContext("derived", String.valueOf(part.isDerived()));
			result.putContext("override", String.valueOf(part.isOverride()));

			result.setLabel(label != null && !label.isEmpty() ? label : part.getName());
			if (description != null && !description.isEmpty()) {
				result.setDescription(description);
			}

			return result;
		}

		/**
		 * The distinct non-empty texts of the given key in all supported languages.
		 */
		private List<String> texts(ResKey key) {
			Set<String> texts = new LinkedHashSet<>();
			for (Resources resources : _allResources) {
				String text = resources.getString(key, null);
				if (text != null && !text.isEmpty()) {
					texts.add(text);
				}
			}
			return new ArrayList<>(texts);
		}

		/**
		 * The scores of the words that match the given texts, in the order of the query.
		 */
		private Map<String, Integer> scores(Texts texts) {
			Map<String, Integer> scores = new LinkedHashMap<>();
			for (String word : _words) {
				int score = calculateScore(word, texts);
				if (score > 0) {
					scores.put(word, score);
				}
			}
			return scores;
		}

		/**
		 * Fills score, matched field and matched words of the given result.
		 *
		 * @param ownScores
		 *        The scores of the words matching the element itself, not empty.
		 * @param additionalScores
		 *        The scores of the words that count for the element through another element (the
		 *        owner type of a part). A word matching the element itself is scored by that match.
		 */
		private void setMatch(SearchResult result, Texts texts, Map<String, Integer> ownScores,
				Map<String, Integer> additionalScores) {
			String bestWord = null;
			int bestScore = 0;
			int sum = 0;
			for (String word : _words) {
				Integer own = ownScores.get(word);
				if (own != null) {
					if (own > bestScore) {
						bestScore = own;
						bestWord = word;
					}
					sum += own;
					result.addMatchedWord(word);
				} else {
					Integer additional = additionalScores.get(word);
					if (additional != null) {
						sum += additional;
						result.addMatchedWord(word);
					}
				}
			}
			result.setScore(sum);
			result.setMatchedField(determineMatchedField(bestWord, texts));
		}
	}

	/**
	 * Calculates the relevance score of a word for a potential match.
	 *
	 * @param word
	 *        A word of the query in lower case.
	 * @return The score (0 if no match).
	 */
	private static int calculateScore(String word, Texts texts) {
		String lowerName = texts.name().toLowerCase(Locale.ROOT);

		// Exact name match
		if (lowerName.equals(word)) {
			return SCORE_EXACT_NAME;
		}

		// Name starts with query
		if (lowerName.startsWith(word)) {
			return SCORE_NAME_PREFIX;
		}

		// Name contains query
		if (lowerName.contains(word)) {
			return SCORE_NAME_CONTAINS;
		}

		// Qualified name match (for types and parts)
		if (matchesQualifiedName(word, texts)) {
			return SCORE_QUALIFIED_NAME;
		}

		// Label match
		if (containsIgnoreCase(texts.labels(), word)) {
			return SCORE_LABEL;
		}

		// Description match
		if (containsIgnoreCase(texts.descriptions(), word)) {
			return SCORE_DESCRIPTION;
		}

		return 0; // No match
	}

	/**
	 * Determines which field was matched by the given word for display purposes.
	 */
	private static String determineMatchedField(String word, Texts texts) {
		if (texts.name().toLowerCase(Locale.ROOT).contains(word)) {
			return "name";
		}

		if (matchesQualifiedName(word, texts)) {
			return "qualifiedName";
		}

		if (containsIgnoreCase(texts.labels(), word)) {
			return "label";
		}

		if (containsIgnoreCase(texts.descriptions(), word)) {
			return "description";
		}

		return "unknown";
	}

	/**
	 * Whether the given word occurs in the qualified name of the element, see
	 * {@link Texts#isPart()}.
	 */
	private static boolean matchesQualifiedName(String word, Texts texts) {
		if (texts.isPart() && word.indexOf(TLModelUtil.QUALIFIED_NAME_PART_SEPARATOR) < 0) {
			return false;
		}
		return containsIgnoreCase(texts.qualifiedName(), word);
	}

	/**
	 * Whether one of the given texts contains the given word, ignoring case.
	 */
	private static boolean containsIgnoreCase(List<String> texts, String word) {
		for (String text : texts) {
			if (containsIgnoreCase(text, word)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Case-insensitive contains check.
	 */
	private static boolean containsIgnoreCase(String text, String query) {
		if (text == null || text.isEmpty()) {
			return false;
		}
		return text.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
	}

	/**
	 * Checks if a specific kind should be searched based on the filter.
	 */
	private static boolean shouldSearchKind(String kind, List<String> kindFilter) {
		return kindFilter == null || kindFilter.isEmpty() || kindFilter.contains(kind);
	}

	/**
	 * Gets the kind rank for sorting (lower numbers = higher priority).
	 */
	private static int getKindRank(String kind) {
		return switch (kind) {
			case "module" -> 1;
			case "class", "enumeration", "datatype" -> 2;
			case "property", "reference" -> 3;
			default -> 4;
		};
	}

	/**
	 * Gets the kind string for a type.
	 */
	private static String getTypeKind(TLType type) {
		return switch (type.getModelKind()) {
			case CLASS -> "class";
			case ENUMERATION -> "enumeration";
			case DATATYPE -> "datatype";
			default -> "type";
		};
	}

	/**
	 * Gets the kind string for a part.
	 */
	private static String getPartKind(TLStructuredTypePart part) {
		return switch (part.getModelKind()) {
			case PROPERTY -> "property";
			case REFERENCE -> "reference";
			default -> "part";
		};
	}
}
