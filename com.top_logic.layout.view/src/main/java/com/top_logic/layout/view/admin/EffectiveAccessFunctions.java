/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.element.boundsec.manager.explain.AccessExplanation;
import com.top_logic.element.boundsec.manager.explain.EffectiveAccess;
import com.top_logic.element.boundsec.manager.explain.HeldRole;
import com.top_logic.element.boundsec.manager.explain.OperationDecision;
import com.top_logic.element.boundsec.manager.explain.RoleAssignment;
import com.top_logic.element.boundsec.manager.explain.RoleSource;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.security.AccessParentFunction;
import com.top_logic.model.security.AnyOfRelation;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.RefererRelation;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.Resources;
import com.top_logic.util.TLCollator;

/**
 * The functions of the page <code>admin/access-control/effective-access.view.xml</code>, which
 * presents the {@link EffectiveAccess effective access} of an account: why it may or may not
 * perform an operation on an object, and which roles it holds where.
 *
 * <p>
 * The explanation of an account's access to an object is computed once by
 * {@link #explain(InputValues)} into the channel {@link #EXPLANATION}, from which the other
 * functions read the parts the page shows: the {@link #operations(InputValues) decisions} with
 * their granting and admitting roles, and the {@link #roleRows(InputValues) held roles} with their
 * sources. Without an object, {@link #assignments(InputValues)} lists the roles the account holds.
 * </p>
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They reveal the access rights of every account without checking the rights of the
 *           current user: every view referencing them demands the operation
 *           <code>Administration</code> itself, by its <code>access-control</code>.
 */
public class EffectiveAccessFunctions {

	/** Name of the input holding the account whose access is shown, a {@link Person}. */
	public static final String ACCOUNT = "account";

	/** Name of the input holding the object the access to is explained, a {@link TLObject}. */
	public static final String OBJECT = "object";

	/**
	 * Name of the input holding the {@link AccessExplanation} computed by
	 * {@link #explain(InputValues)}, <code>null</code> when the page lists the
	 * {@link #assignments(InputValues) role assignments} of the account.
	 */
	public static final String EXPLANATION = "explanation";

	/**
	 * Name of the input holding the class or module selected in the type tree, <code>null</code>
	 * when nothing is selected.
	 */
	public static final String SELECTION = "selection";

	/**
	 * Name of the input holding the selected class, <code>null</code> when a module or nothing is
	 * selected.
	 */
	public static final String SELECTED_TYPE = "selectedType";

	/** Separator between the roles listed in a text. */
	private static final String SEPARATOR = ", ";

	/** Starts a paragraph of {@link #info(InputValues)}. */
	private static final String HTML_PARAGRAPH_START = "<p>";

	/** Ends a paragraph of {@link #info(InputValues)}. */
	private static final String HTML_PARAGRAPH_END = "</p>";

	/**
	 * Explains the access the given account has to the given object.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #ACCOUNT} and {@link #OBJECT} are read.
	 * @return The explanation, <code>null</code> when the account or the object is missing.
	 */
	public static AccessExplanation explain(InputValues inputs) {
		Person account = (Person) inputs.get(ACCOUNT);
		TLObject object = (TLObject) inputs.get(OBJECT);
		if (account == null || object == null) {
			return null;
		}
		return EffectiveAccess.getInstance().explain(account, object);
	}

	/**
	 * The roles the account holds, with their sources: those on the instances of the selected
	 * class, or on any object while no class is selected.
	 *
	 * <p>
	 * A role inherited from a role parent is listed once, on the role parent.
	 * </p>
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #ACCOUNT} and {@link #SELECTED_TYPE} are read.
	 * @return The role assignments, empty for no account or when the
	 *         {@link EffectiveAccess#isSourcesAvailable() sources are not available}.
	 */
	public static List<RoleAssignment> assignments(InputValues inputs) {
		Person account = (Person) inputs.get(ACCOUNT);
		if (account == null) {
			return List.of();
		}
		List<RoleAssignment> assignments = EffectiveAccess.getInstance().assignments(account, List.of());
		TLClass type = (TLClass) inputs.get(SELECTED_TYPE);
		if (type == null) {
			return assignments;
		}
		return assignments.stream()
			.filter(assignment -> isInstance(type, object(inputs, assignment)))
			.toList();
	}

	private static boolean isInstance(TLClass type, TLObject object) {
		return object != null && object.tValid() && TLModelUtil.isCompatibleInstance(type, object);
	}

