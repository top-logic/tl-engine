/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.LabelProvider;
import com.top_logic.util.Resources;

/**
 * {@link LabelProvider} for the {@link RunInitiator#storedForm() stored form} of a
 * {@link RunInitiator}: the kind in the language of the reader and the name, for example "Scheduled
 * task: DailyEventBriefing" for {@code task:DailyEventBriefing}.
 *
 * <p>
 * The attribute {@code tl.ai.execution:AgentExecution#initiator} keeps the stored form as a string,
 * which a script can filter on. Its annotations ({@code column-info} for a table,
 * {@code field-provider} for a form) show it through this label. A value of an unknown kind is
 * shown as it is.
 * </p>
 */
@FrameworkInternal
public final class RunInitiatorLabelProvider implements LabelProvider {

	/** The singleton instance. */
	public static final RunInitiatorLabelProvider INSTANCE = new RunInitiatorLabelProvider();

	private RunInitiatorLabelProvider() {
		// Singleton.
	}

	@Override
	public String getLabel(Object object) {
		if (object == null) {
			return null;
		}
		String storedForm = object.toString();
		RunInitiator initiator = RunInitiator.parse(storedForm);
		if (initiator == null) {
			return storedForm;
		}
		ResKey kind = ResKey.forEnum(initiator.kind());
		ResKey label = initiator.name() == null ? kind
			: I18NConstants.RUN_INITIATOR__KIND_NAME.fill(kind, initiator.name());
		return Resources.getInstance().getString(label);
	}

}
