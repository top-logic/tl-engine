/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.form.constraint.MandatoryConstraintCheck;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLConstraints;
import com.top_logic.model.annotate.TLRange;
import com.top_logic.model.annotate.TLSize;
import com.top_logic.model.annotate.TLValueCount;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.tools.I18NConstants;
import com.top_logic.ai.core.tools.refusal.ApplicationRefusals;
import com.top_logic.ai.core.tools.refusal.messages.Reason;
import com.top_logic.util.model.ModelService;
import com.top_logic.util.model.check.InstanceCheck;

/**
 * The model's constraints on one object, asked before the turn commits.
 *
 * <p>
 * <b>The engine decides; this only asks earlier.</b> {@link ModelService} is a commit checker: it
 * vetoes a commit in which an object violates a mandatory attribute, a {@link TLSize}, a
 * {@link TLRange}, a {@link TLValueCount} or a {@link TLConstraints} error check. That veto stays the authority. But it
 * arrives at the end of the turn and reaches the model as a framework notice after the tool already
 * said "done". Asking the same questions inside the tool, after the handlers of the model have reacted
 * to the change, lets the tool refuse the change itself and say which attribute is wrong.
 * </p>
 *
 * <p>
 * The checks are assembled by {@link ModelService} itself and run without security checks, as in the
 * commit, so the two cannot disagree about which constraints exist and what they see.
 * </p>
 *
 * <p>
 * The message of a constraint may contain values. It is therefore passed on only for an attribute the
 * user may read, and only as the constraint gives it with the rights of the user. Where it finds no
 * problem with these rights, or the user may not read the attribute, the violation is reported
 * without the message.
 * </p>
 */
final class ObjectConstraints {

	private ObjectConstraints() {
		// Static utility.
	}

	/**
	 * Every constraint the given object violates, each with the name of its attribute and, if the
	 * user may see it, the application's validation message in the language of the run's user.
	 *
	 * @param security
	 *        The rights of the user the problems are reported to.
	 * @return The problems; empty if the commit would accept the object.
	 */
	static List<Reason> violations(TLObject object, ModelSecurity security) {
		List<Reason> result = new ArrayList<>();
		TLStructuredType type = object.tType();
		if (type == null) {
			return result;
		}
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (part.isDerived()) {
				continue;
			}
			for (InstanceCheck check : checks(part)) {
				if (!isViolated(check, object)) {
					continue;
				}
				List<ResKey> problems = security.canDiscover(object) && security.canRead(object, part)
					? visibleProblems(check, object)
					: List.of();
				if (problems.isEmpty()) {
					problems = List.of(I18NConstants.ERROR_HIDDEN_RULE_VIOLATED);
				}
				for (ResKey problem : problems) {
					// The engine's sentence names the attribute by its label; the model writes the
					// name, so the name is given beside it.
					result.add(ApplicationRefusals.reason(problem).setAttribute(part.getName()));
				}
			}
		}
		return result;
	}

	/**
	 * The mandatory attributes of the given object that are empty, without those that the user may not
	 * read.
	 */
	static List<TLStructuredTypePart> missing(TLObject object, ModelSecurity security) {
		if (object.tType() == null || !security.canDiscover(object)) {
			return List.of();
		}
		return object.tType().getAllParts().stream()
			.map(TLStructuredTypePart.class::cast)
			.filter(part -> part.isMandatory() && !part.isDerived() && security.canRead(object, part))
			.filter(part -> MandatoryConstraintCheck.INSTANCE.checkValue(object.tValue(part)) != null)
			.toList();
	}

	/**
	 * Whether the commit would refuse the object for the given check: The check finds a problem or
	 * fails.
	 */
	private static boolean isViolated(InstanceCheck check, TLObject object) {
		try {
			return !ThreadContext.withoutSecurityChecks(() -> problems(check, object)).isEmpty();
		} catch (RuntimeException ex) {
			Logger.error("A constraint of the model failed for " + object.tId() + ".", ex, ObjectConstraints.class);
			return true;
		}
	}

	/** The problems the given check finds with the rights of the current user. */
	private static List<ResKey> visibleProblems(InstanceCheck check, TLObject object) {
		try {
			return problems(check, object);
		} catch (RuntimeException ex) {
			// Reported without the message.
			return List.of();
		}
	}

	private static List<ResKey> problems(InstanceCheck check, TLObject object) {
		List<ResKey> problems = new ArrayList<>();
		check.check(problems::add, object);
		return problems;
	}

	/**
	 * The checks a commit performs for one attribute, see
	 * {@link ModelService#addChecks(List, TLStructuredTypePart)}.
	 */
	private static List<InstanceCheck> checks(TLStructuredTypePart part) {
		List<InstanceCheck> checks = new ArrayList<>();
		ModelService.addChecks(checks, part);
		return checks;
	}
}
