/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.content;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.searching.FullTexts;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.text.Chunker;
import com.top_logic.search.text.IndexTextBuffer;

/**
 * What the index holds of the objects of one class: a text for each of its
 * {@link FullTexts#getFullTextParts(com.top_logic.model.TLStructuredType) full-text attributes}.
 *
 * <p>
 * The text of an attribute is stored under the attribute's name. A reader is shown a chunk of it
 * only when the reader may read this attribute of the object.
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
	 *        What is embedded: the object's label, followed by the chunk's text.
	 */
	public record PendingChunk(String part, Chunker.Chunk chunk, String embeddingText) {
		// A plain carrier.
	}

	/**
	 * What the index holds of one object, before the vectors.
	 *
	 * @param types
	 *        The qualified names of the object's type and its super types.
	 * @param chunks
	 *        Its chunks, over all attributes, in the order of the attributes.
	 */
	public record Content(List<String> types, List<PendingChunk> chunks) {
		// A plain carrier.
	}

	private final TLClass _type;

	private final Map<String, TLStructuredTypePart> _parts;

	/**
	 * Creates an {@link IndexedClass}.
	 *
	 * @param type
	 *        The class.
	 * @param parts
	 *        The attributes whose values are indexed.
	 */
	public IndexedClass(TLClass type, List<TLStructuredTypePart> parts) {
		_type = type;
		_parts = new LinkedHashMap<>();
		for (TLStructuredTypePart part : parts) {
			_parts.put(part.getName(), part);
		}
	}

	/**
	 * The class.
	 */
	public TLClass type() {
		return _type;
	}

	/**
	 * The attributes whose values are indexed, in the order of
	 * {@link FullTexts#getFullTextParts(com.top_logic.model.TLStructuredType)}.
	 */
	public Collection<TLStructuredTypePart> parts() {
		return _parts.values();
	}

	/**
	 * The indexed attribute of the given name, or <code>null</code>.
	 */
	public TLStructuredTypePart part(String name) {
		return _parts.get(name);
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
		String label = MetaLabelProvider.INSTANCE.getLabel(object);
		List<PendingChunk> chunks = new ArrayList<>();
		for (TLStructuredTypePart part : _parts.values()) {
			String text = text(object, part, maxTextChars);
			for (Chunker.Chunk chunk : chunker.chunk(text)) {
				String embedded = label == null || label.isBlank() ? chunk.text() : label + "\n\n" + chunk.text();
				chunks.add(new PendingChunk(part.getName(), chunk, embedded));
			}
		}
		return new Content(typeNames(object), chunks);
	}

	/**
	 * The text of the given attribute of the given object, at most {@code maxChars} long.
	 */
	public static String text(TLObject object, TLStructuredTypePart part, int maxChars) {
		IndexTextBuffer buffer = new IndexTextBuffer(maxChars);
		ThreadContext.withoutSecurityChecks(() -> {
			FullTexts.addValue(part, object.tValue(part), buffer);
			return null;
		});
		return buffer.toString();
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
