/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form;

import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.layout.form.FormMember;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.RenderWholeLineAnnotation;

/**
 * Access to the {@link FieldProvider}s of attributes.
 * 
 * @see FieldProviderAnnotation
 */
public class FieldProviders {

	private FieldProviders() {
		// No instances.
	}

	/**
	 * Determines the {@link FieldProvider} to create {@link FormMember} for the given attribute.
	 * 
	 * @param attribute
	 *        Attribute to get {@link FieldProvider} for.
	 * @return May be <code>null</code>, when no {@link FieldProvider} can be found.
	 */
	public static FieldProvider getFieldProvider(TLStructuredTypePart attribute) {
		FieldProviderAnnotation annotation = attribute.getAnnotation(FieldProviderAnnotation.class);
		if (annotation == null) {
			return null;
		}
		return TypedConfigUtil.createInstance(annotation.getImpl());
	}

	/**
	 * Whether the {@link FormMember} created for the given attribute is rendered over the whole
	 * line.
	 * 
	 * <p>
	 * A {@link RenderWholeLineAnnotation} and the presentation annotated to a reference take
	 * precedence over the answer of the {@link FieldProvider}.
	 * </p>
	 * 
	 * @param attribute
	 *        The displayed attribute.
	 * @param context
	 *        The location, the attribute is displayed at.
	 * 
	 * @see FieldProvider#renderWholeLine(EditContext)
	 */
	public static boolean renderWholeLine(TLStructuredTypePart attribute, EditContext context) {
		Boolean annotated = AttributeOperations.annotatedWholeLine(context);
		if (annotated != null) {
			return annotated.booleanValue();
		}
		FieldProvider fieldProvider = getFieldProvider(attribute);
		return fieldProvider != null && fieldProvider.renderWholeLine(context);
	}

}