	/**
	 * What a view tells above the access of the given account, as paragraphs of HTML: the bypasses
	 * applying to the account and to the type of the object, the object deciding for an object
	 * delegating to an access parent, an access parent combining its candidates itself, whether the
	 * sources of the roles are available, and without an object, which role assignments are listed.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #ACCOUNT}, {@link #EXPLANATION} and
	 *        {@link #SELECTION} are read. The selection has no effect when an explanation is given.
	 * @return The paragraphs in the language of the user, <code>null</code> for nothing to tell.
	 */
	public static String info(InputValues inputs) {
		Person account = (Person) inputs.get(ACCOUNT);
		AccessExplanation explanation = explanation(inputs);
		List<ResKey> texts = new ArrayList<>();
		if (account == null) {
			texts.add(I18NConstants.EFFECTIVE_ACCESS_NO_ACCOUNT);
		} else if (explanation == null) {
			addAccountInfo(texts, account);
			if (!EffectiveAccess.getInstance().isSourcesAvailable()) {
				texts.add(I18NConstants.EFFECTIVE_ACCESS_SOURCES_UNAVAILABLE);
			}
			texts.add(noObject(inputs.get(SELECTION)));
		} else {
			addAccountInfo(texts, explanation.person());
			TLObject object = explanation.object();
			String type = MetaLabelProvider.INSTANCE.getLabel(object.tType());
			if (explanation.withoutSecurity()) {
				texts.add(I18NConstants.EFFECTIVE_ACCESS_WITHOUT_SECURITY__TYPE.fill(type));
			}
			if (explanation.internal()) {
				texts.add(I18NConstants.EFFECTIVE_ACCESS_INTERNAL__TYPE.fill(type));
			}
			if (explanation.decidingObject() == null) {
				texts.add(I18NConstants.EFFECTIVE_ACCESS_NO_DECIDING_OBJECT);
			} else {
				AccessParentFunction parent = object.tType() instanceof TLClass objectType
					? ModelAccessRights.getInstance().getAccessParent(objectType)
					: null;
				ResKey delegation = delegation(type, explanation, parent, MetaLabelProvider.INSTANCE::getLabel);
				if (delegation != null) {
					texts.add(delegation);
				}
			}
			ResKey combination = combination(explanation);
			if (combination != null) {
				texts.add(combination);
			}
			if (!explanation.sourcesAvailable()) {
				texts.add(I18NConstants.EFFECTIVE_ACCESS_SOURCES_UNAVAILABLE);
			}
		}
		if (texts.isEmpty()) {
			return null;
		}
		Resources resources = Resources.getInstance();
		StringBuilder result = new StringBuilder();
		for (ResKey text : texts) {
			result.append(HTML_PARAGRAPH_START);
			result.append(TagUtil.encodeXML(resources.getString(text)));
			result.append(HTML_PARAGRAPH_END);
		}
		return result.toString();
	}

	/**
	 * The paragraph telling which role assignments are listed without an object, and what to choose
	 * to see the operations.
	 *
	 * @param selection
	 *        The selected class or module, <code>null</code> when nothing is selected.
	 */
	private static ResKey noObject(Object selection) {
		if (selection instanceof TLClass type) {
			return I18NConstants.EFFECTIVE_ACCESS_NO_OBJECT_OF_TYPE__TYPE
				.fill(MetaLabelProvider.INSTANCE.getLabel(type));
		}
		if (selection instanceof TLModule module) {
			return I18NConstants.EFFECTIVE_ACCESS_NO_TYPE_OF_MODULE__MODULE
				.fill(MetaLabelProvider.INSTANCE.getLabel(module));
		}
		return I18NConstants.EFFECTIVE_ACCESS_NO_OBJECT;
	}

