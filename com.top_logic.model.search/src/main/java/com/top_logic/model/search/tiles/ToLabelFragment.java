/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.tiles;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.layout.Renderer;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.provider.LabelProviderService;

/**
 * {@link ValueConverter} converting a script value to the {@link HTMLFragment} displaying it.
 *
 * <p>
 * The value is displayed with the {@link Renderer} the {@link LabelProviderService} provides for
 * it. For <code>null</code>, nothing is displayed.
 * </p>
 *
 * @see ScriptConversion
 */
public final class ToLabelFragment implements ValueConverter {

	/** Singleton {@link ToLabelFragment} instance. */
	public static final ToLabelFragment INSTANCE = new ToLabelFragment();

	private ToLabelFragment() {
		// Singleton constructor.
	}

	@Override
	public HTMLFragment fromScript(Object scriptValue) {
		if (scriptValue == null) {
			return Fragments.empty();
		}
		return rendered(scriptValue);
	}

	private static <T> HTMLFragment rendered(T value) {
		Renderer<? super T> renderer = LabelProviderService.getInstance().getRenderer(value);
		return Fragments.rendered(renderer, value);
	}

}
