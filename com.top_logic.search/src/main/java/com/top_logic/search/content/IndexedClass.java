/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.content;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.searching.FullTexts;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.TLFullText;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.lucene.ChunkDocument;
import com.top_logic.search.lucene.Locator;
import com.top_logic.search.text.Chunker;
import com.top_logic.search.text.IndexTextBuffer;
import com.top_logic.util.Resources;

/**
 * What the index holds of the objects of one class: a text for each of its
 * {@link FullTexts#getFullTextParts(com.top_logic.model.TLStructuredType) full-text attributes}, and
 * the values a search filters by.
 *
 * <p>
 * The text of an attribute is stored under the attribute's name. A reader is shown a chunk of it
 * only when the reader may read this attribute of the object.
 * </p>
 *
 * <p>
 * Only the texts of {@link #isEmbedded(TLStructuredTypePart) text-like attributes} are embedded; the
 * texts of all other attributes - numbers, dates, truth values, labels of referenced objects - are
 * found by their words only.
 * </p>
 *
 * <p>
 * Each attribute of the class whose value is an enumeration value, a referenced object or a truth
 * value is a {@link #isFilter(TLStructuredTypePart) filter} of the search under the attribute's
 * name, also when it has several values or is derived, and whether or not it is relevant for the
 * full text. A search filters by it only for a reader who may read the attribute.
 * </p>
 *
 * <p>
 * Every chunk carries the labels of its object and of the class in every language of the
 * application, each computed in that language, so a query finds an object by its name and by the
 * name of its type. What is embedded starts with the label of the class and the label of the object,
 * both in the default language.
 * </p>
 *
 * <p>
 * An attribute deleted after the {@link IndexedClass} was created is no longer one of its
 * attributes: its value is not indexed and a search neither shows nor filters by it, while the
 * other attributes of the object stay indexed. The index computes its indexed classes anew after a
 * commit that changes the model, see {@link IndexedClasses}.
 * </p>
 */
public final class IndexedClass {

	/**
	 * A chunk of an object before it has a vector.
	 *
	 * @param part
	 *        The name of the attribute the chunk is of.
	 * @param chunk
	 *        The chunk's text and place.
	 * @param embeddingText
	 *        What is embedded: the label of the class and the object's label, followed by the
	 *        chunk's text; <code>null</code> when the chunk is found by its words only.
	 * @param spellings
	 *        Other spellings of the values in the chunk's text, see {@link ChunkDocument#spellings()}.
	 */
	public record PendingChunk(String part, Chunker.Chunk chunk, String embeddingText, List<String> spellings) {
		// A plain carrier.
	}

	/**
	 * What the index holds of one object, before the vectors.
	 *
	 * @param types
	 *        The qualified names of the object's type and its super types.
	 * @param keywords
	 *        The values of its filter attributes by attribute name, see {@link KeywordValues}.
	 * @param labels
	 *        Per {@link Locale#getLanguage() language} of the application the labels of the object
	 *        in it, see {@link #labels(TLObject)}.
	 * @param typeLabels
	 *        Per language of the application the labels of its class in it, see
	 *        {@link IndexedClass#typeLabels()}.
	 * @param chunks
	 *        Its chunks, over all attributes, in the order of the attributes.
	 */
	public record Content(List<String> types, Map<String, List<String>> keywords,
			Map<String, List<String>> labels, Map<String, List<String>> typeLabels, List<PendingChunk> chunks) {
		// A plain carrier.
	}

	private final TLClass _type;

	private final Map<String, TLStructuredTypePart> _parts;

	private final Map<String, TLStructuredTypePart> _filters;

	private final Map<String, List<String>> _typeLabels;

	private final String _defaultTypeLabel;

