/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.db2.DeleteChecker;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.persistency.TLDeleteConstraints;
import com.top_logic.model.form.TracingScope;
import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * {@link ExecutabilityCheck} disabling a command whose model must not be deleted.
 *
 * @see #deletability(Object)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class DeleteVetoDisabledRule implements ExecutabilityCheck {

	/**
	 * Singleton {@link DeleteVetoDisabledRule} instance.
	 */
	public static final DeleteVetoDisabledRule INSTANCE = new DeleteVetoDisabledRule();

	private DeleteVetoDisabledRule() {
		// Singleton constructor.
	}

	@Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> someValues) {
		return deletability(model);
	}

	/**
	 * Whether the given object, or each object of the given collection, can be deleted.
	 *
	 * <p>
	 * An object cannot be deleted, if it {@link TLObject#tDeleteVeto() vetoes} its deletion, or if one
	 * of the {@link TLDeleteConstraints} annotated to its type does. This is what a commit deleting
	 * the object checks for the object itself. The constraints of the parts deleted with it are not
	 * considered.
	 * </p>
	 *
	 * <p>
	 * If the check itself fails, the problem is logged and deleting is reported as not possible.
	 * </p>
	 *
	 * @param model
	 *        The object or the collection of objects to delete. The object edited in a form stands for
	 *        the stored one. A value that is no object, and an object already deleted, is nothing to
	 *        check.
	 * @return {@link ExecutableState#EXECUTABLE}, or a disabled state giving the reason of the first
	 *         object that cannot be deleted. Among several objects, the reason
	 *         {@link I18NConstants#ERROR_DELETE_REFUSED__OBJECT_REASON names} that object.
	 */
	public static ExecutableState deletability(Object model) {
		return deletability(new DeleteChecker(), model);
	}

	/**
	 * Variant of {@link #deletability(Object)} for deciding about many models one after another,
	 * e.g. about each row of a table.
	 *
	 * @param checker
	 *        The checker used for all of these models, so that the constraints of a type are created
	 *        only once.
	 * @param model
	 *        See {@link #deletability(Object)}.
	 */
	public static ExecutableState deletability(DeleteChecker checker, Object model) {
		List<TLObject> objects = objects(model);
		if (objects.isEmpty()) {
			return ExecutableState.EXECUTABLE;
		}
		// The stored values decide, as in the commit, also where the display is computed with the
		// values currently edited.
		TracingScope outer = TracingScope.current();
		try (TracingScope stored = TracingScope.open(outer == null ? null : outer.getTrace(), null)) {
			for (TLObject object : objects) {
				Optional<ResKey> veto = checker.findVeto(object);
				if (veto.isPresent()) {
					ResKey reason = objects.size() == 1 ? veto.get()
						: I18NConstants.ERROR_DELETE_REFUSED__OBJECT_REASON.fill(object, veto.get());
					return ExecutableState.createDisabledState(reason);
				}
			}
			return ExecutableState.EXECUTABLE;
		} catch (RuntimeException ex) {
			Logger.error("Checking whether an object can be deleted failed.", ex, DeleteVetoDisabledRule.class);
			return ExecutableState.createDisabledState(I18NConstants.ERROR_DELETE_CHECK_FAILED);
		}
	}

	private static List<TLObject> objects(Object model) {
		Collection<?> elements = model instanceof Collection<?> collection ? collection : Collections.singletonList(model);
		List<TLObject> result = new ArrayList<>();
		for (Object element : elements) {
			if (element instanceof TLObject object) {
				TLObject edited = TLFormObjectBase.editedObject(object);
				if (edited.tValid()) {
					result.add(edited);
				}
			}
		}
		return result;
	}

}
