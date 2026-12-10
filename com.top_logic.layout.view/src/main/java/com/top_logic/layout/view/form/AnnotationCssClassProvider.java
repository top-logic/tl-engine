/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.function.BiFunction;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.ui.CssClassProvider;
import com.top_logic.model.annotate.ui.TLCssClass;
import com.top_logic.util.css.CssUtil;

/**
 * The CSS class the model annotates to the displays of an attribute, see {@link TLCssClass}.
 *
 * <p>
 * A display of an attribute - the cell of a table column, the field of a form - carries the
 * {@link TLCssClass#getValue() static class} of the annotation and the class its
 * {@link TLCssClass#getDynamicCssClass() algorithm} computes for the displayed object and value,
 * both of them next to each other. The annotation is the one of the attribute itself, of the
 * attribute it overrides or of the type of its values, see
 * {@link TLStructuredTypePart#getAnnotation(Class)}.
 * </p>
 *
 * <p>
 * The classes have no meaning of their own: the style sheet of the application gives them one.
 * </p>
 *
 * @see TLCssClass
 */
public final class AnnotationCssClassProvider {

	private AnnotationCssClassProvider() {
		// Only static functions.
	}

	/**
	 * The function computing the annotated CSS class of a display of the given attribute.
	 *
	 * @param attribute
	 *        The displayed attribute.
	 * @return See {@link #forAttribute(AnnotationLookup, TLStructuredTypePart)}.
	 */
	public static BiFunction<Object, Object, String> forAttribute(TLStructuredTypePart attribute) {
		return forAttribute(attribute, attribute);
	}

	/**
	 * The function computing the annotated CSS class of a display of the given attribute, whose
	 * annotations are read from the given lookup.
	 *
	 * @param annotations
	 *        Where the {@link TLCssClass} annotation is read from: the attribute itself, or the
	 *        annotations of a display overriding the ones of the attribute.
	 * @param attribute
	 *        The displayed attribute, handed to the
	 *        {@link CssClassProvider#getCssClass(TLObject, TLStructuredTypePart, Object) algorithm}
	 *        computing a class.
	 * @return The function computing the class from the object holding the displayed value and
	 *         that value, {@code null} when no class is annotated. The function is handed
	 *         {@code null}, or something that is no {@link TLObject}, where no object is known to
	 *         hold the value. It answers the classes separated by a space, {@code null} for a
	 *         display without a class.
	 */
	public static BiFunction<Object, Object, String> forAttribute(AnnotationLookup annotations,
			TLStructuredTypePart attribute) {
		TLCssClass annotation = annotations.getAnnotation(TLCssClass.class);
		if (annotation == null) {
			return null;
		}
		String fixed = StringServices.nonEmpty(annotation.getValue());
		PolymorphicConfiguration<? extends CssClassProvider> dynamic = annotation.getDynamicCssClass();
		if (dynamic == null) {
			return fixed == null ? null : (object, value) -> fixed;
		}
		CssClassProvider provider = TypedConfigUtil.createInstance(dynamic);
		return (object, value) -> CssUtil.joinCssClasses(fixed,
			StringServices.nonEmpty(provider.getCssClass(object instanceof TLObject item ? item : null, attribute, value)));
	}

	/**
	 * The function answering the classes of both given functions, separated by a space.
	 *
	 * @param first
	 *        The function whose classes come first, {@code null} for none.
	 * @param second
	 *        The function whose classes come second, {@code null} for none.
	 * @return The combined function, {@code null} when both are {@code null}. It answers
	 *         {@code null} where neither function answers a class.
	 */
	public static BiFunction<Object, Object, String> join(BiFunction<Object, Object, String> first,
			BiFunction<Object, Object, String> second) {
		if (first == null) {
			return second;
		}
		if (second == null) {
			return first;
		}
		return (object, value) -> CssUtil.joinCssClasses(StringServices.nonEmpty(first.apply(object, value)),
			StringServices.nonEmpty(second.apply(object, value)));
	}

}
