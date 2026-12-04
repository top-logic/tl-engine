/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import java.util.Collection;

import com.top_logic.model.ModelKind;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLFullText;
import com.top_logic.model.annotate.TLFullTextRelevant;
import com.top_logic.model.cache.TLModelCacheService;
import com.top_logic.model.cache.TLModelOperations;

/**
 * Computation of the full-text representation of a {@link TLObject} from its model.
 *
 * <p>
 * The full text of an object consists of the values of all attributes of its type that are
 * {@link #isFullTextRelevant(TLStructuredTypePart) relevant for the full-text search}, except the
 * references to its container. Each value is converted by the {@link FullTextExtractor} of its
 * attribute, see {@link #getExtractor(TLStructuredTypePart)}.
 * </p>
 */
public class FullTexts {

	/**
	 * Adds the full-text representation of the given object to the given buffer.
	 *
	 * @param object
	 *        The object whose attribute values are added.
	 * @param buffer
	 *        The {@link FullTextBuBuffer} to add the text to.
	 */
	public static void generateFullText(TLObject object, FullTextBuBuffer buffer) {
		TLStructuredType type = object.tType();
		if (type == null) {
			return;
		}
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (isContainerReference(part)) {
				continue;
			}
			if (!isFullTextRelevant(part)) {
				continue;
			}
			addValue(part, object.tValue(part), buffer);
		}
	}

	/**
	 * Computes the full-text representation of the given object.
	 *
	 * @see #generateFullText(TLObject, FullTextBuBuffer)
	 */
	public static String getFullText(TLObject object) {
		DefaultFullTextBuffer buffer = new DefaultFullTextBuffer();
		generateFullText(object, buffer);
		return buffer.toString();
	}

	/**
	 * Adds the full-text representation of a value of the given attribute to the given buffer.
	 *
	 * <p>
	 * The elements of a collection value are added one by one.
	 * </p>
	 *
	 * @param part
	 *        The attribute the value belongs to.
	 * @param value
	 *        The value of the attribute, may be <code>null</code>.
	 * @param buffer
	 *        The {@link FullTextBuBuffer} to add the text to.
	 */
	public static void addValue(TLStructuredTypePart part, Object value, FullTextBuBuffer buffer) {
		if (value == null) {
			return;
		}
		FullTextExtractor extractor = getExtractor(part);
		if (value instanceof Collection<?> collection) {
			for (Object element : collection) {
				if (element != null) {
					extractor.extract(element, buffer);
				}
			}
		} else {
			extractor.extract(value, buffer);
		}
	}

	/**
	 * The {@link FullTextExtractor} for values of the given attribute.
	 *
	 * <p>
	 * The extractor is defined by the {@link TLFullText} annotation of the attribute, or of its value
	 * type, if the attribute has none. Without annotation, values contribute their label. The
	 * extractor is cached with the model.
	 * </p>
	 *
	 * @see TLModelOperations#getFullTextExtractor(TLStructuredTypePart)
	 */
	public static FullTextExtractor getExtractor(TLStructuredTypePart part) {
		return TLModelCacheService.getOperations().getFullTextExtractor(part);
	}

	/**
	 * Whether the given attribute contributes to the full text of the objects of its owner.
	 *
	 * @see TLFullTextRelevant
	 */
	public static boolean isFullTextRelevant(TLStructuredTypePart part) {
		TLFullTextRelevant annotation = part.getAnnotation(TLFullTextRelevant.class);
		if (annotation != null) {
			return annotation.getValue();
		}
		return true;
	}

	private static boolean isContainerReference(TLStructuredTypePart part) {
		return part.getModelKind() == ModelKind.REFERENCE && ((TLReference) part).getEnd().isAggregate();
	}

}
