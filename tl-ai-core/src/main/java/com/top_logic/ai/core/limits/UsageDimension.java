/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.List;

import com.top_logic.basic.config.CommaSeparatedEnum;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.func.Function0;

/**
 * What a {@link ScopedUsageLimit} may count separately.
 */
public enum UsageDimension implements ExternallyNamed {

	/** Each account has the ceiling for itself. */
	ACCOUNT("account"),

	/** Each agent has the ceiling for itself. */
	AGENT("agent"),

	/** Each model has the ceiling for itself. */
	MODEL("model"),

	;

	private final String _externalName;

	UsageDimension(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

	/**
	 * Format of a comma-separated list of {@link UsageDimension}s in a configuration, e.g.
	 * {@code account,model}.
	 */
	public static class ListFormat extends CommaSeparatedEnum<UsageDimension> {

		/** Sole instance of {@link ListFormat}. */
		public static final ListFormat INSTANCE = new ListFormat();

		private ListFormat() {
			super(UsageDimension.class);
		}
	}

	/** Offers all {@link UsageDimension}s for selection. */
	public static class All extends Function0<List<UsageDimension>> {
		@Override
		public List<UsageDimension> apply() {
			return List.of(values());
		}
	}

}
