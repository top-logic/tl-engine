/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.event;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.top_logic.dob.DataObjectException;

/**
 * Chain of multiple {@link Modification}s.
 * 
 * <p>
 * {@link #andThen(Modification)} does not change this chain but creates a new one, like for all
 * other {@link Modification}s. A chain is built up with {@link #addModification(Modification)}
 * before it is handed out.
 * </p>
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class ModificationChain implements Modification {

	private final List<Modification> _modifications;

	/**
	 * Creates a new {@link ModificationChain}.
	 */
	public ModificationChain() {
		_modifications = new ArrayList<>();
	}

	@Override
	public void execute() throws DataObjectException {
		for (int i = 0, size = _modifications.size(); i < size; i++) {
			_modifications.get(i).execute();
		}
	}

	/**
	 * Adds the given {@link Modification} to the modifications to execute.
	 * 
	 * <p>
	 * The modifications of a given {@link ModificationChain} are added one by one, so that the
	 * chain stays flat.
	 * </p>
	 */
	public void addModification(Modification modification) {
		if (modification instanceof ModificationChain chain) {
			_modifications.addAll(chain._modifications);
		} else {
			_modifications.add(Objects.requireNonNull(modification));
		}
	}

	@Override
	public Modification andThen(Modification after) {
		Objects.requireNonNull(after);
		if (after == NONE) {
			return this;
		}
		ModificationChain result = new ModificationChain();
		result._modifications.addAll(_modifications);
		result.addModification(after);
		return result;
	}

}
