/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.gui;

import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.LayoutContext;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.mig.html.DefaultResourceProvider;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.util.Resources;

/**
 * {@link ResourceProvider} base class for {@link TLObject}s.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class AbstractTLItemResourceProvider extends DefaultResourceProvider {

	/**
	 * The link showing the object in the window of the given interaction.
	 * 
	 * @see LayoutContext#getObjectLink(DisplayContext, Object)
	 */
	@Override
	public String getLink(DisplayContext context, Object anObject) {
		LayoutContext window = context.getLayoutContext();
		return window == null ? null : window.getObjectLink(context, anObject);
	}

	/**
	 * Same as {@link #getLabel(Object)}.
	 */
	public static String getMetaElementLabel(TLType type) {
		return Resources.getInstance().getString(TLModelNamingConvention.getTypeLabelKey(type));
	}

}
