/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.form.constraint.UniqueConstraint;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * {@link UniqueConstraint} recording the objects it checks, each check being at most one search in
 * the database per table.
 */
public class CountingUniqueConstraint extends UniqueConstraint {

	private static final List<TLObject> CHECKED = new ArrayList<>();

	/**
	 * Creates a {@link CountingUniqueConstraint} from configuration.
	 */
	@CalledByReflection
	public CountingUniqueConstraint(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		CHECKED.add(object);
		return super.check(object, attribute);
	}

	/**
	 * The objects checked while the given action runs, in the order of the checks.
	 */
	static List<TLObject> checkedBy(Runnable action) {
		CHECKED.clear();
		action.run();
		return List.copyOf(CHECKED);
	}

}
