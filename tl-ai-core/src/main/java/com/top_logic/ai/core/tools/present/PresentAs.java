/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.present;

import com.top_logic.model.TLObject;

/**
 * How a {@link Presentation} shows its objects.
 *
 * <p>
 * The constant names are what the model writes: the {@code present} tool's schema lists them.
 * </p>
 */
public enum PresentAs {

	/** One row per object, with the columns of the objects' type - or one per label of data. */
	TABLE,

	/**
	 * One row per object, with the columns of the objects' type, and below each row the rows of its
	 * children, as a {@link Presentation#children(TLObject) children function} computes them.
	 */
	TREE_TABLE,

	/** One bar, point or slice per object, its label and value computed from the object - or data. */
	CHART,

	/** The fields of exactly one object. */
	FORM;

}
