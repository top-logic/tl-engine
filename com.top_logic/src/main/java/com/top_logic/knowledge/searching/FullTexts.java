/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLFullText;
import com.top_logic.model.annotate.TLFullTextRelevant;
import com.top_logic.model.cache.TLModelCacheService;
import com.top_logic.model.cache.TLModelOperations;
import com.top_logic.model.util.TLModelUtil;

/**
 * Computation of the full-text representation of a {@link TLObject} from its model.
 *
 * <p>
 * The full text of an object consists of the values of all attributes of its type that are
 * {@link #isFullTextRelevant(TLStructuredTypePart) relevant for the full-text search}, except the
 * references to its container. Each value is converted by the {@link FullTextExtractor} of its
 * attribute, see {@link #getExtractor(TLStructuredTypePart)}. These attributes are the
 * {@link #getFullTextParts(TLStructuredType) full-text parts} of the type.
 * </p>
 *
 * <p>
 * Whether the objects of a class have a full text at all is decided by
 * {@link #hasFullText(TLClass)}.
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
		for (TLStructuredTypePart part : getFullTextParts(type)) {
			addValue(part, object.tValue(part), buffer);
		}
	}

	/**
	 * The attributes of the given type whose values form the full text of its objects.
	 *
	 * <p>
	 * These are all attributes of the type that are {@link #isFullTextRelevant(TLStructuredTypePart)
	 * relevant for the full-text search}, except the references to the container of an object.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects.
	 * @return The attributes in the order of {@link TLStructuredType#getAllParts()}.
	 */
	public static List<TLStructuredTypePart> getFullTextParts(TLStructuredType type) {
		List<TLStructuredTypePart> result = new ArrayList<>();
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (isContainerReference(part)) {
				continue;
			}
			if (!isFullTextRelevant(part)) {
				continue;
			}
			result.add(part);
		}
		return result;
	}

	/**
	 * Whether the objects of the given class have a full text, so that a full-text search finds
	 * them.
	 *
	 * <p>
	 * Decided by the {@link TLFullTextRelevant} annotation of the class itself, else by the
	 * annotation of the first of its generalizations in the order of
	 * {@link TLModelUtil#getReflexiveTransitiveGeneralizations(TLClass)} that has one, else by the
	 * annotation of the {@link TLModule} of the class. Without any such annotation, the objects
	 * have a full text.
	 * </p>
	 *
	 * @param type
	 *        The class of the objects.
	 */
	public static boolean hasFullText(TLClass type) {
		for (TLClass generalization : TLModelUtil.getReflexiveTransitiveGeneralizations(type)) {
			TLFullTextRelevant annotation = generalization.getAnnotation(TLFullTextRelevant.class);
			if (annotation != null) {
				return annotation.getValue();
			}
		}
		TLModule module = type.getModule();
		if (module != null) {
			TLFullTextRelevant annotation = module.getAnnotation(TLFullTextRelevant.class);
			if (annotation != null) {
				return annotation.getValue();
			}
		}
		return true;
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
