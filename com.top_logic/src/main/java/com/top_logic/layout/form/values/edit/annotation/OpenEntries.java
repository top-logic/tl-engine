/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values.edit.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.top_logic.basic.config.annotation.TagName;

/**
 * States that the entries of a collection property are short: each consists of a few fields that
 * are read together.
 *
 * <p>
 * The configuration form of the React UI displays every entry of an annotated list, array or map
 * property open, and the entry cannot be closed. The key of an entry is displayed with its label
 * in front of it, so that an entry reads as a row of labelled fields. Without the annotation, an
 * entry is a group that is closed when the form is opened and that is headed by its key or title
 * alone.
 * </p>
 *
 * <p>
 * The classic UI displays an annotated property like one without the annotation.
 * </p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@TagName("open-entries")
public @interface OpenEntries {

	// Pure marker.

}