	/**
	 * The paragraph telling which object decides for the object of the given explanation, when it
	 * delegates to an access parent.
	 *
	 * <p>
	 * An object whose access parent decides only some operations is described with these
	 * operations and the object deciding them, also when the object decides
	 * {@link SimpleBoundCommandGroup#READ} itself, which makes it the
	 * {@link AccessExplanation#decidingObject() deciding object} of the explanation. An object
	 * whose access parent {@link AccessParentFunction#includesSelf() includes} the object itself is
	 * described with the first other object deciding one of its operations.
	 * </p>
	 *
	 * @param type
	 *        The label of the type of the object.
	 * @param explanation
	 *        The explanation of the access to the object.
	 * @param parent
	 *        The access parent of the type, <code>null</code> when it has none or it is not
	 *        known.
	 * @param labels
	 *        The label of an object.
	 * @return The paragraph, <code>null</code> for nothing to tell.
	 */
	static ResKey delegation(String type, AccessExplanation explanation, AccessParentFunction parent,
			Function<Object, String> labels) {
		if (parent != null && parent.includesSelf()) {
			TLObject holder = otherRoleHolder(explanation);
			return holder == null ? null
				: I18NConstants.EFFECTIVE_ACCESS_DELEGATED_WITH_SELF__TYPE_OBJECT.fill(type, labels.apply(holder));
		}
		Set<BoundCommandGroup> operations = parent == null ? null : parent.getOperations();
		if (operations != null) {
			TLObject holder = delegatedRoleHolder(explanation, operations);
			return holder == null ? null : delegation(type, labels.apply(holder), parent);
		}
		if (!explanation.isDelegating()) {
			return null;
		}
		return delegation(type, labels.apply(explanation.decidingObject()), parent);
	}

	/**
	 * The first object other than the object of the given explanation holding roles that decide
	 * one of its operations, in the order of their names; <code>null</code> when there is none.
	 */
	private static TLObject otherRoleHolder(AccessExplanation explanation) {
		TLObject object = explanation.object();
		return explanation.operations().stream()
			.sorted(Comparator.comparing(decision -> decision.operation().getID()))
			.flatMap(decision -> decision.roleHolders().stream())
			.filter(holder -> !holder.equals(object))
			.findFirst()
			.orElse(null);
	}

	/**
	 * The first object holding the roles that decide the first of the given delegated operations,
	 * in the order of their names, that applies to the object; <code>null</code> when there is
	 * none.
	 */
	private static TLObject delegatedRoleHolder(AccessExplanation explanation, Set<BoundCommandGroup> operations) {
		return operations.stream()
			.sorted(Comparator.comparing(BoundCommandGroup::getID))
			.map(explanation::getDecision)
			.filter(Objects::nonNull)
			.map(OperationDecision::roleHolders)
			.filter(holders -> !holders.isEmpty())
			.map(holders -> holders.get(0))
			.findFirst()
			.orElse(null);
	}

	/**
	 * The paragraph telling that an access parent of the object of the given explanation combines
	 * its candidates itself, so that the roles shown may admit more than it does.
	 *
	 * @param explanation
	 *        The explanation of the access to the object.
	 * @return The paragraph, <code>null</code> when every access parent combines its candidates by
	 *         OR.
	 *
	 * @see AccessExplanation#combiningParent()
	 */
	static ResKey combination(AccessExplanation explanation) {
		AccessParentFunction parent = explanation.combiningParent();
		if (parent == null) {
			return null;
		}
		return I18NConstants.EFFECTIVE_ACCESS_COMBINED__PARENT.fill(parent.getLabel());
	}

	/**
	 * The paragraph telling that an object of the given type delegates to the given deciding
	 * object.
	 *
	 * @param type
	 *        The label of the type of the delegating object.
	 * @param decidingObject
	 *        The label of the object deciding.
	 * @param parent
	 *        The access parent of the type, <code>null</code> when it is not known. An access parent
	 *        not restricted to some operations that does not
	 *        {@link AccessParentFunction#delegatesCreation() decide Create} leaves Create to the type,
	 *        as a {@link RefererRelation} or an {@link AnyOfRelation} without a candidate leading to
	 *        the container does.
	 */
	static ResKey delegation(String type, String decidingObject, AccessParentFunction parent) {
		if (parent != null && parent.includesSelf()) {
			return I18NConstants.EFFECTIVE_ACCESS_DELEGATED_WITH_SELF__TYPE_OBJECT.fill(type, decidingObject);
		}
		Set<BoundCommandGroup> operations = parent == null ? null : parent.getOperations();
		if (operations == null) {
			return parent == null || parent.delegatesCreation()
				? I18NConstants.EFFECTIVE_ACCESS_DELEGATED__TYPE_OBJECT.fill(type, decidingObject)
				: I18NConstants.EFFECTIVE_ACCESS_DELEGATED_OWN_CREATE__TYPE_OBJECT.fill(type, decidingObject);
		}
		return (SecurityGrantFunctions.delegatesDiscover(parent)
			? I18NConstants.EFFECTIVE_ACCESS_DELEGATED_RESTRICTED__TYPE_OBJECT_OPERATIONS
			: I18NConstants.EFFECTIVE_ACCESS_DELEGATED_RESTRICTED_DISCOVER_IMPLIED__TYPE_OBJECT_OPERATIONS)
				.fill(type, decidingObject, SecurityGrantFunctions.operationLabels(operations));
	}

