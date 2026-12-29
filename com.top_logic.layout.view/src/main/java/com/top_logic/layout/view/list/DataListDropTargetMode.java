/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.layout.view.dnd.DropArguments;
import com.top_logic.layout.view.dnd.DropConfig;
import com.top_logic.layout.view.dnd.DropSignature;

/**
 * What a declared drop of a {@link DataListElement} targets: the list as a whole, or a single row of
 * it.
 *
 * @see DataListDropOperationConfig#getTarget()
 */
public enum DataListDropTargetMode implements ExternallyNamed {

	/**
	 * The list as a whole is the target.
	 *
	 * <p>
	 * A drop anywhere on the list applies, also on its header and where it is empty. The reference
	 * {@value DropArguments#TARGET} holds no value.
	 * </p>
	 */
	LIST("list", DropSignature.CONTROL),

	/**
	 * A single row is the target.
	 *
	 * <p>
	 * A drop applies to the row it was made on; a drop beside the rows applies to nothing. The row
	 * object is the reference {@value DropArguments#TARGET} (renamed with
	 * {@value DropConfig#TARGET_AS}), which the drop's {@value DropConfig#REFUSE_IF} and action chain
	 * see as a variable beside what is dropped, and which the optional
	 * {@value DropConfig#TARGET_CHANNEL} receives as well.
	 * </p>
	 */
	ROW("row", DropSignature.ONTO);

	private final String _externalName;

	private final DropSignature _signature;

	private DataListDropTargetMode(String externalName, DropSignature signature) {
		_externalName = externalName;
		_signature = signature;
	}

	/**
	 * The {@link DropSignature} a drop of this target is applied with.
	 */
	public DropSignature signature() {
		return _signature;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

}
