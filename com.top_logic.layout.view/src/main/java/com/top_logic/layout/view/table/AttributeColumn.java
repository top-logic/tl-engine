/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.DynamicVisibility;
import com.top_logic.model.util.TLModelNamingConvention;

/**
 * The {@code <column>} of a table: one column showing a model attribute of its rows.
 *
 * <p>
 * The attribute says everything about the column - what its cells hold, how they are displayed,
 * sorted, filtered and searched, how wide the column is and what its header says - so declaring the
 * attribute is all such a column needs. Where the rows of the table are edited, an edited cell
 * writes its value to that attribute.
 * </p>
 *
 * <p>
 * The column follows the model access rights of the user: a cell whose value the user may not read
 * on its row is empty, and a column whose attribute has a read grant of its own listing no role the
 * user holds does not exist - it is neither displayed nor offered - until the user gains such a
 * role. The read right on the type of the rows never withholds the column; it decides which rows
 * the table shows. Where the rows are edited, a cell is edited as a form field for its attribute on that row
 * is: only where the model lets the attribute be edited and the user may write it.
 * </p>
 */
@InApp
public class AttributeColumn extends AbstractColumnDeclaration {

	/** The tag a column over a model attribute is declared with. */
	public static final String TAG_NAME = "column";

	/**
	 * Configuration of an {@link AttributeColumn}.
	 */
	@TagName(TAG_NAME)
	public interface Config extends AbstractColumnDeclaration.Config<AttributeColumn> {

		/** Configuration name for {@link #getAttribute()}. */
		String ATTRIBUTE = "attribute";

		@Override
		@ClassDefault(AttributeColumn.class)
		Class<? extends AttributeColumn> getImplementationClass();

		/**
		 * The name of the attribute to display, which is the name of the column.
		 */
		@Name(ATTRIBUTE)
		@Mandatory
		String getAttribute();

	}

	private final String _attribute;

	/**
	 * Creates an {@link AttributeColumn} from configuration.
	 */
	@CalledByReflection
	public AttributeColumn(InstantiationContext context, Config config) {
		super(context, config);
		_attribute = config.getAttribute();
	}

	private AttributeColumn(String attribute, boolean hiddenByDefault) {
		super(hiddenByDefault);
		_attribute = attribute;
	}

	/**
	 * The plain column a table derives for an attribute none of its declarations covers.
	 *
	 * <p>
	 * Such a column is editable exactly as a form field for that attribute is: no declaration says
	 * otherwise, so the model decides.
	 * </p>
	 *
	 * @param part
	 *        The attribute the column shows.
	 */
	public static AttributeColumn derived(TLStructuredTypePart part) {
		return new AttributeColumn(part.getName(), false);
	}

	/**
	 * The plain column for an attribute that is only <em>offered</em>: displayed once the user
	 * selects it in the column selection, and not before.
	 *
	 * @param part
	 *        The attribute the column shows.
	 * @see #derived(TLStructuredTypePart) The column a table shows from the start.
	 */
	public static AttributeColumn offered(TLStructuredTypePart part) {
		return new AttributeColumn(part.getName(), true);
	}

	@Override
	public List<String> declaredNames() {
		return List.of(_attribute);
	}

	@Override
	public List<ColumnSetup> resolve(ColumnResolution scope) {
		String attribute = _attribute;
		TLStructuredTypePart part = scope.part(attribute);
		return List.of(setup(attribute, derivedLabel(part), ColumnType.of(part),
			row -> ColumnProviderService.attributeValue(row, attribute),
			new AttributeCellEditing(attribute, alwaysRequired(scope, attribute), declaredAnnotations()),
			row -> holdsAttribute(row, attribute), scope).releasedIf(readable(scope, part)));
	}

	/**
	 * Whether every row type of the table holding the given attribute requires a value for it, its
	 * visibility lets it be edited, and no row decides that by a {@link DynamicVisibility dynamic
	 * mode}.
	 *
	 * <p>
	 * A dynamic mode may make a mandatory attribute optional in some rows (mode
	 * {@link com.top_logic.model.form.definition.FormVisibility#EDITABLE}), and whether its script
	 * ever does cannot be told in advance. The heading of such a column therefore promises nothing;
	 * the input of each cell that requires a value still shows its own mark.
	 * </p>
	 */
	private static boolean alwaysRequired(ColumnResolution scope, String attribute) {
		boolean held = false;
		for (TLStructuredType type : scope.rowTypes()) {
			TLStructuredTypePart part = type.getPart(attribute);
			if (part == null) {
				continue;
			}
			if (!part.isMandatory() || part.isDerived() || !DisplayAnnotations.isEditable(part)
				|| DynamicVisibility.modeSelector(part) != null) {
				return false;
			}
			held = true;
		}
		return held;
	}

	/**
	 * The condition under which the access rights of the user release the column of the given
	 * attribute: the column is withheld only by a read grant of the attribute itself listing no
	 * role the user holds, on every row type holding the attribute, see
	 * {@link ModelAccessPolicy#onAttributeColumn(TLStructuredType, TLStructuredTypePart)}. The read
	 * right on the row type never withholds the column; it decides about the rows and their cells.
	 *
	 * <p>
	 * The condition is asked anew whenever the table is updated, so that the column appears once
	 * the user gains a role the attribute's read grant lists, and disappears when the user loses
	 * it.
	 * </p>
	 *
	 * @param part
	 *        The attribute as resolved at the first row type holding it, {@code null} when none
	 *        does: no right withholds such a column.
	 */
	private static ChannelCondition readable(ColumnResolution scope, TLStructuredTypePart part) {
		if (part == null) {
			return ChannelCondition.ALWAYS;
		}
		List<TLStructuredType> rowTypes = List.copyOf(scope.rowTypes());
		String attribute = part.getName();
		return ChannelCondition.computed(() -> mayRead(rowTypes, attribute));
	}

	/**
	 * Whether the given row has a cell in the column of the given attribute: its type holds the
	 * attribute. The attribute is resolved at the row, as {@link AttributeCellEditing} edits it, so
	 * that a row of a type without the attribute shows an empty cell - not the display of an empty
	 * value, an unchecked checkbox, say -, while a row holding it shows its value, also an empty one.
	 * A deleted object, which the row of an edit session may stand for, holds no attribute.
	 */
	private static boolean holdsAttribute(Object row, String attribute) {
		if (!(row instanceof TLObject object)) {
			return true;
		}
		if (!object.tValid()) {
			return false;
		}
		TLStructuredType type = object.tType();
		return type == null || type.getPart(attribute) != null;
	}

	/**
	 * Whether the column of the given attribute is offered to the current user for any of the row
	 * types holding one of that name: it is withheld only for a type whose attribute has a read
	 * grant of its own listing no role the user holds, see
	 * {@link ModelAccessPolicy#onAttributeColumn(TLStructuredType, TLStructuredTypePart)}.
	 *
	 * <p>
	 * Each type is checked with the attribute it holds itself: an attribute of the same name on
	 * another type is another attribute, with access rights of its own.
	 * </p>
	 */
	private static boolean mayRead(List<TLStructuredType> rowTypes, String attribute) {
		for (TLStructuredType type : rowTypes) {
			TLStructuredTypePart part = type.getPart(attribute);
			if (part != null && ModelAccessPolicy.onAttributeColumn(type, part).isExecutable()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The label the column derives: the attribute's, and the attribute name for a row type that
	 * holds no such attribute - or could not be resolved at all.
	 */
	private ResKey derivedLabel(TLStructuredTypePart part) {
		return part != null ? TLModelNamingConvention.getTypePartLabelKey(part) : ResKey.text(_attribute);
	}

}