	private static void addAccountInfo(List<ResKey> texts, Person account) {
		String name = MetaLabelProvider.INSTANCE.getLabel(account);
		if (Person.isAdmin(account)) {
			texts.add(I18NConstants.EFFECTIVE_ACCESS_ADMINISTRATOR__ACCOUNT.fill(name));
		}
		if (account.isRestrictedUser().booleanValue()) {
			texts.add(I18NConstants.EFFECTIVE_ACCESS_RESTRICTED_USER__ACCOUNT.fill(name));
		}
	}

	/**
	 * The decisions for the operations applying to the object of the given explanation.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #EXPLANATION} is read.
	 * @return The decisions, empty for no explanation.
	 */
	public static List<OperationDecision> operations(InputValues inputs) {
		AccessExplanation explanation = explanation(inputs);
		return explanation == null ? List.of() : explanation.operations();
	}

	/**
	 * The label of the operation of the given decision.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param decision
	 *        An {@link OperationDecision}, see {@link #operations(InputValues)}.
	 * @return The label of the command group of the operation.
	 */
	public static ResKey operationLabel(InputValues inputs, Object decision) {
		return SecurityGrantFunctions.labelKey(((OperationDecision) decision).operation());
	}

	/**
	 * Whether the account may perform the operation of the given decision.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param decision
	 *        An {@link OperationDecision}, see {@link #operations(InputValues)}.
	 * @return The decision of the access check, made for the account.
	 */
	public static boolean allowed(InputValues inputs, Object decision) {
		return ((OperationDecision) decision).allowed();
	}

	/**
	 * The color role marking the row of the given decision: {@link ValueColor#ERROR error} for an
	 * operation the account may not perform.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param decision
	 *        An {@link OperationDecision}, see {@link #operations(InputValues)}.
	 * @return The name of the role, <code>null</code> for an allowed operation.
	 */
	public static String decisionRole(InputValues inputs, Object decision) {
		return allowed(inputs, decision) ? null : ValueColor.ERROR.getExternalName();
	}

	/**
	 * The roles granting the operation of the given decision: those of the admitting roles the
	 * account holds on an object deciding the operation, on which they admit it.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param decision
	 *        An {@link OperationDecision}, see {@link #operations(InputValues)}.
	 * @return The granting roles, without those the user must not discover.
	 */
	public static Object grantingRoles(InputValues inputs, Object decision) {
		return DiscoverRight.filter(((OperationDecision) decision).grantingRoles());
	}

	/**
	 * The roles admitting the operation of the given decision when held on an object deciding the
	 * operation.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param decision
	 *        An {@link OperationDecision}, see {@link #operations(InputValues)}.
	 * @return The admitting roles, without those the user must not discover.
	 */
	public static Object admittingRoles(InputValues inputs, Object decision) {
		return DiscoverRight.filter(((OperationDecision) decision).admittingRoles());
	}

	/**
	 * Whether the account must not perform the operation of the given decision at all, because it
	 * is a restricted user and the operation modifies or deletes.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param decision
	 *        An {@link OperationDecision}, see {@link #operations(InputValues)}.
	 * @return Whether the operation is denied whatever roles the account holds.
	 */
	public static boolean restricted(InputValues inputs, Object decision) {
		return ((OperationDecision) decision).restricted();
	}

	/**
	 * Why the given decision is made.
	 *
	 * <p>
	 * For an object delegating the operation to an access parent, the reason names the operation
	 * checked on the object deciding the operation in place of the operation of the decision,
	 * unless the operation is allowed by roles held on the object itself.
	 * </p>
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #EXPLANATION} is read.
	 * @param decision
	 *        An {@link OperationDecision}, see {@link #operations(InputValues)}.
	 * @return The reason in the language of the user.
	 *
	 * @implNote The objects deciding the operation are {@link OperationDecision#roleHolders()},
	 *           the operation checked on them is {@link OperationDecision#checkedOperation()}.
	 */
	public static String reason(InputValues inputs, Object decision) {
		return reason(explanation(inputs), (OperationDecision) decision, MetaLabelProvider.INSTANCE::getLabel);
	}

