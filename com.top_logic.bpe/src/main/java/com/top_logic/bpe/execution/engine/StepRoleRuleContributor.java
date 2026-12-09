/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.bpe.bpml.model.Lane;
import com.top_logic.bpe.bpml.model.ManualTask;
import com.top_logic.bpe.bpml.model.Participant;
import com.top_logic.bpe.bpml.model.Process;
import com.top_logic.bpe.bpml.model.TlBpeBpmlFactory;
import com.top_logic.bpe.execution.model.ProcessExecution;
import com.top_logic.bpe.execution.model.TlBpeExecutionFactory;
import com.top_logic.element.boundsec.manager.ElementAccessManager;
import com.top_logic.element.boundsec.manager.RoleRuleContributor;
import com.top_logic.element.boundsec.manager.rule.PathElement;
import com.top_logic.element.boundsec.manager.rule.config.RoleRuleConfig;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.ObjectFunctions;
import com.top_logic.model.search.persistency.attribute.expr.ExprStorageMapping;
import com.top_logic.model.search.rules.PathByExpression;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.Resources;

/**
 * {@link RoleRuleContributor} giving the actors of a {@link ManualTask} its
 * {@link ManualTask#getActorRoles() actor roles} on a {@link ProcessExecution}, while a token of
 * the execution is active at the task.
 *
 * <p>
 * For each role of a task, the contributor delivers an ordinary role rule for the process
 * executions of the task's process (the model type of its {@link Participant}, or
 * {@link ProcessExecution} without one). Its path consists of two steps: the first keeps the
 * execution only if one of its {@link ProcessExecution#getActiveTokens() active tokens} is at the
 * task, the second leads to the actors of the {@link ManualTask#getLane() lane} of the task. Actors
 * given by {@link Lane#getActorGroups() groups} and actors computed by the
 * {@link Lane#getActorRule() actor function} of the lane are delivered by separate rules. The actor
 * function is used as path step unchanged; it must compute accounts or groups, other objects hold
 * no role. A step that cannot give its roles this way is logged, and {@link StepRolesConstraint}
 * shows the problem in the workflow editor.
 * </p>
 *
 * <p>
 * The identifier of a rule is built from the identifiers of the task and the role. A rule therefore
 * keeps its number in the security storage while the task and the role exist, and a workflow that
 * did not change computes nothing when the rules are loaded again. Changes of workflows are
 * announced by {@link WorkflowChangeObserver}.
 * </p>
 *
 * <p>
 * Both steps navigate references only, so the access manager updates the roles of a single
 * execution when its active tokens change. When the actor function navigates references only, a
 * change of the data it reads updates the roles of the executions reaching that data, too.
 * </p>
 *
 * @see #problems(ManualTask)
 */
public class StepRoleRuleContributor implements RoleRuleContributor {

	/**
	 * Configuration of a {@link StepRoleRuleContributor}.
	 */
	public interface Config extends PolymorphicConfiguration<StepRoleRuleContributor> {
		// No properties.
	}

	/**
	 * Prefix of the identifiers of the rules of this contributor.
	 */
	public static final String RULE_ID_PREFIX = "tl-bpe.step:";

	/**
	 * Suffix of the identifier of a rule giving the role to the members of the lane's actor groups.
	 */
	public static final String GROUPS_SUFFIX = ":groups";

	/**
	 * Suffix of the identifier of a rule giving the role to the actors computed by the lane's actor
	 * function.
	 */
	public static final String RULE_SUFFIX = ":rule";

	/**
	 * Separator of the parts of a rule identifier.
	 */
	private static final char ID_SEPARATOR = ':';

	/**
	 * Creates a {@link StepRoleRuleContributor} from configuration.
	 */
	public StepRoleRuleContributor(InstantiationContext context, Config config) {
		// No properties.
	}

	@Override
	public Collection<? extends RoleRuleConfig> getRoleRules() {
		List<ManualTask> tasks = new ArrayList<>(
			MetaElementUtil.getAllInstancesOf(TlBpeBpmlFactory.getManualTaskType(), ManualTask.class));
		tasks.sort(Comparator.comparing(StepRoleRuleContributor::id));

		List<RoleRuleConfig> result = new ArrayList<>();
		for (ManualTask task : tasks) {
			addRules(result, task);
		}
		return result;
	}

