/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values.edit.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.order.DisplayOrder;

/**
 * Meta-annotation marking an annotation that puts the configuration properties it annotates into
 * one group with a heading of its own.
 *
 * <p>
 * The configuration form of the React UI displays the properties of a configuration that carry the
 * same marked annotation together in one group. The heading of the group is the label of the marked
 * annotation ({@link Label}, without one a label derived from its name), the help text at the
 * heading is the documentation of the marked annotation. The group is displayed at the place of its
 * first property in the display order ({@link DisplayOrder}), its properties in their display
 * order.
 * </p>
 *
 * <p>
 * A property that is also annotated {@link Advanced} is displayed in the group of the rarely needed
 * properties. The classic UI displays an annotated property at its normal place.
 * </p>
 *
 * <p>
 * A marked annotation must also be annotated {@link Retention} {@link RetentionPolicy#RUNTIME} and
 * {@link Target} {@link ElementType#METHOD}.
 * </p>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.ANNOTATION_TYPE)
public @interface PropertyGroup {

	/**
	 * Whether the group is closed when the form is opened.
	 *
	 * <p>
	 * A closed group stays closed if its properties hold values, the same as the group of the
	 * {@link Advanced} properties: a group that is closed to keep long lists out of the way would
	 * otherwise always be open, since such lists hold values. It is open only if one of its
	 * properties is {@link Mandatory} and has no value: a value the user must enter would not be
	 * seen in a closed group.
	 * </p>
	 */
	boolean closed() default false;

}
