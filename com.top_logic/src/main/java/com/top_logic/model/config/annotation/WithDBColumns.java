/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.config.annotation;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.access.WithStorageAttribute;
import com.top_logic.model.annotate.AnnotationInheritance;
import com.top_logic.model.annotate.AnnotationInheritance.Policy;
import com.top_logic.model.annotate.BooleanAnnotation;
import com.top_logic.model.annotate.DefaultStrategy;
import com.top_logic.model.annotate.DefaultStrategy.Strategy;
import com.top_logic.model.annotate.TLAttributeAnnotation;
import com.top_logic.model.annotate.util.DBColumnRequests;
import com.top_logic.model.config.TLTypeAnnotation;

/**
 * Annotation requesting columns for the values of properties and references in the database table of
 * their objects.
 *
 * <p>
 * The columns are derived from the model and become part of the definition of the table that the
 * {@link TableName} annotation selects. A property without a column stores its values in the
 * generic attribute tables. A column that the definition of the table already declares for the
 * property is used as it is.
 * </p>
 *
 * <p>
 * Whether the values of a property have a column in the table of an object is decided as follows:
 * </p>
 *
 * <ol>
 * <li>The annotation of the property itself decides. A property that overrides an inherited one and
 * has no annotation uses the decision for the property it overrides. If several generalizations
 * have the overridden property, the first one with this property counts.</li>
 * <li>Otherwise, there is a column if the type of the object, or one of its generalizations below
 * the type that defines the property, is annotated with value <code>true</code>: the annotation of
 * a type covers all properties stored with its objects, also inherited ones and those of
 * subtypes.</li>
 * <li>Otherwise, the default of the type that defines the property decides. A type without an
 * annotation takes the default from its generalizations; generalizations without a default do not
 * count. If some of them have the default <code>true</code> and others <code>false</code>, the
 * type must be annotated itself. A subtype annotated with <code>false</code> therefore switches the
 * columns off for the properties it adds, not for those it inherits.</li>
 * <li>Without any annotation, there is no derived column.</li>
 * </ol>
 *
 * <p>
 * A {@link TLReference} is only stored in columns, if it is annotated itself. A reference with a
 * single value has columns in the table of its objects. A composition has columns in the table of
 * its parts, which all compositions with parts in this table share. Other references with multiple
 * values and backward references cannot be stored in columns.
 * </p>
 *
 * @see DBColumnRequests
 */
@TagName(WithDBColumns.TAG_NAME)
@DisplayOrder({ WithDBColumns.VALUE, WithDBColumns.NAME })
// Generalizations and overridden parts are considered explicitly by DBColumnRequests.
@AnnotationInheritance(Policy.REDEFINE)
// The annotation of the value type of a property says nothing about the property.
@DefaultStrategy(Strategy.NONE)
@InApp
public interface WithDBColumns extends BooleanAnnotation, TLAttributeAnnotation, TLTypeAnnotation {

	/** Tag name of a {@link WithDBColumns} annotation. */
	String TAG_NAME = "with-db-columns";

	/**
	 * @see #getName()
	 */
	String NAME = "name";

	/**
	 * Pattern of a valid {@link #getName() column name}.
	 */
	String NAME_PATTERN = "[a-zA-Z][a-zA-Z0-9_]*";

	/**
	 * The name of the column in the database, e.g. <code>SHORT_NAME</code>.
	 *
	 * <p>
	 * The name is used unchanged. It consists of letters, digits and underscores and starts with a
	 * letter. The property keeps its column when it is renamed. Without a name, the name of the
	 * column is derived from the name of the property.
	 * </p>
	 *
	 * <p>
	 * At a {@link TLReference}, the name is the prefix of its columns, e.g. <code>OWNER</code> for
	 * the columns <code>OWNER_ID</code> and <code>OWNER_TYPE</code>. A composition with a name does
	 * not share its columns with other compositions without this name.
	 * </p>
	 *
	 * <p>
	 * The name is only allowed at a {@link TLProperty} or {@link TLReference}, not at a
	 * {@link TLClass}. An overriding
	 * property has the name of the property it overrides. An explicit
	 * {@link WithStorageAttribute#getStorageAttribute() storage attribute} of the storage of the
	 * property takes precedence.
	 * </p>
	 */
	@Name(NAME)
	@Nullable
	String getName();

	/**
	 * @see #getName()
	 */
	void setName(String value);

}
