/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.config.annotation;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.model.TLReference;
import com.top_logic.model.annotate.AnnotationInheritance;
import com.top_logic.model.annotate.AnnotationInheritance.Policy;
import com.top_logic.model.annotate.BooleanAnnotation;
import com.top_logic.model.annotate.DefaultStrategy;
import com.top_logic.model.annotate.DefaultStrategy.Strategy;
import com.top_logic.model.annotate.TLAttributeAnnotation;
import com.top_logic.model.annotate.TLSize;
import com.top_logic.model.annotate.util.DBColumnRequests;

/**
 * Annotation requesting a database index for the column of a property or reference.
 *
 * <p>
 * The index speeds up the search for objects with a certain value. It is not unique. The index
 * becomes part of the definition of the table that contains the column, and is dropped when the
 * annotation is removed.
 * </p>
 *
 * <p>
 * The property needs a column, either requested with {@link WithDBColumns}, or declared in the
 * definition of the table. The annotation has no effect at a property without column. No index is
 * added, if the definition of the table has an index that starts with this column already. This is
 * always the case for a {@link TLReference} stored in columns requested with {@link WithDBColumns}.
 * Properties sharing a column share the index.
 * </p>
 *
 * <p>
 * A text without limited size cannot be indexed. Most databases also limit the size of the values
 * in an index, therefore the size of an indexed text should be limited with {@link TLSize}.
 * </p>
 *
 * <p>
 * An overriding property inherits the annotation. The value <code>false</code> requests no index for
 * the objects of the overriding type. They still use an index that other types with objects in the
 * same table request.
 * </p>
 *
 * @see DBColumnRequests#requestsIndex(com.top_logic.model.TLStructuredTypePart)
 */
@TagName(WithDBIndex.TAG_NAME)
// Overridden parts are considered explicitly by DBColumnRequests.
@AnnotationInheritance(Policy.REDEFINE)
// The annotation of the value type of a property says nothing about the property.
@DefaultStrategy(Strategy.NONE)
@InApp
public interface WithDBIndex extends BooleanAnnotation, TLAttributeAnnotation {

	/** Tag name of a {@link WithDBIndex} annotation. */
	String TAG_NAME = "with-db-index";

}
