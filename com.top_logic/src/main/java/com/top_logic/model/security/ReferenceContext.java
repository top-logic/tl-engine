/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.security;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

import com.top_logic.dob.meta.MOReference.HistoryType;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;

/**
 * References that have the same known target on all objects a question is about.
 *
 * <p>
 * An example are the objects matching a filter that requires a reference to be equal to a certain
 * object. A role or an access parent that leads over such a reference leads all these objects to the
 * same target.
 * </p>
 *
 * @see ModelAccessRights#getAccessScope(com.top_logic.knowledge.wrap.person.Person, TLClass,
 *      com.top_logic.tool.boundsec.BoundCommandGroup, ReferenceContext)
 */
public final class ReferenceContext {

	/** {@link ReferenceContext} without known targets. */
	public static final ReferenceContext NONE = new ReferenceContext(Map.of(), null);

	private final Map<TLReference, TLObject> _targets;

	/** See {@link #answerOnce(Object, BooleanSupplier)}, <code>null</code> to keep no answers. */
	private final Map<Object, Boolean> _answers;

	private ReferenceContext(Map<TLReference, TLObject> targets, Map<Object, Boolean> answers) {
		_targets = targets;
		_answers = answers;
	}

	/**
	 * Creates a {@link ReferenceContext} without known targets for all questions about the rights asked
	 * during a single evaluation, e.g. the execution of a query.
	 *
	 * <p>
	 * The result must not be used longer than for this evaluation, and by a single thread only, since it
	 * {@link #answerOnce(Object, BooleanSupplier) keeps answers}.
	 * </p>
	 */
	public static ReferenceContext forEvaluation() {
		return new ReferenceContext(Map.of(), new HashMap<>());
	}

	/**
	 * The context without known targets for the same evaluation.
	 */
	public ReferenceContext withoutTargets() {
		return new ReferenceContext(Map.of(), _answers);
	}

	/**
	 * Answers a question whose answer is the same for all types, attributes and operations.
	 *
	 * <p>
	 * In a context created {@link #forEvaluation() for an evaluation}, and in each one derived from it,
	 * the answer is computed only once. Otherwise, it is computed for each call.
	 * </p>
	 *
	 * @param question
	 *        Identifies the question.
	 * @param answer
	 *        Computes the answer.
	 */
	public boolean answerOnce(Object question, BooleanSupplier answer) {
		if (_answers == null) {
			return answer.getAsBoolean();
		}
		Boolean known = _answers.get(question);
		if (known == null) {
			known = Boolean.valueOf(answer.getAsBoolean());
			_answers.put(question, known);
		}
		return known.booleanValue();
	}

	/**
	 * This {@link ReferenceContext}, in which additionally the given reference leads to the given
	 * target.
	 *
	 * <p>
	 * Only a single-valued reference to a current object is accepted. Any other reference is not
	 * recorded: its target remains unknown.
	 * </p>
	 *
	 * @param reference
	 *        The reference with a known target.
	 * @param target
	 *        The committed current object the reference points to on all objects.
	 */
	public ReferenceContext with(TLReference reference, TLObject target) {
		if (reference.isMultiple() || reference.getHistoryType() != HistoryType.CURRENT) {
			return this;
		}
		if (!SecurityConfigurationService.isCommitted(target) || !target.tValid()
			|| !WrapperHistoryUtils.isCurrent(target)) {
			return this;
		}
		Map<TLReference, TLObject> targets = new HashMap<>(_targets);
		targets.putIfAbsent(reference, target);
		return new ReferenceContext(targets, _answers);
	}

	/**
	 * The target of the given reference on all objects of the given type.
	 *
	 * @param type
	 *        The concrete type of the objects.
	 * @param reference
	 *        The reference, as defined or overridden in the type or one of its generalizations.
	 * @return <code>null</code>, if the target is not known.
	 */
	public TLObject getTarget(TLClass type, TLReference reference) {
		if (_targets.isEmpty()) {
			return null;
		}
		TLStructuredTypePart part = partOf(type, reference);
		if (part == null) {
			return null;
		}
		for (Map.Entry<TLReference, TLObject> entry : _targets.entrySet()) {
			if (part.equals(partOf(type, entry.getKey()))) {
				return entry.getValue();
			}
		}
		return null;
	}

	/**
	 * The part holding the value of the given reference on the objects of the given type,
	 * <code>null</code>, if these objects do not have the reference.
	 */
	private static TLStructuredTypePart partOf(TLClass type, TLReference reference) {
		if (!TLModelUtil.isGeneralization(reference.getOwner(), type)) {
			return null;
		}
		return type.getPart(reference.getName());
	}

}
