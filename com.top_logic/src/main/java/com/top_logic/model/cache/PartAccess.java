/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.cache;

import com.top_logic.model.StorageDetail;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Description of how a {@link TLStructuredTypePart} is accessed on objects of a certain type.
 * 
 * <p>
 * An instance is valid for one state of the model and may be shared by all threads that see this
 * state.
 * </p>
 * 
 * @see TLModelOperations#getPartAccess(TLStructuredType, TLStructuredTypePart)
 */
public final class PartAccess {

	private final TLStructuredTypePart _part;

	private final boolean _valid;

	/** Computed on first access, see {@link #getStorage()}. */
	private volatile StorageDetail _storage;

	/**
	 * Creates a {@link PartAccess}.
	 * 
	 * @param part
	 *        See {@link #getPart()}.
	 * @param valid
	 *        See {@link #isValid()}.
	 */
	PartAccess(TLStructuredTypePart part, boolean valid) {
		_part = part;
		_valid = valid;
	}

	/**
	 * The part of the object's type to use, or <code>null</code>, if the accessed part does not
	 * belong to that type.
	 * 
	 * @see TLModelOperations#resolvePart(TLStructuredType, TLStructuredTypePart)
	 */
	public TLStructuredTypePart getPart() {
		return _part;
	}

	/**
	 * Whether the accessed part exists, i.e. was not deleted.
	 */
	public boolean isValid() {
		return _valid;
	}

	/**
	 * The {@link TLStructuredTypePart#getStorageImplementation() storage} of {@link #getPart()}.
	 * 
	 * <p>
	 * Must not be called, if there is no {@link #getPart()}.
	 * </p>
	 * 
	 * @implNote Not computed in advance, because creating a storage may itself access the model. When
	 *           several threads compute the value at the same time, all results are equivalent.
	 */
	public StorageDetail getStorage() {
		StorageDetail storage = _storage;
		if (storage == null) {
			storage = _part.getStorageImplementation();
			_storage = storage;
		}
		return storage;
	}

}