	private static void addRules(List<RoleRuleConfig> result, ManualTask task) {
		Collection<? extends BoundedRole> roles = task.getActorRoles();
		if (roles.isEmpty()) {
			return;
		}
		List<ResKey> problems = problems(task);
		for (ResKey problem : problems) {
			Logger.warn(Resources.getLogInstance().getString(problem), StepRoleRuleContributor.class);
		}
		Lane lane = task.getLane();
		if (lane == null) {
			return;
		}

		PolymorphicConfiguration<? extends PathElement> activeAtTask = activeAtTask(task);
		PolymorphicConfiguration<? extends PathElement> groups = actorGroups(lane);
		PolymorphicConfiguration<? extends PathElement> actorRule = problems.isEmpty() ? actorRule(lane) : null;
		if (activeAtTask == null || (groups == null && actorRule == null)) {
			return;
		}

		String type = TLModelUtil.qualifiedName(executionType(task));
		List<BoundedRole> sortedRoles = roles.stream()
			.sorted(Comparator.comparing(StepRoleRuleContributor::id))
			.collect(Collectors.toList());
		for (BoundedRole role : sortedRoles) {
			String baseId = RULE_ID_PREFIX + id(task) + ID_SEPARATOR + id(role);
			if (groups != null) {
				result.add(rule(baseId + GROUPS_SUFFIX, type, role, List.of(activeAtTask, groups)));
			}
			if (actorRule != null) {
				result.add(rule(baseId + RULE_SUFFIX, type, role, List.of(activeAtTask, actorRule)));
			}
		}
	}

	/**
	 * The type of the process executions of the given task.
	 */
	private static TLClass executionType(ManualTask task) {
		Process process = task.getProcess();
		Participant participant = process == null ? null : process.getParticipant();
		TLClass modelType = participant == null ? null : participant.getModelType();
		return modelType != null ? modelType : TlBpeExecutionFactory.getProcessExecutionType();
	}

	/**
	 * Path step keeping a process execution if one of its active tokens is at the given task.
	 */
	private static PolymorphicConfiguration<? extends PathElement> activeAtTask(ManualTask task) {
		String activeTokens = TLModelUtil.qualifiedName(TlBpeExecutionFactory.getActiveTokensProcessExecutionAttr());
		String node = TLModelUtil.qualifiedName(TlBpeExecutionFactory.getNodeTokenAttr());
		return scriptStep(task,
			"execution -> $execution.filter(candidate -> $candidate"
				+ ".get(`" + activeTokens + "`)"
				+ ".get(`" + node + "`)"
				+ ".containsElement(objectResolveKey(" + stringLiteral(ObjectFunctions.key(task)) + ")))");
	}

	/**
	 * Path step leading to the actor groups of the given lane, <code>null</code> if it has none.
	 */
	private static PolymorphicConfiguration<? extends PathElement> actorGroups(Lane lane) {
		List<? extends Group> groups = lane.getActorGroups().stream()
			.sorted(Comparator.comparing(StepRoleRuleContributor::id))
			.collect(Collectors.toList());
		if (groups.isEmpty()) {
			return null;
		}
		String list = groups.stream()
			.map(group -> "objectResolveKey(" + stringLiteral(ObjectFunctions.key(group)) + ")")
			.collect(Collectors.joining(", ", "[", "]"));
		return scriptStep(lane, "execution -> " + list);
	}

	/**
	 * Path step computing the actors with the actor function of the given lane, <code>null</code>
	 * if it has none.
	 */
	private static PolymorphicConfiguration<? extends PathElement> actorRule(Lane lane) {
		Expr rule = actorRuleExpr(lane);
		return rule == null ? null : pathStep(rule);
	}

	/**
	 * The actor function of the given lane as expression, <code>null</code> if it has none.
	 */
	private static Expr actorRuleExpr(Lane lane) {
		SearchExpression rule = lane.getActorRule();
		if (rule == null) {
			return null;
		}
		Object source = ExprStorageMapping.INSTANCE.getStorageObject(rule);
		if (!(source instanceof String text) || text.isBlank()) {
			return null;
		}
		return parse(lane, text);
	}

