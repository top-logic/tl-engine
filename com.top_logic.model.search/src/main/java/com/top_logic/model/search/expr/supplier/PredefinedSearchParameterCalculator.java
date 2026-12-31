/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.supplier;

import static com.top_logic.basic.shared.collection.factory.CollectionFactoryShared.*;

import java.util.List;

import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.model.search.ModelBasedSearch;
import com.top_logic.model.search.ModelBasedSearch.SearchConfig;

/**
 * Calculates the effective {@link PredefinedValue} for a given
 * {@link SearchConfig}.
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public class PredefinedSearchParameterCalculator {

	/**
	 * The {@link PredefinedValue}s offered in the given search.
	 *
	 * @param config
	 *        The configuration with the {@link ModelBasedSearch.Config#getPredefinedParameters() values of
	 *        all searches}.
	 */
	public static List<PredefinedValue.Config> apply(ModelBasedSearch.Config config, SearchConfig searchConfig) {
		List<PredefinedValue.Config> predefinedParameters = list();
		predefinedParameters.addAll(config.getPredefinedParameters());
		for (PredefinedValue.Config disabledParameter : searchConfig.getDisabledPredefinedParameters()) {
			remove(predefinedParameters, disabledParameter);
		}
		predefinedParameters.addAll(searchConfig.getAdditionalPredefinedParameters());
		return predefinedParameters;
	}

	private static void remove(List<PredefinedValue.Config> activeParameters,
			PredefinedValue.Config disabledParameter) {
		int i = 0;
		for (PredefinedValue.Config activeParameter : activeParameters) {
			if (ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(disabledParameter, activeParameter)) {
				activeParameters.remove(i);
				return;
			}
			i += 1;
		}
	}

}
