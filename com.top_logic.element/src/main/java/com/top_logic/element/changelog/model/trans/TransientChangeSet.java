/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.changelog.model.trans;

import java.util.Collection;
import java.util.Set;
import java.util.function.Consumer;

import com.top_logic.basic.Logger;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.changelog.model.TlChangelogFactory;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.TransientTLObjectImpl;

/**
 * Transient {@link ChangeSet}.
 */
public class TransientChangeSet extends TransientTLObjectImpl implements ChangeSet {

	private Consumer<? super TransientChangeSet> _initializer;

	private Collection<String> _uninitialized;

	/** 
	 * Creates a {@link TransientChangeSet}.
	 */
	public TransientChangeSet() {
		this(null);
	}

	/**
	 * Creates a {@link TransientChangeSet}.
	 * 
	 * @param initializer
	 *        Initializer for this {@link ChangeSet}. The initializer is called when one of the
	 *        attributes in <code>uninitialized</code> is accessed. It is called at most once: if it
	 *        fails, the failure is logged and this {@link ChangeSet} is marked as
	 *        {@link #getIncomplete() incomplete}. If {@value #INCOMPLETE_ATTR} is not among the
	 *        attributes in <code>uninitialized</code>, the mark is therefore only reliable after the
	 *        {@link #getChanges() changes} have been accessed.
	 * @param uninitialized
	 *        Names of the attributes whose access triggers the initializer call.
	 */
	public TransientChangeSet(Consumer<? super TransientChangeSet> initializer, String... uninitialized) {
		super(TlChangelogFactory.getChangeSetType(), null);
		_initializer = initializer;
		_uninitialized = Set.of(uninitialized);
		setIncomplete(false);
	}

	/**
	 * {@link Consumer} that is called at the first call to {@link #tValue(TLStructuredTypePart)}.
	 * 
	 * @return May be <code>null</code>, either when the {@link ChangeSet} has no initializer or was
	 *         already initialized.
	 */
	public Consumer<? super TransientChangeSet> initializer() {
		return _initializer;
	}

	@Override
	public Object tValue(TLStructuredTypePart part) {
		Consumer<? super TransientChangeSet> initializer = initializer();
		if (initializer != null && _uninitialized.contains(part.getName())) {
			// Ensure no stack overflow, when the initializer calls this method.
			_initializer = null;
			try {
				initializer.accept(this);
			} catch (RuntimeException ex) {
				/* No further attempt: the initializer may have consumed a part of its input, and
				 * would deliver the rest as if it were complete. */
				Logger.error("Cannot determine the changes of revision '" + getRevision() + "'.", ex,
					TransientChangeSet.class);
				setIncomplete(true);
			}
		}
		return super.tValue(part);
	}

}
