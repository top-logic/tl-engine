/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.knowledge.searching.FullTextExtractor;
import com.top_logic.knowledge.searching.FullTexts;
import com.top_logic.knowledge.searching.LabelFullText;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.model.config.TLTypeAnnotation;

/**
 * Annotation choosing the {@link FullTextExtractor} that computes the full-text representation of
 * attribute values.
 *
 * <p>
 * At a type, the annotation defines the representation of all values of this type. At an attribute,
 * it overrides the annotation of the attribute's value type. An attribute whose value type has no
 * such annotation contributes the label of its values (see {@link LabelFullText}).
 * </p>
 *
 * @see FullTexts#getExtractor(com.top_logic.model.TLStructuredTypePart)
 * @see TLFullTextRelevant
 */
@TagName(TLFullText.TAG_NAME)
@InApp
public interface TLFullText extends TLAttributeAnnotation, TLTypeAnnotation {

	/**
	 * Custom tag to create a {@link TLFullText} annotation.
	 */
	String TAG_NAME = "full-text";

	/**
	 * @see #getExtractor()
	 */
	String EXTRACTOR = "extractor";

	/**
	 * The algorithm computing the full-text representation of a single value.
	 */
	@Name(EXTRACTOR)
	@Mandatory
	@DefaultContainer
	@Options(fun = AllInAppImplementations.class)
	PolymorphicConfiguration<? extends FullTextExtractor> getExtractor();

	/**
	 * @see #getExtractor()
	 */
	void setExtractor(PolymorphicConfiguration<? extends FullTextExtractor> value);

}