	/**
	 * Why the actors of the given task cannot hold its {@link ManualTask#getActorRoles() actor
	 * roles}.
	 *
	 * <p>
	 * The roles of a step are given to the members of the {@link Lane#getActorGroups() actor
	 * groups} of its lane and to the actors its {@link Lane#getActorRule() actor function}
	 * computes. A step with roles therefore needs a lane with actor groups or an actor function,
	 * and the actor function must be usable as path of a role rule, see
	 * {@link PathByExpression#problems(Expr)}.
	 * </p>
	 *
	 * @return The problems, empty if the task has no actor roles or its actors can hold them.
	 */
	public static List<ResKey> problems(ManualTask task) {
		if (values(task, TlBpeBpmlFactory.getActorRolesManualTaskAttr()).isEmpty()) {
			return List.of();
		}
		Lane lane = task.getLane();
		if (lane == null) {
			return List.of(I18NConstants.ERROR_STEP_ROLES_WITHOUT_LANE__STEP.fill(task.getName()));
		}
		Expr rule = actorRuleExpr(lane);
		if (rule == null) {
			if (values(lane, TlBpeBpmlFactory.getActorGroupsLaneSetAttr()).isEmpty()) {
				return List.of(
					I18NConstants.ERROR_STEP_ROLES_WITHOUT_ACTORS__STEP_LANE.fill(task.getName(), lane.getName()));
			}
			return List.of();
		}
		return PathByExpression.problems(rule).stream()
			.map(reason -> I18NConstants.ERROR_STEP_ROLES_UNUSABLE_ACTOR_RULE__STEP_LANE_REASON
				.fill(task.getName(), lane.getName(), reason))
			.collect(Collectors.toList());
	}

	/**
	 * The values of the given multi-valued reference of the given workflow element.
	 *
	 * <p>
	 * The value is read as plain {@link Collection}: a workflow element edited in a form delivers
	 * the selection of the form field, which is a {@link List} also for a reference whose generated
	 * getter returns a {@link java.util.Set}.
	 * </p>
	 */
	private static Collection<?> values(TLObject element, TLReference reference) {
		Object value = element.tValue(reference);
		return value == null ? List.of() : (Collection<?>) value;
	}

	private static PolymorphicConfiguration<? extends PathElement> scriptStep(TLObject owner, String script) {
		Expr expr = parse(owner, script);
		return expr == null ? null : pathStep(expr);
	}

	private static Expr parse(TLObject owner, String script) {
		try {
			return ExprFormat.INSTANCE.getValue(PathByExpression.Config.EXPRESSION, script);
		} catch (ConfigurationException ex) {
			Logger.error("Unable to create the role rules of the workflow element '" + owner + "'.", ex,
				StepRoleRuleContributor.class);
			return null;
		}
	}

	private static PolymorphicConfiguration<? extends PathElement> pathStep(Expr expr) {
		PathByExpression.Config result = TypedConfiguration.newConfigItem(PathByExpression.Config.class);
		result.setExpression(expr);
		return result;
	}

	private static RoleRuleConfig rule(String id, String type, BoundedRole role,
			List<PolymorphicConfiguration<? extends PathElement>> path) {
		RoleRuleConfig result = TypedConfiguration.newConfigItem(RoleRuleConfig.class);
		result.setId(id);
		result.setMetaElement(type);
		result.setInherit(true);
		result.update(result.descriptor().getProperty(RoleRuleConfig.XML_ATTRIBUTE_ROLE),
			Collections.singletonList(role.getName()));
		List<PolymorphicConfiguration<? extends PathElement>> elements = new ArrayList<>();
		for (PolymorphicConfiguration<? extends PathElement> step : path) {
			elements.add(TypedConfiguration.copy(step));
		}
		result.update(result.descriptor().getProperty(RoleRuleConfig.XML_TAG_PATH_ELEMENT), elements);
		return result;
	}

	/**
	 * The identifier of the given object, stable as long as the object exists.
	 */
	private static String id(TLObject object) {
		return IdentifierUtil.toExternalForm(object.tIdLocal());
	}

	/**
	 * The given text as TL-Script string literal.
	 */
	private static String stringLiteral(String text) {
		return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}

	/**
	 * Requests the access manager to load the role rules again, e.g. because a workflow changed.
	 *
	 * @see ElementAccessManager#refreshRoleRules()
	 */
	public static void refresh() {
		if (!AccessManager.Module.INSTANCE.isActive()) {
			return;
		}
		if (AccessManager.getInstance() instanceof ElementAccessManager accessManager) {
			accessManager.refreshRoleRules();
		}
	}

}