	/**
	 * Why the given decision is made, naming the objects deciding it with the given labels.
	 *
	 * @see #reason(InputValues, Object)
	 */
	static String reason(AccessExplanation explanation, OperationDecision decision, Function<Object, String> labels) {
		ResKey reason;
		if (decision.allowed()) {
			if (!decision.grantingRoles().isEmpty()) {
				reason = I18NConstants.EFFECTIVE_ACCESS_ALLOWED_BY_ROLES__ROLES.fill(roles(decision.grantingRoles()));
			} else if (explanation.administrator()) {
				reason = I18NConstants.EFFECTIVE_ACCESS_ALLOWED_AS_ADMINISTRATOR;
			} else if (explanation.withoutSecurity()) {
				reason = I18NConstants.EFFECTIVE_ACCESS_ALLOWED_WITHOUT_SECURITY;
			} else {
				reason = I18NConstants.EFFECTIVE_ACCESS_ALLOWED_OTHERWISE;
			}
		} else if (decision.restricted()) {
			reason = I18NConstants.EFFECTIVE_ACCESS_DENIED_RESTRICTED;
		} else if (decision.admittingRoles().isEmpty()) {
			reason = I18NConstants.EFFECTIVE_ACCESS_DENIED_NOT_GRANTED;
		} else if (decision.grantingRoles().isEmpty()) {
			reason = I18NConstants.EFFECTIVE_ACCESS_DENIED_NO_ROLE__ROLES.fill(roles(decision.admittingRoles()));
		} else {
			reason = I18NConstants.EFFECTIVE_ACCESS_DENIED_OTHERWISE__ROLES.fill(roles(decision.grantingRoles()));
		}
		Resources resources = Resources.getInstance();
		String text = resources.getString(reason);
		List<TLObject> roleHolders = decision.roleHolders();
		if (roleHolders.isEmpty() || roleHolders.equals(List.of(explanation.object()))) {
			return text;
		}
		if (decision.allowed() && !decision.grantingRoles().isEmpty()
			&& decision.ownGrantingRoles().containsAll(decision.grantingRoles())) {
			// Allowed by roles held on the object itself, not by roles held on the role holders.
			return text;
		}
		String operation = resources.getString(SecurityGrantFunctions.labelKey(decision.checkedOperation()));
		TLObject object = explanation.object();
		if (roleHolders.size() > 1 && roleHolders.contains(object)
			&& !decision.checkedOperation().equals(decision.operation())) {
			// The object deciding itself beside its access parents checks the operation itself,
			// the access parents the operation it is mapped to.
			String parents = roleHolders.stream()
				.filter(holder -> !holder.equals(object))
				.map(labels)
				.collect(Collectors.joining(SEPARATOR));
			return resources.getString(
				I18NConstants.EFFECTIVE_ACCESS_CHECKED_ON_ITSELF_AND_PARENTS__OPERATION_OBJECT_PARENT_OPERATION_PARENTS_REASON
					.fill(resources.getString(SecurityGrantFunctions.labelKey(decision.operation())),
						labels.apply(object), operation, parents, text));
		}
		if (roleHolders.size() == 1) {
			return resources.getString(I18NConstants.EFFECTIVE_ACCESS_CHECKED_ON__OPERATION_OBJECT_REASON.fill(
				operation, labels.apply(roleHolders.get(0)), text));
		}
		String holders = roleHolders.stream().map(labels).collect(Collectors.joining(SEPARATOR));
		return resources.getString(I18NConstants.EFFECTIVE_ACCESS_CHECKED_ON_SEVERAL__OPERATION_OBJECTS_REASON.fill(
			operation, holders, text));
	}

	/**
	 * The labels of the given roles as a text listing them.
	 */
	static String roles(Set<BoundedRole> roles) {
		return roles.stream()
			.map(MetaLabelProvider.INSTANCE::getLabel)
			.sorted(new TLCollator())
			.collect(Collectors.joining(SEPARATOR));
	}

