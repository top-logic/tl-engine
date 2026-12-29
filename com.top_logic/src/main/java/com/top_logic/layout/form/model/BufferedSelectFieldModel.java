/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.model;

import java.util.List;

/**
 * A {@link SelectFieldModel} holding a value of its own, chosen from the options of another
 * {@link SelectFieldModel}.
 *
 * <p>
 * The value is kept apart from the {@link #getOrigin() origin}: a control editing this model
 * changes nothing of the origin until the value is written back to it. The options, whether
 * several of them are chosen, and the notification of changes of the options are those of the
 * origin, so the buffer offers what the origin offers, also when its options change.
 * </p>
 *
 * @see FieldModel#createBuffer(Object)
 */
public class BufferedSelectFieldModel extends AbstractFieldModel implements SelectFieldModel {

	private final SelectFieldModel _origin;

	/**
	 * Creates a {@link BufferedSelectFieldModel}.
	 *
	 * @param origin
	 *        The model offering the options, see {@link #getOrigin()}.
	 * @param value
	 *        The value the buffer starts with.
	 */
	public BufferedSelectFieldModel(SelectFieldModel origin, Object value) {
		super(value);
		_origin = origin;
	}

	/**
	 * The model whose options this buffer offers.
	 */
	public SelectFieldModel getOrigin() {
		return _origin;
	}

	@Override
	public List<?> getOptions() {
		return _origin.getOptions();
	}

	@Override
	public boolean isMultiple() {
		return _origin.isMultiple();
	}

	@Override
	public void setOptions(List<?> options) {
		_origin.setOptions(options);
	}

	@Override
	public void addOptionsListener(SelectOptionsListener listener) {
		_origin.addOptionsListener(listener);
	}

	@Override
	public void removeOptionsListener(SelectOptionsListener listener) {
		_origin.removeOptionsListener(listener);
	}

	/**
	 * A buffer offering the options of the {@link #getOrigin() origin}.
	 */
	@Override
	public AbstractFieldModel createBuffer(Object value) {
		return _origin.createBuffer(value);
	}

}
