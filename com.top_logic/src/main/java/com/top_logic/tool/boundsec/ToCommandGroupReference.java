/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec;

import com.top_logic.layout.form.values.edit.OptionMapping;

/**
 * {@link OptionMapping} that translates between {@link BoundCommandGroup}s and
 * {@link CommandGroupReference}s.
 */
public class ToCommandGroupReference implements OptionMapping {

	@Override
	public Object toSelection(Object option) {
		if (option == null) {
			return null;
		}
		return new CommandGroupReference(((BoundCommandGroup) option).getID());
	}

	@Override
	public Object asOption(Iterable<?> allOptions, Object selection) {
		return selection == null ? null : ((CommandGroupReference) selection).resolve();
	}

}
