/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.ViewRefFormat;
import com.top_logic.layout.view.element.TypeFieldsElement;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;
import com.top_logic.model.config.TLTypeAnnotation;

/**
 * {@link TLTypeAnnotation} naming the view file that is the form of the objects of the annotated
 * class.
 *
 * <p>
 * A {@link TypeFieldsElement <code>&lt;type-fields/&gt;</code>} in a <code>&lt;form&gt;</code>
 * embeds this view for an object of the annotated class or one of its subclasses. The view is an
 * ordinary view with <code>&lt;fields&gt;</code>, <code>&lt;field&gt;</code>, panels and so on; its
 * fields edit the object of the form. The annotation is inherited: a subclass without an annotation
 * of its own uses the view of its nearest annotated generalization.
 * </p>
 *
 * <pre>
 * &lt;class name="Article"&gt;
 *   &lt;annotations&gt;
 *     &lt;form-view view="forms/article.view.xml"/&gt;
 *   &lt;/annotations&gt;
 *   ...
 * &lt;/class&gt;
 * </pre>
 */
@TagName(TLFormView.TAG_NAME)
@TargetType(value = { TLTypeKind.REF, TLTypeKind.COMPOSITION })
@InApp
public interface TLFormView extends TLTypeAnnotation {

	/** The name of the annotation in a model file. */
	String TAG_NAME = "form-view";

	/** Configuration name for {@link #getView()}. */
	String VIEW = "view";

	/**
	 * Path of the view file showing the objects of the annotated class, relative to
	 * <code>/WEB-INF/views/</code>, as in <code>&lt;view-ref view="..."/&gt;</code>.
	 */
	@Name(VIEW)
	@Mandatory
	@Format(ViewRefFormat.class)
	ViewRef getView();

	/** @see #getView() */
	void setView(ViewRef value);

}
