/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.knowledge.service.db2.DeleteChecker;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.model.annotate.persistency.TLDeleteConstraints;
import com.top_logic.tool.execution.DeleteVetoDisabledRule;
import com.top_logic.tool.execution.ExecutableState;

/**
 * Decides for many objects one after another whether they can be deleted, e.g. for each row of a
 * table.
 *
 * <p>
 * The decision is {@link DeleteVetoDisabledRule#deletability(Object)}. Creating the
 * {@link TLDeleteConstraints} of a type is expensive compared to checking one object, since a script
 * is compiled. Therefore, all decisions of an interaction share a {@link DeleteChecker}.
 * </p>
 */
public class DeleteVetoCheck {

	/** The checker shared in the current interaction, {@code null} if there is none yet. */
	private DeleteChecker _checker;

	/**
	 * Whether the given object, or each object of the given collection, can be deleted, see
	 * {@link DeleteVetoDisabledRule#deletability(Object)}.
	 */
	public ExecutableState deletability(Object model) {
		return DeleteVetoDisabledRule.deletability(checker(), model);
	}

	private DeleteChecker checker() {
		DeleteChecker checker = _checker;
		if (checker == null) {
			checker = new DeleteChecker();
			if (DeliveryScope.isOpen()) {
				_checker = checker;
				DeliveryScope.afterInteraction(this::modelChanged);
			}
		}
		return checker;
	}

	/**
	 * Creates the constraints anew for the next decision, since the model declaring them may have
	 * changed.
	 */
	public void modelChanged() {
		_checker = null;
	}

}
