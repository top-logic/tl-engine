/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.List;

import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.model.TLStructuredTypePart;

/**
 * What the {@link UsageRecord}s of an hour are told apart by when they are summed.
 *
 * @see UsageSum#read(UsageSelection, java.util.Date, java.util.Date, java.util.Set)
 */
public enum UsageCharacteristic {

	/** The account, and the name it had when the usage was recorded. */
	ACCOUNT(UsageRecord.ACCOUNT_ATTR, UsageRecord.ACCOUNT_NAME_ATTR),

	/** The agent that made the requests. */
	AGENT(UsageRecord.AGENT_ATTR),

	/** The provider that served the model. */
	PROVIDER(UsageRecord.PROVIDER_ATTR),

	/** The model that answered. */
	MODEL(UsageRecord.MODEL_ATTR),

	/** What the requests were made for. */
	PURPOSE(UsageRecord.PURPOSE_ATTR);

	private final List<String> _attributes;

	UsageCharacteristic(String... attributes) {
		_attributes = List.of(attributes);
	}

	/** The names of the attributes of {@link UsageRecord} that state the characteristic. */
	List<String> attributeNames() {
		return _attributes;
	}

	/** The attributes of {@link UsageRecord} that state the characteristic. */
	public List<TLStructuredTypePart> attributes() {
		return _attributes.stream().map(TlAiExecutionFactory.getUsageRecordType()::getPart).toList();
	}

}
