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
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.model.annotate.DefaultStrategy;
import com.top_logic.model.annotate.DefaultStrategy.Strategy;
import com.top_logic.model.annotate.TLAttributeAnnotation;

/**
 * {@link TLAttributeAnnotation} naming the view file that displays and edits the value of the
 * annotated attribute.
 *
 * <p>
 * A {@link FieldElement <code>&lt;field&gt;</code>} for the annotated attribute embeds this view
 * instead of the input the attribute would get otherwise. The annotation is allowed on any
 * attribute - a property, a reference, a composition, single or multiple.
 * </p>
 *
 * <p>
 * The view is an ordinary view, e.g. with a <code>&lt;composition-table&gt;</code> showing chosen
 * columns of the parts of a composition, or with fields and application elements. Its content
 * edits the object that owns the attribute: in a form, the object of the form, in the edit session
 * of that form - the view has no form and no save of its own. Inside the view, a
 * <code>&lt;field&gt;</code> for the annotated attribute itself shows the input the attribute would
 * get without this annotation.
 * </p>
 *
 * <p>
 * The label of the attribute is shown by the place of use, not by the view. Inside the view, an
 * element showing the annotated attribute itself does not repeat it: the
 * <code>&lt;field&gt;</code> of the attribute shows its input without label, unless it configures
 * a label or a label position of its own, and a <code>&lt;composition-table&gt;</code> of the
 * attribute shows no title.
 * </p>
 *
 * <p>
 * The view brings no frame or title of its own. Where it is embedded, it is framed by a group
 * titled with the label of the attribute, unless the <code>&lt;field&gt;</code> embedding it says
 * otherwise, see {@link FieldElement.Config#getFrame()}. The view follows the display mode of the
 * attribute: for an attribute that is hidden, nothing is shown. An attribute that cannot be edited
 * while the form is edited - read-only by its mode, not writable by the current user, or a
 * <code>&lt;field readonly="true"&gt;</code> - shows its view displaying the values only.
 * </p>
 *
 * <p>
 * In a table, a cell of the attribute shows a preview of the value and a button opening the view
 * in a dialog of the {@link #getWidth() width} and {@link #getHeight() height} given here. The view
 * there edits the row on top of the edit of the row: OK writes the changes into the row, Cancel
 * leaves the row as it was. Where the row is not edited, the dialog displays the row only, see
 * {@link com.top_logic.layout.view.element.AttributeViewEditing}.
 * </p>
 *
 * <pre>
 * &lt;reference name="items" composite="true" multiple="true" type="Item"&gt;
 *   &lt;annotations&gt;
 *     &lt;attribute-view view="fields/items.view.xml"/&gt;
 *   &lt;/annotations&gt;
 * &lt;/reference&gt;
 * </pre>
 */
@TagName(TLAttributeView.TAG_NAME)
@DefaultStrategy(Strategy.NONE)
@InApp
public interface TLAttributeView extends TLAttributeAnnotation {

	/** The name of the annotation in a model file. */
	String TAG_NAME = "attribute-view";

	/** Configuration name for {@link #getView()}. */
	String VIEW = "view";

	/** Configuration name for {@link #getWidth()}. */
	String WIDTH = "width";

	/** Configuration name for {@link #getHeight()}. */
	String HEIGHT = "height";

	/**
	 * Path of the view file displaying the value of the annotated attribute, relative to
	 * <code>/WEB-INF/views/</code>, as in <code>&lt;view-ref view="..."/&gt;</code>.
	 */
	@Name(VIEW)
	@Mandatory
	@Format(ViewRefFormat.class)
	ViewRef getView();

	/** @see #getView() */
	void setView(ViewRef value);

	/**
	 * The width in pixels of the dialog a table cell of the attribute opens to show the view,
	 * <code>0</code> for the default width.
	 */
	@Name(WIDTH)
	int getWidth();

	/** @see #getWidth() */
	void setWidth(int value);

	/**
	 * The height in pixels of the dialog a table cell of the attribute opens to show the view,
	 * <code>0</code> for the default height.
	 */
	@Name(HEIGHT)
	int getHeight();

	/** @see #getHeight() */
	void setHeight(int value);

}
