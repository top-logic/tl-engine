/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.html;

import java.io.IOException;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;

/**
 * {@link HTMLFragment} closing an element opened by a {@link TagMacro}.
 *
 * @param tag
 *        The name of the element.
 */
public record EndTagFragment(String tag) implements HTMLFragment {

	@Override
	public void write(DisplayContext context, TagWriter out) throws IOException {
		out.endTag(tag);
	}

	@Override
	public String toString() {
		return "</" + tag + ">";
	}

}
