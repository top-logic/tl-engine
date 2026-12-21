/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.impl;

import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;

/**
 * A transient {@link TLModel} whose modules lie over a base model.
 *
 * <p>
 * A module created in the overlay belongs to the overlay alone: it is not entered into the base
 * model, and it is not visible to anyone working with the base model. A module the overlay does
 * not contain is looked up in the base model, so the types of the overlay may refer to the types
 * of the base model, e.g. as type of an attribute.
 * </p>
 *
 * <p>
 * {@link #getModules()} lists only the modules of the overlay itself.
 * </p>
 */
public class TLOverlayModel extends TLModelImpl {

	private final TLModel _base;

	/**
	 * Creates a {@link TLOverlayModel}.
	 *
	 * @param base
	 *        The model whose modules are visible through the overlay.
	 */
	public TLOverlayModel(TLModel base) {
		_base = base;
	}

	/**
	 * The model whose modules are visible through this overlay.
	 */
	public TLModel getBase() {
		return _base;
	}

	@Override
	public TLModule getModule(String name) {
		TLModule result = super.getModule(name);
		if (result != null) {
			return result;
		}
		return _base.getModule(name);
	}

}
