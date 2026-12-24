/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.knowledge.searching.FullTexts;
import com.top_logic.model.config.TLModuleAnnotation;
import com.top_logic.model.config.TLTypeAnnotation;

/**
 * Annotation that customizes the full-text-search relevance of attributes, of the objects of a
 * class, or of the objects of all classes of a module.
 *
 * <p>
 * At an attribute, the annotation decides whether the attribute contributes to the full text of
 * its objects. Without annotation, an attribute contributes.
 * </p>
 *
 * <p>
 * At a class, the annotation decides whether the objects of the class have a full text at all, and
 * so whether they are found by a full-text search. Specializations inherit the annotation of their
 * generalizations and may override it. At a module, the annotation is the default for its classes.
 * </p>
 *
 * @see FullTexts#isFullTextRelevant(com.top_logic.model.TLStructuredTypePart)
 * @see FullTexts#hasFullText(com.top_logic.model.TLClass)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@TagName(TLFullTextRelevant.TAG_NAME)
@InApp
public interface TLFullTextRelevant
		extends BooleanAnnotation, TLAttributeAnnotation, TLTypeAnnotation, TLModuleAnnotation {

	/**
	 * Custom tag to create a {@link TLFullTextRelevant} annotation.
	 */
	String TAG_NAME = "fulltext-relevant";

}
