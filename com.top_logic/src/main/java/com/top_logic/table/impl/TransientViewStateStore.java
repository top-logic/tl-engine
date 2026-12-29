/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table.impl;

import java.util.HashMap;
import java.util.Map;

import com.top_logic.table.FilterCodec;
import com.top_logic.table.TableId;
import com.top_logic.table.TableView;
import com.top_logic.table.TableViewState;
import com.top_logic.table.ViewStateStore;

/**
 * A {@link ViewStateStore} keeping the view states in memory, as long as the store itself is
 * referenced.
 *
 * <p>
 * A control replacing its {@link TableView} by another one over the same rows - with other columns,
 * for instance - hands the choices of the user from the one to the other through a store of its own.
 * The states are kept in the form {@link TableViewStateCodec} defines, so that a view restores from
 * this store exactly what it restores from a persistent one.
 * </p>
 */
public class TransientViewStateStore implements ViewStateStore {

	private final Map<TableId, Map<String, Object>> _states = new HashMap<>();

	@Override
	public TableViewState load(TableId id, FilterCodec filters) {
		Map<String, Object> json = _states.get(id);
		if (json == null) {
			return null;
		}
		TableViewState result = new TableViewState();
		TableViewStateCodec.readInto(result, json, filters);
		return result;
	}

	@Override
	public void save(TableId id, TableViewState state, FilterCodec filters) {
		_states.put(id, TableViewStateCodec.toJson(state, filters));
	}

	@Override
	public boolean isPersistent() {
		return false;
	}

}