	/**
	 * Creates an {@link IndexedClass}.
	 *
	 * @param type
	 *        The class.
	 * @param parts
	 *        The attributes whose values are indexed as text. An abstract attribute among them is
	 *        left out, since it holds no values.
	 */
	public IndexedClass(TLClass type, List<TLStructuredTypePart> parts) {
		_type = type;
		ResourcesModule resources = ResourcesModule.getInstance();
		_typeLabels = byLanguage(locale -> typeLabel(type, locale));
		_defaultTypeLabel = typeLabel(type, resources.getDefaultLocale());
		_parts = new LinkedHashMap<>();
		for (TLStructuredTypePart part : parts) {
			if (part.isAbstract()) {
				// An abstract attribute holds no values.
				continue;
			}
			_parts.put(part.getName(), part);
		}
		_filters = new LinkedHashMap<>();
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (part.isAbstract()) {
				// An abstract attribute the class inherits without overriding it holds no values.
				continue;
			}
			if (isFilter(part)) {
				_filters.put(part.getName(), part);
			}
		}
	}

	/**
	 * Whether the given attribute is a filter of the search: its value is an enumeration value, a
	 * referenced object or a truth value.
	 */
	public static boolean isFilter(TLStructuredTypePart part) {
		TLType type = part.getType();
		if (type instanceof TLEnumeration || type instanceof TLClass) {
			return true;
		}
		if (type instanceof TLPrimitive primitive) {
			TLPrimitive.Kind kind = primitive.getKind();
			return kind == TLPrimitive.Kind.BOOLEAN || kind == TLPrimitive.Kind.TRISTATE;
		}
		return false;
	}

	/**
	 * Whether the text of the given attribute is embedded, so that it is found by its meaning.
	 *
	 * <p>
	 * A text-like attribute is one with a value of a primitive type of the kind
	 * {@link TLPrimitive.Kind#STRING}, or one whose value is turned into text by an explicit
	 * {@link TLFullText} annotation of the attribute or of its value type, such as formatted text,
	 * internationalized text or the content of a file. A number, a date and a truth value are never
	 * text-like, whatever their annotation; neither is the label of a referenced object, unless the
	 * reference has an explicit {@link TLFullText} annotation.
	 * </p>
	 */
	public static boolean isEmbedded(TLStructuredTypePart part) {
		TLType type = part.getType();
		if (type instanceof TLPrimitive primitive) {
			switch (primitive.getKind()) {
				case STRING:
					return true;
				case BOOLEAN:
				case TRISTATE:
				case INT:
				case FLOAT:
				case DATE:
					return false;
				case BINARY:
				case CUSTOM:
					break;
			}
		}
		return part.getAnnotation(TLFullText.class) != null
			|| (type != null && type.getAnnotation(TLFullText.class) != null);
	}

	/**
	 * The class.
	 */
	public TLClass type() {
		return _type;
	}

	/**
	 * Per {@link Locale#getLanguage() language} the application supports the labels of the class
	 * in it, each once.
	 *
	 * <p>
	 * They are taken when the {@link IndexedClass} is created; a changed translation reaches the
	 * index with the next computation of the indexed classes, see {@link IndexedClasses}.
	 * </p>
	 */
	public Map<String, List<String>> typeLabels() {
		return _typeLabels;
	}

	/**
	 * The label of the class in the default language of the application, the one that is
	 * embedded.
	 */
	public String defaultTypeLabel() {
		return _defaultTypeLabel;
	}

	/**
	 * The {@link Locale#getLanguage() languages} of the locales the application supports, each
	 * once; the fields of the labels in the index are named after them.
	 */
	public static List<String> languages() {
		Set<String> result = new LinkedHashSet<>();
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			result.add(locale.getLanguage());
		}
		return List.copyOf(result);
	}

	/**
	 * Per {@link Locale#getLanguage() language} of the application the labels of the given object
	 * in it, each once.
	 *
	 * <p>
	 * The label is computed in each locale the application supports, whatever the locale of the
	 * indexing thread.
	 * </p>
	 */
	public static Map<String, List<String>> labels(TLObject object) {
		return byLanguage(locale -> label(object, locale));
	}

	/**
	 * The label of the given object in the given locale, <code>null</code> if the object has no label of its own.
	 *
	 * @see LabelProviderService#getOwnLabel(TLObject)
	 */
	public static String label(TLObject object, Locale locale) {
		SubSessionContext subSession = ThreadContextManager.getSubSession();
		if (subSession == null) {
			return ThreadContext.inSystemContext(IndexedClass.class, () -> label(object, locale));
		}
		return subSession.withLocale(locale, () -> LabelProviderService.getInstance().getOwnLabel(object));
	}

	private static Map<String, List<String>> byLanguage(Function<Locale, String> label) {
		Map<String, Set<String>> labels = new LinkedHashMap<>();
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			String value = label.apply(locale);
			if (value != null && !value.isBlank()) {
				labels.computeIfAbsent(locale.getLanguage(), x -> new LinkedHashSet<>()).add(value);
			}
		}
		Map<String, List<String>> result = new LinkedHashMap<>();
		labels.forEach((language, values) -> result.put(language, List.copyOf(values)));
		return result;
	}

	/**
	 * The label of the given class in the given language; its name when it has none.
	 */
	private static String typeLabel(TLClass type, Locale locale) {
		return Resources.getInstance(locale).getString(
			ResKey.fallback(TLModelNamingConvention.getTypeLabelKey(type), ResKey.text(type.getName())));
	}

	/**
	 * The attributes whose values are indexed, in the order of
	 * {@link FullTexts#getFullTextParts(com.top_logic.model.TLStructuredType)}.
	 */
	public Collection<TLStructuredTypePart> parts() {
		return alive(_parts.values());
	}

	/**
	 * The indexed attribute of the given name, or <code>null</code>.
	 */
	public TLStructuredTypePart part(String name) {
		return alive(_parts.get(name));
	}

	/**
	 * The attributes a search filters by, in the order of {@link TLClass#getAllParts()}.
	 */
	public Collection<TLStructuredTypePart> filters() {
		return alive(_filters.values());
	}

	/**
	 * The filter attribute of the given name, or <code>null</code> when the class has none.
	 */
	public TLStructuredTypePart filter(String name) {
		return alive(_filters.get(name));
	}

	private static TLStructuredTypePart alive(TLStructuredTypePart part) {
		return part == null || !part.tValid() ? null : part;
	}

	private static List<TLStructuredTypePart> alive(Collection<TLStructuredTypePart> parts) {
		return parts.stream().filter(TLStructuredTypePart::tValid).toList();
	}

	/**
	 * What the index holds of the given object.
	 *
	 * <p>
	 * The values are read without access checks: the index holds every object, whoever may read
	 * it; what a reader is shown is decided when the reader searches.
	 * </p>
	 */
	public Content content(TLObject object, Chunker chunker, int maxTextChars) {
		Map<String, List<String>> labels = labels(object);
		String label = label(object, ResourcesModule.getInstance().getDefaultLocale());
		String heading = label == null || label.isBlank() ? _defaultTypeLabel : _defaultTypeLabel + ": " + label;
		List<PendingChunk> chunks = new ArrayList<>();
		for (TLStructuredTypePart part : parts()) {
			boolean embedded = isEmbedded(part);
			IndexTextBuffer text = text(object, part, maxTextChars);
			for (Chunker.Chunk chunk : chunker.chunk(text.toString())) {
				String embeddingText = embedded ? heading + "\n\n" + chunk.text() : null;
				chunks.add(new PendingChunk(part.getName(), chunk, embeddingText,
					spellings(text, chunk.locator())));
			}
		}
		Map<String, List<String>> keywords = new LinkedHashMap<>();
		for (TLStructuredTypePart filter : filters()) {
			keywords.put(filter.getName(), KeywordValues.of(value(object, filter)));
		}
		return new Content(typeNames(object), keywords, labels, _typeLabels, chunks);
	}

	private static Object value(TLObject object, TLStructuredTypePart part) {
		return ThreadContext.withoutSecurityChecks(() -> object.tValue(part));
	}

	/**
	 * The text of the given attribute of the given object, at most {@code maxChars} long.
	 */
	private static IndexTextBuffer text(TLObject object, TLStructuredTypePart part, int maxChars) {
		IndexTextBuffer buffer = new IndexTextBuffer(maxChars);
		FullTexts.addValue(part, value(object, part), buffer);
		return buffer;
	}

	/**
	 * The other spellings of the values that start in the chunk at the given place.
	 */
	private static List<String> spellings(IndexTextBuffer text, Locator chunk) {
		return text.spellings().stream()
			.filter(spelling -> chunk.start() <= spelling.position() && spelling.position() < chunk.end())
			.map(IndexTextBuffer.Spelling::text)
			.toList();
	}

	/**
	 * The qualified names of the object's type and of all its super types.
	 */
	public static List<String> typeNames(TLObject object) {
		List<String> result = new ArrayList<>();
		if (object.tType() instanceof TLClass clazz) {
			for (TLClass type : TLModelUtil.getReflexiveTransitiveGeneralizations(clazz)) {
				result.add(TLModelUtil.qualifiedName(type));
			}
		}
		return result;
	}

}
