/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.changelog;

import com.top_logic.layout.AbstractResourceProvider;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.util.Resources;

/**
 * {@link ResourceProvider} describing an {@link UnreadableValue} by its
 * {@link UnreadableValue#getReason() reason}.
 */
public class UnreadableValueResourceProvider extends AbstractResourceProvider {

	@Override
	public String getLabel(Object object) {
		if (object instanceof UnreadableValue unreadable) {
			return Resources.getInstance()
				.getString(I18NConstants.UNREADABLE_VALUE__REASON.fill(unreadable.getReason()));
		}
		return super.getLabel(object);
	}

}
