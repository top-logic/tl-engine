/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.engine;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.bpe.bpml.model.Lane;
import com.top_logic.bpe.bpml.model.ManualTask;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.TlBpeBpmlFactory;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.util.Pointer;

/**
 * {@link ConstraintCheck} that warns about a workflow step whose actors cannot hold its
 * {@link ManualTask#getActorRoles() actor roles}.
 *
 * <p>
 * The roles of a step are computed by role rules (see {@link StepRoleRuleContributor}), which
 * follow the actor groups and the actor function of the step's lane. The check reports the
 * {@link StepRoleRuleContributor#problems(ManualTask) problems} of a step: a step with roles in a
 * lane without actors, or with an actor function that cannot serve as path of a role rule. Such a
 * step gives no roles through the failing path. The check is a {@link ConstraintType#WARNING
 * warning}: the workflow is stored and imported as it is, so that it can be corrected afterwards.
 * </p>
 *
 * <p>
 * Annotated to the actor roles of a step, the check examines the step. Annotated to the actor
 * groups or the actor function of a lane, it examines the steps of the lane, so that the lane shows
 * the problems of its steps.
 * </p>
 */
public class StepRolesConstraint extends AbstractConfiguredInstance<StepRolesConstraint.Config>
		implements ConstraintCheck {

	/**
	 * Configuration of a {@link StepRolesConstraint}.
	 */
	public interface Config extends PolymorphicConfiguration<StepRolesConstraint> {
		// No properties.
	}

	/**
	 * Creates a {@link StepRolesConstraint} from configuration.
	 */
	public StepRolesConstraint(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		return steps(object)
			.map(StepRoleRuleContributor::problems)
			.flatMap(List::stream)
			.findFirst()
			.orElse(null);
	}

	@Override
	public ConstraintType type() {
		return ConstraintType.WARNING;
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		if (object instanceof ManualTask task) {
			Lane lane = task.getLane();
			if (lane != null) {
				trace.add(Pointer.create(lane, TlBpeBpmlFactory.getActorGroupsLaneSetAttr()));
				trace.add(Pointer.create(lane, TlBpeBpmlFactory.getActorRuleLaneSetAttr()));
			}
		} else if (object instanceof Lane) {
			steps(object)
				.forEach(step -> trace.add(Pointer.create(step, TlBpeBpmlFactory.getActorRolesManualTaskAttr())));
		}
	}

	/**
	 * The steps the check examines for the given object.
	 */
	private static Stream<ManualTask> steps(TLObject object) {
		if (object instanceof ManualTask task) {
			return Stream.of(task);
		}
		if (object instanceof Lane lane) {
			return lane.getNodes().stream()
				.filter(ManualTask.class::isInstance)
				.map(ManualTask.class::cast)
				.sorted(Comparator.comparing(Node::getName, Comparator.nullsFirst(Comparator.naturalOrder())));
		}
		return Stream.empty();
	}

}
