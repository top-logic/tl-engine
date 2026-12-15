/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.basic.config.constraint.algorithm.ValueConstraint;
import com.top_logic.basic.util.ResKey;

/**
 * Constraint that reports a {@link ModelRef} the running {@link LLMProviderService} cannot
 * {@link LLMProviderService#resolve(ModelRef) resolve}.
 *
 * <p>
 * The editor counterpart of the refusals that stop the services from starting: a model two
 * providers expose referenced without a provider, and a provider that does not expose the model.
 * Reported here, with the references that would resolve, so that an administrator sees the problem
 * in the form rather than in a failed restart.
 * </p>
 *
 * <p>
 * The check runs against the <em>running</em> service, so a model added to a provider in the same,
 * unsaved edit is not yet known to it. A reference to a model no running provider exposes is left
 * unreported rather than falsely rejected - the start-up refusal remains the authority.
 * </p>
 */
public class ModelRefConstraint extends ValueConstraint<ModelRef> {

	/** */
	@SuppressWarnings("unused")
	public ModelRefConstraint() {
		super(ModelRef.class);
	}

	@Override
	protected void checkValue(PropertyModel<ModelRef> propertyModel) {
		ModelRef ref = propertyModel.getValue();
		LLMProviderService service = LLMProviderService.getInstance();
		if (ref == null || service == null) {
			return;
		}
		if (service.getProvidersOf(ref.model()).isEmpty() && service.getProvidersOf(ref.toString()).isEmpty()) {
			// The model is unknown to the running service - not this constraint's business.
			return;
		}
		ResKey refusal = service.refusal(ref);
		if (refusal != null) {
			propertyModel.setProblemDescription(refusal);
		}
	}
}