	/**
	 * The rows of the roles the account of the given explanation holds on the deciding object: one
	 * per {@link RoleAssignment source} of a role, and one {@link HeldRole} for a role whose
	 * sources are not known.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #EXPLANATION} is read.
	 * @return The rows, empty for no explanation.
	 */
	public static List<Object> roleRows(InputValues inputs) {
		AccessExplanation explanation = explanation(inputs);
		if (explanation == null) {
			return List.of();
		}
		List<Object> result = new ArrayList<>();
		for (HeldRole held : explanation.heldRoles()) {
			if (held.sources().isEmpty()) {
				result.add(held);
			} else {
				result.addAll(held.sources());
			}
		}
		return result;
	}

	/**
	 * The role of the given row.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        A {@link RoleAssignment}, see {@link #assignments(InputValues)}, or a row of
	 *        {@link #roleRows(InputValues)}.
	 * @return The role held, <code>null</code> if the user must not discover it.
	 */
	public static BoundedRole role(InputValues inputs, Object row) {
		if (row instanceof HeldRole held) {
			return (BoundedRole) DiscoverRight.filter(held.role());
		}
		return (BoundedRole) DiscoverRight.filter(((RoleAssignment) row).role());
	}

	/**
	 * Why the role of the given row is held.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        A {@link RoleAssignment}, see {@link #assignments(InputValues)}, or a row of
	 *        {@link #roleRows(InputValues)}.
	 * @return The source of the role, <code>null</code> when it is not known.
	 */
	public static RoleSource source(InputValues inputs, Object row) {
		return row instanceof RoleAssignment assignment ? assignment.source() : null;
	}

	/**
	 * The identifier of the role rule delivering the role of the given row.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        A {@link RoleAssignment}, see {@link #assignments(InputValues)}, or a row of
	 *        {@link #roleRows(InputValues)}.
	 * @return The identifier the rule is configured with, <code>null</code> when no rule delivers
	 *         the role or it is not known.
	 */
	public static String ruleId(InputValues inputs, Object row) {
		return row instanceof RoleAssignment assignment ? assignment.ruleId() : null;
	}

	/**
	 * The object the role of the given row is held on: the object deciding, or a role parent of
	 * it, from which the role is inherited.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        A {@link RoleAssignment}, see {@link #assignments(InputValues)}, or a row of
	 *        {@link #roleRows(InputValues)}.
	 * @return The object, <code>null</code> when it is not known or the user must not discover it.
	 */
	public static TLObject object(InputValues inputs, Object row) {
		return row instanceof RoleAssignment assignment ? (TLObject) DiscoverRight.filter(assignment.object()) : null;
	}

	/**
	 * The group holding the role of the given row: the representative group of the account, or a
	 * group the account is a member of.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        A {@link RoleAssignment}, see {@link #assignments(InputValues)}, or a row of
	 *        {@link #roleRows(InputValues)}.
	 * @return The group, <code>null</code> when it is not known or the user must not discover it.
	 */
	public static Group group(InputValues inputs, Object row) {
		return row instanceof RoleAssignment assignment ? (Group) DiscoverRight.filter(assignment.group()) : null;
	}

	/**
	 * Whether the role of the given row is inherited from a role parent of the deciding object.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #EXPLANATION} is read.
	 * @param row
	 *        A row of {@link #roleRows(InputValues)}.
	 * @return <code>null</code> when the object the role is held on is not known.
	 */
	public static Boolean inherited(InputValues inputs, Object row) {
		if (!(row instanceof RoleAssignment assignment) || assignment.object() == null) {
			return null;
		}
		return Boolean.valueOf(explanation(inputs).isInherited(assignment));
	}

	/**
	 * What the cell of the object a role of the given row is held on tells: the role parent it is
	 * inherited from.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #EXPLANATION} is read.
	 * @param row
	 *        A row of {@link #roleRows(InputValues)}.
	 * @param value
	 *        The value of the cell, which is not used.
	 * @return The tooltip in the language of the user, <code>null</code> for a role held on the
	 *         deciding object itself.
	 */
	public static String objectTooltip(InputValues inputs, Object row, Object value) {
		if (!Boolean.TRUE.equals(inherited(inputs, row))) {
			return null;
		}
		return Resources.getInstance().getString(I18NConstants.EFFECTIVE_ACCESS_INHERITED__PARENT
			.fill(MetaLabelProvider.INSTANCE.getLabel(((RoleAssignment) row).object())));
	}

	/** The {@link #EXPLANATION} among the given inputs, <code>null</code> without one. */
	private static AccessExplanation explanation(InputValues inputs) {
		return (AccessExplanation) inputs.get(EXPLANATION);
	}

}
