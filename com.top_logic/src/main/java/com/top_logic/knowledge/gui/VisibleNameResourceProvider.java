/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.gui;

import com.top_logic.basic.util.InvisibleCharacters;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.provider.LabelProviderService;

/**
 * {@link ResourceProvider} for objects named by a text the application does not control, such as one
 * written by a language model or received from another system.
 *
 * <p>
 * The label and the tooltip name the {@link InvisibleCharacters invisible characters} of the text, so
 * that no object can pretend to be another one. Registered for a type in the
 * {@link LabelProviderService}, this holds wherever an object of the type is displayed.
 * </p>
 */
public class VisibleNameResourceProvider extends WrapperResourceProvider {

	/** Singleton {@link VisibleNameResourceProvider} instance. */
	@SuppressWarnings("hiding")
	public static final VisibleNameResourceProvider INSTANCE = new VisibleNameResourceProvider();

	/** Creates a {@link VisibleNameResourceProvider}. */
	protected VisibleNameResourceProvider() {
		super();
	}

	@Override
	public String getLabel(Object object) {
		return InvisibleCharacters.name(super.getLabel(object));
	}

	@Override
	public String getTooltip(Object object) {
		return InvisibleCharacters.name(super.getTooltip(object));
	}

}
